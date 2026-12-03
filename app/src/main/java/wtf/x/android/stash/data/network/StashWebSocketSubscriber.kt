package wtf.x.android.stash.data.network

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import wtf.x.android.stash.data.local.SettingsDataStore
import wtf.x.android.stash.data.model.ServerProfile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Real-time GraphQL WebSocket client speaking `graphql-transport-ws` (`graphql-ws`) against Stash's `/graphql` endpoint.
 *
 * Subscribes to:
 * 1) `scanCompleteSubscribe` — fires when scan/clean completes.
 * 2) `jobsSubscribe` — fires when background Stash jobs or **plugin hook tasks** update or finish,
 *    so filtered Galleries / Images / Scenes lists refresh automatically just like Stash Web UI!
 */
@Singleton
class StashWebSocketSubscriber @Inject constructor(
    private val httpClient: DynamicStashHttpClient,
    private val settingsStore: SettingsDataStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var activeSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var started = false

    fun startWatching(onServerEventMutated: () -> Unit) {
        if (started) return
        started = true

        scope.launch {
            settingsStore.activeServerFlow.collectLatest { profile ->
                closeActiveSocket()
                reconnectJob?.cancel()
                if (profile != null) {
                    connectLoop(profile, onServerEventMutated)
                }
            }
        }
    }

    private fun closeActiveSocket() {
        runCatching { activeSocket?.close(1000, "Switching server") }
        activeSocket = null
    }

    private fun connectLoop(profile: ServerProfile, onServerEventMutated: () -> Unit) {
        reconnectJob = scope.launch {
            var backoffMs = 1_500L
            while (true) {
                var closedSignal = kotlinx.coroutines.CompletableDeferred<Unit>()
                val wsUrl = buildWsUrl(profile.normalizedBaseUrl)
                if (wsUrl == null) return@launch

                val req = runCatching {
                    Request.Builder()
                        .url(wsUrl)
                        .header("Sec-WebSocket-Protocol", "graphql-transport-ws")
                        .tag(ServerProfile::class.java, profile)
                        .build()
                }.getOrNull() ?: return@launch

                val client = httpClient.webSocketClientFor(profile)
                val listener = object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        backoffMs = 1_500L
                        webSocket.send("""{"type":"connection_init","payload":{}}""")
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        runCatching {
                            val msg = json.parseToJsonElement(text).jsonObject
                            when (msg["type"]?.jsonPrimitive?.content) {
                                "connection_ack" -> {
                                    // Subscribe to both scanCompleteSubscribe and jobsSubscribe (captures plugin tasks!)
                                    val subScan = buildJsonObject {
                                        put("id", "sub_scan")
                                        put("type", "subscribe")
                                        put("payload", buildJsonObject {
                                            put("query", "subscription { scanCompleteSubscribe }")
                                        })
                                    }
                                    val subJobs = buildJsonObject {
                                        put("id", "sub_jobs")
                                        put("type", "subscribe")
                                        put("payload", buildJsonObject {
                                            put(
                                                "query",
                                                "subscription { jobsSubscribe { type job { id status description } } }"
                                            )
                                        })
                                    }
                                    webSocket.send(subScan.toString())
                                    webSocket.send(subJobs.toString())
                                }
                                "ping" -> {
                                    webSocket.send("""{"type":"pong"}""")
                                }
                                "next" -> {
                                    val id = msg["id"]?.jsonPrimitive?.content
                                    if (id == "sub_scan") {
                                        onServerEventMutated()
                                    } else if (id == "sub_jobs") {
                                        val data = msg["payload"]?.jsonObject?.get("data")?.jsonObject
                                        val jobEvt = data?.get("jobsSubscribe")?.jsonObject
                                        val evtType = jobEvt?.get("type")?.jsonPrimitive?.content
                                        val jobStatus = jobEvt?.get("job")?.jsonObject
                                            ?.get("status")?.jsonPrimitive?.content
                                        if (evtType == "REMOVE" || jobStatus in setOf("FINISHED", "CANCELLED")) {
                                            onServerEventMutated()
                                        }
                                    }
                                }
                            }
                        }
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        closedSignal.complete(Unit)
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        closedSignal.complete(Unit)
                    }
                }

                activeSocket = client.newWebSocket(req, listener)
                closedSignal.await()
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(20_000L)
            }
        }
    }

    private fun buildWsUrl(normalizedBaseUrl: String): String? {
        val trimmed = normalizedBaseUrl.trimEnd('/')
        return when {
            trimmed.startsWith("https://", ignoreCase = true) ->
                "wss://${trimmed.substringAfter("://")}/graphql"
            trimmed.startsWith("http://", ignoreCase = true) ->
                "ws://${trimmed.substringAfter("://")}/graphql"
            else -> null
        }
    }
}
