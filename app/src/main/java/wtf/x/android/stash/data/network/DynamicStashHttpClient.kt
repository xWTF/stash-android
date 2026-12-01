package wtf.x.android.stash.data.network

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import wtf.x.android.stash.R
import wtf.x.android.stash.core.util.AppLocaleManager
import wtf.x.android.stash.data.local.SettingsDataStore
import wtf.x.android.stash.data.model.AuthMode
import wtf.x.android.stash.data.model.ServerProfile
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Shared HTTP client powering GraphQL, Coil 3 ImageLoader, and Media3 ExoPlayer.
 *
 * Key capabilities:
 * - Dynamically attaches either `ApiKey` header OR `Cookie: session=...` per ServerProfile.
 * - Captures sliding-window `Set-Cookie: session=...` refreshes from every Stash response.
 * - Intercepts both `401 Unauthorized` (/graphql) and `302 Found -> /login` (extensionless media paths!)
 *   to perform transparent form-based re-login (`POST /login`) and retry the request seamlessly.
 * - Supports optional self-signed TLS certificates for LAN / NAS setups.
 */
@Singleton
class DynamicStashHttpClient @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsDataStore: SettingsDataStore
) : Call.Factory {

    private val loginLocks = ConcurrentHashMap<String, Any>()

    private val authInterceptor = Interceptor { chain ->
        val originalRequest = chain.request()
        val profileOverride = originalRequest.tag(ServerProfile::class.java)
        val profile = profileOverride ?: matchProfileForUrl(originalRequest.url.toString())

        if (profile == null) {
            return@Interceptor chain.proceed(originalRequest)
        }

        val isLoginCall = originalRequest.url.encodedPath.endsWith("/login")
        var currentReq = applyAuthToRequest(originalRequest, profile, isLoginCall)
        var response = chain.proceed(currentReq)

        captureSessionCookie(profile.id, response)

        // Follow normal (non-/login) redirects up to 5 hops
        var hops = 0
        while (response.code in listOf(301, 302, 303, 307, 308) && hops < 5) {
            val location = response.header("Location") ?: break
            if (location.contains("/login")) break
            val nextUrl = response.request.url.resolve(location) ?: break
            response.close()
            val redirected = currentReq.newBuilder().url(nextUrl).let { b ->
                if (response.code == 303 || (response.code in 301..302 && currentReq.method == "POST")) {
                    b.get()
                } else b
            }.build()
            currentReq = applyAuthToRequest(redirected, profile, isLoginCall = false)
            response = chain.proceed(currentReq)
            captureSessionCookie(profile.id, response)
            hops++
        }

        // Check if session expired:
        // Stash returns 401 on /graphql, OR 302 redirecting to /login on extensionless media paths (/image/1/thumbnail)
        val isRedirectToLogin = response.code in 301..308 &&
            (response.header("Location")?.contains("/login") == true)
        val needsReLogin = !isLoginCall &&
            profile.authMode == AuthMode.CREDENTIALS &&
            profile.username.isNotBlank() &&
            (response.code == 401 || isRedirectToLogin)

        if (!needsReLogin) {
            return@Interceptor response
        }

        val lock = loginLocks.getOrPut(profile.id) { Any() }
        val refreshedCookie = synchronized(lock) {
            // Check if another concurrent request already refreshed the cookie
            val currentCookie = settingsDataStore.getSessionCookie(profile.id)
            val sentCookie = currentReq.header("Cookie")
            if (!currentCookie.isNullOrBlank() && sentCookie != "session=$currentCookie") {
                currentCookie
            } else {
                performFormLoginBlocking(profile)
            }
        }

        if (refreshedCookie.isNullOrBlank()) {
            return@Interceptor response
        }

        response.close()
        val retryRequest = applyAuthToRequest(originalRequest, profile, isLoginCall = false)
        val retryResponse = chain.proceed(retryRequest)
        captureSessionCookie(profile.id, retryResponse)
        retryResponse
    }

    val standardClient: OkHttpClient = buildBaseBuilder(trustAllCerts = false)
        .addInterceptor(authInterceptor)
        .build()

    private val insecureClient: OkHttpClient by lazy {
        buildBaseBuilder(trustAllCerts = true)
            .addInterceptor(authInterceptor)
            .build()
    }

    // Raw client without auto-follow redirects for form login
    private val rawLoginClient: OkHttpClient = buildBaseBuilder(trustAllCerts = false).build()
    private val rawInsecureLoginClient: OkHttpClient by lazy { buildBaseBuilder(trustAllCerts = true).build() }

    private val wsStandardClient: OkHttpClient by lazy {
        standardClient.newBuilder()
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    private val wsInsecureClient: OkHttpClient by lazy {
        insecureClient.newBuilder()
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    fun webSocketClientFor(profile: ServerProfile): OkHttpClient =
        if (profile.trustSelfSignedCerts) wsInsecureClient else wsStandardClient

    override fun newCall(request: Request): Call {
        val profile = request.tag(ServerProfile::class.java)
            ?: matchProfileForUrl(request.url.toString())
        val client = if (profile?.trustSelfSignedCerts == true) insecureClient else standardClient
        return client.newCall(request)
    }

    fun performLogin(profile: ServerProfile): Result<String> = runCatching {
        val loginUrl = "${profile.normalizedBaseUrl}/login"
        val formBody = FormBody.Builder()
            .add("username", profile.username)
            .add("password", profile.password)
            .build()

        val reqBuilder = Request.Builder()
            .url(loginUrl)
            .post(formBody)
        profile.customHeaders.forEach { h ->
            if (h.name.isNotBlank()) reqBuilder.header(h.name.trim(), h.value)
        }

        val client = if (profile.trustSelfSignedCerts) rawInsecureLoginClient else rawLoginClient
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (resp.code == 401) {
                throw IllegalArgumentException(AppLocaleManager.getString(context, R.string.err_invalid_credentials))
            }
            if (!resp.isSuccessful && resp.code !in 301..303) {
                throw IllegalStateException(
                    AppLocaleManager.getString(context, R.string.err_login_failed_http, resp.code)
                )
            }
            val cookie = extractSessionCookie(resp)
                ?: throw IllegalStateException(AppLocaleManager.getString(context, R.string.err_login_no_session))
            settingsDataStore.updateSessionCookie(profile.id, cookie)
            cookie
        }
    }

    private fun performFormLoginBlocking(profile: ServerProfile): String? {
        return performLogin(profile).getOrNull()
    }

    private fun applyAuthToRequest(
        request: Request,
        profile: ServerProfile,
        isLoginCall: Boolean
    ): Request {
        val builder = request.newBuilder()
        profile.customHeaders.forEach { header ->
            if (header.name.isNotBlank()) {
                builder.header(header.name.trim(), header.value)
            }
        }
        if (!isLoginCall) {
            when (profile.authMode) {
                AuthMode.API_KEY -> {
                    val key = profile.apiKey.trim()
                    if (key.isNotEmpty()) {
                        builder.header("ApiKey", key)
                    }
                }
                AuthMode.CREDENTIALS -> {
                    val session = settingsDataStore.getSessionCookie(profile.id)
                    if (!session.isNullOrBlank()) {
                        builder.header("Cookie", "session=$session")
                    }
                }
                AuthMode.NONE -> Unit
            }
        }
        return builder.build()
    }

    private fun captureSessionCookie(serverId: String, response: Response) {
        val cookie = extractSessionCookie(response)
        if (!cookie.isNullOrBlank()) {
            settingsDataStore.updateSessionCookie(serverId, cookie)
        }
    }

    private fun extractSessionCookie(response: Response): String? {
        val setCookies = response.headers("Set-Cookie")
        for (raw in setCookies) {
            val parts = raw.split(';')
            val nameVal = parts.firstOrNull()?.trim() ?: continue
            if (nameVal.startsWith("session=")) {
                val value = nameVal.removePrefix("session=").trim()
                val maxAgeZero = parts.any {
                    it.trim().equals("Max-Age=0", ignoreCase = true) ||
                        it.trim().equals("Max-Age=-1", ignoreCase = true)
                }
                if (!maxAgeZero && value.isNotEmpty()) {
                    return value
                }
            }
        }
        return null
    }

    private fun matchProfileForUrl(url: String): ServerProfile? {
        val active = settingsDataStore.getActiveServerSnapshot()
        if (active != null && url.startsWith(active.normalizedBaseUrl, ignoreCase = true)) {
            return active
        }
        return settingsDataStore.serversFlow.value.firstOrNull {
            url.startsWith(it.normalizedBaseUrl, ignoreCase = true)
        } ?: active
    }

    /**
     * Normalizes media URLs returned by Stash so relative paths or localhost/loopback mismatches
     * resolve cleanly against the active server's baseUrl.
     */
    fun resolveMediaUrl(rawUrl: String?, profile: ServerProfile? = settingsDataStore.getActiveServerSnapshot()): String? {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val server = profile ?: return trimmed
        val baseHttpUrl = server.normalizedBaseUrl.toHttpUrlOrNull() ?: return trimmed

        if (trimmed.startsWith("/")) {
            return "${server.normalizedBaseUrl}$trimmed"
        }

        val parsed = trimmed.toHttpUrlOrNull() ?: return trimmed
        // Rewrite loopback hosts (localhost / 127.0.0.1 / 0.0.0.0) when client connects via LAN IP or 10.0.2.2
        if (parsed.host in LOOPBACK_HOSTS && baseHttpUrl.host !in LOOPBACK_HOSTS) {
            return parsed.newBuilder()
                .scheme(baseHttpUrl.scheme)
                .host(baseHttpUrl.host)
                .port(baseHttpUrl.port)
                .build()
                .toString()
        }
        return trimmed
    }

    /**
     * Produces a standalone URL suitable for external video players (VLC/MPV) that don't share OkHttp cookies.
     */
    fun resolveExternalStreamUrl(rawUrl: String?, profile: ServerProfile? = settingsDataStore.getActiveServerSnapshot()): String? {
        val resolved = resolveMediaUrl(rawUrl, profile) ?: return null
        val server = profile ?: return resolved
        if (server.authMode == AuthMode.API_KEY && server.apiKey.isNotBlank()) {
            val parsed = resolved.toHttpUrlOrNull() ?: return resolved
            if (parsed.queryParameter("apikey") == null) {
                return parsed.newBuilder()
                    .addQueryParameter("apikey", server.apiKey.trim())
                    .build()
                    .toString()
            }
        }
        return resolved
    }

    companion object {
        private val LOOPBACK_HOSTS = setOf("localhost", "127.0.0.1", "0.0.0.0", "::1")

        private fun buildBaseBuilder(trustAllCerts: Boolean): OkHttpClient.Builder {
            val dispatcher = Dispatcher().apply {
                maxRequests = 64
                maxRequestsPerHost = 24
            }
            val builder = OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)

            if (trustAllCerts) {
                @Suppress("CustomX509TrustManager")
                val trustManager = object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
                }
                val sslContext = SSLContext.getInstance("TLS").apply {
                    init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
                }
                builder.sslSocketFactory(sslContext.socketFactory, trustManager)
                builder.hostnameVerifier { _, _ -> true }
            }
            return builder
        }
    }
}
