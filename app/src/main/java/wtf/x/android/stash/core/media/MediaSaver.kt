package wtf.x.android.stash.core.media

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import wtf.x.android.stash.R
import wtf.x.android.stash.core.util.AppLocaleManager
import wtf.x.android.stash.data.network.DynamicStashHttpClient
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaSaver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val httpClient: DynamicStashHttpClient
) {
    suspend fun saveImageToGallery(
        rawUrl: String,
        suggestedName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = httpClient.resolveMediaUrl(rawUrl)
                ?: throw IllegalArgumentException(AppLocaleManager.getString(context, R.string.err_invalid_image_url))

            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException(
                        AppLocaleManager.getString(context, R.string.err_download_failed_http, resp.code)
                    )
                }
                val mimeType = resp.header("Content-Type")?.substringBefore(';')?.trim()
                    ?.takeIf { it.startsWith("image/") }
                    ?: "image/jpeg"
                val ext = when (mimeType) {
                    "image/png" -> "png"
                    "image/webp" -> "webp"
                    "image/gif" -> "gif"
                    else -> "jpg"
                }
                val cleanBase = suggestedName.replace(Regex("[^a-zA-Z0-9_\\-\\u4e00-\\u9fa5]"), "_")
                    .trim('_').ifEmpty { "stash_image_${System.currentTimeMillis()}" }
                val fileName = if (cleanBase.endsWith(".$ext", ignoreCase = true)) cleanBase else "$cleanBase.$ext"

                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Stash")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException(AppLocaleManager.getString(context, R.string.err_create_media_file))

                resolver.openOutputStream(uri)?.use { out ->
                    resp.body.byteStream().copyTo(out)
                } ?: throw IllegalStateException(AppLocaleManager.getString(context, R.string.err_write_media_file))

                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                "Pictures/Stash/$fileName"
            }
        }
    }
}
