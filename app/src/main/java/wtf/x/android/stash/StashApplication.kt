package wtf.x.android.stash

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.gif.AnimatedImageDecoder
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.Dispatchers
import wtf.x.android.stash.data.local.SettingsDataStore
import wtf.x.android.stash.data.network.DynamicStashHttpClient
import javax.inject.Inject

@HiltAndroidApp
class StashApplication : Application(), SingletonImageLoader.Factory {

    @Inject
    lateinit var httpClient: DynamicStashHttpClient

    @Inject
    lateinit var settingsDataStore: SettingsDataStore

    override fun newImageLoader(context: Context): ImageLoader {
        val diskMb = settingsDataStore.settingsFlow.value.diskCacheSizeMb.coerceIn(64, 4096)
        return ImageLoader.Builder(context)
            .components {
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = { httpClient }
                    )
                )
                add(AnimatedImageDecoder.Factory())
                add(SvgDecoder.Factory())
            }
            .decoderCoroutineContext(Dispatchers.Default.limitedParallelism(6))
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.28)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("stash_image_cache"))
                    .maxSizeBytes(diskMb.toLong() * 1024L * 1024L)
                    .build()
            }
            .crossfade(140)
            .build()
    }
}
