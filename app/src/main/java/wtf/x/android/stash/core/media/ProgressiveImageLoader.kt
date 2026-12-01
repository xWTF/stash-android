package wtf.x.android.stash.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.memory.MemoryCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import wtf.x.android.stash.data.network.DynamicStashHttpClient
import java.io.File
import java.security.MessageDigest
import java.util.PriorityQueue
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.max

enum class DecodePriority {
    /** Currently visible image on screen — jumps to head of queue & uses reserved fast-lane decode slot! */
    CURRENT_VISIBLE,
    /** Off-screen neighbor composed by Pager beyondViewportPageCount — yields until current image finishes */
    ADJACENT_PAGE,
    /** Background lookahead preload — sequentialized (max 1 slot), yields whenever current image is loading */
    BACKGROUND_PRELOAD
}

sealed interface ProgressiveDecodeStage {
    /** Complete full-frame fast subsampled pass (only for huge >3MB images, zero grey bars!) */
    data class PreviewPass(val bitmap: ImageBitmap, val intrinsicRatio: Float) : ProgressiveDecodeStage
    /** Final full-clarity hardware-accelerated decode with EXIF-accurate dimensions */
    data class FinalFull(val bitmap: ImageBitmap, val intrinsicRatio: Float) : ProgressiveDecodeStage
    data object Failed : ProgressiveDecodeStage
}

/**
 * Priority-aware, non-preemptive jump-the-queue image loader & decoder for Stash Viewer:
 * 1. **Current-Image Jump-Queue (`插队解码`)**:
 *    - Total concurrent hardware decodes = 2, while background/adjacent decodes are capped at 1 slot.
 *    - Even if 1 preload has ALREADY entered native `ImageDecoder` (which runs uninterrupted to completion
 *      and caches into RAM), the 2nd fast-lane slot is immediately available for `CURRENT_VISIBLE` with 0ms wait,
 *      and `CURRENT_VISIBLE` always cuts ahead of all queued preloads!
 * 2. **Network Yielding & Single-Flight Reuse**:
 *    - While `CURRENT_VISIBLE` is downloading/decoding, pending `ADJACENT_PAGE` and `BACKGROUND_PRELOAD` tasks
 *      hold off starting new HTTP calls so the current image gets 100% network bandwidth.
 *    - If the user swipes onto an image whose preload download is already in flight, `CURRENT_VISIBLE` joins
 *      that exact in-flight download seamlessly instead of starting a duplicate HTTP request!
 * 3. **EXIF-Accurate Zero-Artifact Rendering**:
 *    - Reads post-EXIF-rotation `info.size` inside `ImageDecoder` so rotated portrait images never squish/stretch.
 */
@Singleton
class ProgressiveImageLoader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val httpClient: DynamicStashHttpClient
) {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val decodeDispatcher = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "stash-priority-decoder").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private val viewerStreamCacheDir: File by lazy {
        File(context.cacheDir, "stash_viewer_originals").apply { mkdirs() }
    }

    /** Count of actively loading CURRENT_VISIBLE images (non-cached). Background tasks yield while > 0. */
    private val activeCurrentLoads = MutableStateFlow(0)

    // --- Single-flight HTTP download deduplication ---
    private class InFlightDownload(
        val deferred: Deferred<File?>,
        var waiters: Int = 0
    )

    private val downloadMutex = Mutex()
    private val inFlightDownloads = HashMap<String, InFlightDownload>()

    // --- Non-preemptive Priority Decode Queue (maxTotal = 2, maxBackground = 1) ---
    private class DecodeTicket(
        val priority: DecodePriority,
        val distanceRank: Int,
        val seq: Long,
        val cont: CancellableContinuation<Unit>
    ) : Comparable<DecodeTicket> {
        override fun compareTo(other: DecodeTicket): Int {
            val pCmp = this.priority.ordinal.compareTo(other.priority.ordinal)
            if (pCmp != 0) return pCmp
            if (this.priority == DecodePriority.CURRENT_VISIBLE) {
                // LIFO for current page: newest visible page always goes first!
                return other.seq.compareTo(this.seq)
            }
            val dCmp = this.distanceRank.compareTo(other.distanceRank)
            if (dCmp != 0) return dCmp
            return this.seq.compareTo(other.seq)
        }
    }

    private val queueLock = Any()
    private val waitingTickets = PriorityQueue<DecodeTicket>()
    private var runningTotalDecodes = 0
    private var runningBackgroundDecodes = 0
    private var ticketSeq = 0L

    fun loadProgressive(
        fullUrl: String,
        targetMaxDimPx: Int = 2560,
        preferWideGamutHdr: Boolean = true,
        priority: DecodePriority = DecodePriority.CURRENT_VISIBLE
    ): Flow<ProgressiveDecodeStage> = flow {
        val coilLoader = SingletonImageLoader.get(context)
        val memKey = StashCacheKeys.full(fullUrl) + if (targetMaxDimPx > 2600) "_hi" else ""

        // 1. Instant 0ms RAM cache hit (populated by ImagePreloader or prior view!)
        val cached = coilLoader.memoryCache?.get(MemoryCache.Key(memKey))
            ?: if (targetMaxDimPx <= 2600) coilLoader.memoryCache?.get(MemoryCache.Key(StashCacheKeys.full(fullUrl))) else null
        if (cached != null) {
            val bmp = (cached.image as? BitmapImage)?.bitmap
            if (bmp != null && bmp.width > 0 && bmp.height > 0) {
                emit(
                    ProgressiveDecodeStage.FinalFull(
                        bitmap = bmp.asImageBitmap(),
                        intrinsicRatio = bmp.width.toFloat() / bmp.height.toFloat()
                    )
                )
                return@flow
            }
        }

        val isCurrent = priority == DecodePriority.CURRENT_VISIBLE
        if (isCurrent) {
            activeCurrentLoads.update { it + 1 }
        }

        try {
            // Non-current pages yield until the currently viewed image finishes downloading & decoding!
            yieldToCurrentPageIfNeeded(priority)

            // 2. Check DiskCache / Viewer file cache or join single-flight download
            var readyFile: File? = null
            val diskSnap = coilLoader.diskCache?.openSnapshot(fullUrl)
            try {
                val coilDiskFile = diskSnap?.data?.toFile()
                readyFile = if (coilDiskFile != null && coilDiskFile.exists() && coilDiskFile.length() > 64L) {
                    coilDiskFile
                } else {
                    obtainOrDownloadFile(fullUrl)
                }

                currentCoroutineContext().ensureActive()
                val fileToDecode = readyFile
                if (fileToDecode == null) {
                    emit(ProgressiveDecodeStage.Failed)
                    return@flow
                }

                // Re-check RAM cache in case an already-running preload finished decoding while we awaited the file!
                val postDownloadCached = coilLoader.memoryCache?.get(MemoryCache.Key(memKey))
                    ?: if (targetMaxDimPx <= 2600) coilLoader.memoryCache?.get(MemoryCache.Key(StashCacheKeys.full(fullUrl))) else null
                if (postDownloadCached != null) {
                    val bmp = (postDownloadCached.image as? BitmapImage)?.bitmap
                    if (bmp != null && bmp.width > 0 && bmp.height > 0) {
                        emit(
                            ProgressiveDecodeStage.FinalFull(
                                bitmap = bmp.asImageBitmap(),
                                intrinsicRatio = bmp.width.toFloat() / bmp.height.toFloat()
                            )
                        )
                        return@flow
                    }
                }

                yieldToCurrentPageIfNeeded(priority)

                // 3. Fast subsampled full-frame preview pass ONLY for >3MB files when viewing current page
                if (isCurrent && fileToDecode.length() > 3_000_000L && targetMaxDimPx <= 2600) {
                    currentCoroutineContext().ensureActive()
                    val previewPair = runWithPriorityDecodeSlot(priority, distanceRank = 0) {
                        decodeWithImageDecoder(
                            file = fileToDecode,
                            targetMaxDimPx = 1080,
                            sampleDivisor = 4,
                            preferWideGamutHdr = false
                        )
                    }
                    if (previewPair != null) {
                        val (midBmp, ratio) = previewPair
                        emit(ProgressiveDecodeStage.PreviewPass(midBmp.asImageBitmap(), ratio))
                    }
                }

                // 4. Final full-clarity hardware decode — jumps ahead of all queued preloads;
                //    once inside native ImageDecoder, finishes uninterrupted & writes to RAM cache!
                currentCoroutineContext().ensureActive()
                val finalDecoded = runWithPriorityDecodeSlot(priority, distanceRank = if (isCurrent) 0 else 1) {
                    // Check RAM cache once more inside slot in case a concurrent preload just wrote it
                    val existing = coilLoader.memoryCache?.get(MemoryCache.Key(memKey))
                    val existingBmp = (existing?.image as? BitmapImage)?.bitmap
                    if (existingBmp != null && existingBmp.width > 0 && existingBmp.height > 0) {
                        existingBmp to (existingBmp.width.toFloat() / existingBmp.height.toFloat())
                    } else {
                        decodeWithImageDecoder(
                            file = fileToDecode,
                            targetMaxDimPx = targetMaxDimPx,
                            sampleDivisor = 1,
                            preferWideGamutHdr = preferWideGamutHdr
                        )?.also { (bmp, _) ->
                            coilLoader.memoryCache?.set(
                                MemoryCache.Key(memKey),
                                MemoryCache.Value(bmp.asImage())
                            )
                        }
                    }
                }

                if (finalDecoded != null) {
                    val (finalBmp, ratio) = finalDecoded
                    emit(ProgressiveDecodeStage.FinalFull(finalBmp.asImageBitmap(), ratio))
                } else {
                    emit(ProgressiveDecodeStage.Failed)
                }
            } finally {
                diskSnap?.close()
            }
        } finally {
            if (isCurrent) {
                activeCurrentLoads.update { (it - 1).coerceAtLeast(0) }
                dispatchNextDecodeTickets()
            }
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Background lookahead preload entry point used by [ImagePreloader]:
     * Shares 100% of disk cache, RAM cache (`StashCacheKeys.full`), single-flight HTTP downloads,
     * and yields both network & decode slots whenever `CURRENT_VISIBLE` is active!
     */
    suspend fun preloadFullImage(
        fullUrl: String,
        distanceRank: Int,
        preferWideGamutHdr: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        val coilLoader = SingletonImageLoader.get(context)
        val memKey = StashCacheKeys.full(fullUrl)
        if (coilLoader.memoryCache?.get(MemoryCache.Key(memKey)) != null) {
            return@withContext true
        }

        // Wait until the user's currently viewed image has 100% finished before touching network!
        yieldToCurrentPageIfNeeded(DecodePriority.BACKGROUND_PRELOAD)
        currentCoroutineContext().ensureActive()

        val diskSnap = coilLoader.diskCache?.openSnapshot(fullUrl)
        try {
            val fileToDecode = diskSnap?.data?.toFile()?.takeIf { it.exists() && it.length() > 64L }
                ?: obtainOrDownloadFile(fullUrl)
                ?: return@withContext false

            if (coilLoader.memoryCache?.get(MemoryCache.Key(memKey)) != null) {
                return@withContext true
            }

            // Wait again if user swiped to a new page while this preload was downloading!
            yieldToCurrentPageIfNeeded(DecodePriority.BACKGROUND_PRELOAD)
            currentCoroutineContext().ensureActive()

            val decoded = runWithPriorityDecodeSlot(
                priority = DecodePriority.BACKGROUND_PRELOAD,
                distanceRank = distanceRank
            ) {
                // Once inside the decode slot, runs uninterrupted (`NonCancellable`) and populates RAM cache!
                if (coilLoader.memoryCache?.get(MemoryCache.Key(memKey)) != null) {
                    return@runWithPriorityDecodeSlot true
                }
                val res = decodeWithImageDecoder(
                    file = fileToDecode,
                    targetMaxDimPx = 2560,
                    sampleDivisor = 1,
                    preferWideGamutHdr = preferWideGamutHdr
                )
                if (res != null) {
                    coilLoader.memoryCache?.set(
                        MemoryCache.Key(memKey),
                        MemoryCache.Value(res.first.asImage())
                    )
                    true
                } else {
                    false
                }
            }
            decoded
        } finally {
            diskSnap?.close()
        }
    }

    private suspend fun yieldToCurrentPageIfNeeded(priority: DecodePriority) {
        if (priority != DecodePriority.CURRENT_VISIBLE) {
            activeCurrentLoads.first { it == 0 }
        }
    }

    private suspend fun <T> runWithPriorityDecodeSlot(
        priority: DecodePriority,
        distanceRank: Int,
        decodeBlock: () -> T
    ): T {
        val isCurrent = priority == DecodePriority.CURRENT_VISIBLE
        acquireDecodeSlot(priority, distanceRank)
        // Once a task has acquired a decode slot and entered ImageDecoder, do NOT interrupt it mid-decode!
        return withContext(NonCancellable + decodeDispatcher) {
            try {
                decodeBlock()
            } finally {
                releaseDecodeSlot(isCurrent)
            }
        }
    }

    private suspend fun acquireDecodeSlot(priority: DecodePriority, distanceRank: Int) {
        val isCurrent = priority == DecodePriority.CURRENT_VISIBLE
        suspendCancellableCoroutine { cont ->
            val ticket: DecodeTicket?
            synchronized(queueLock) {
                val canRunNow = if (isCurrent) {
                    runningTotalDecodes < 2
                } else {
                    runningTotalDecodes == 0 && activeCurrentLoads.value == 0 &&
                        waitingTickets.none { it.priority == DecodePriority.CURRENT_VISIBLE }
                }
                if (canRunNow) {
                    runningTotalDecodes++
                    if (!isCurrent) runningBackgroundDecodes++
                    ticket = null
                    cont.resume(Unit)
                } else {
                    val created = DecodeTicket(
                        priority = priority,
                        distanceRank = distanceRank,
                        seq = ++ticketSeq,
                        cont = cont
                    )
                    waitingTickets.add(created)
                    ticket = created
                }
            }
            if (ticket != null) {
                cont.invokeOnCancellation {
                    synchronized(queueLock) {
                        waitingTickets.remove(ticket)
                    }
                }
            }
        }
    }

    private fun releaseDecodeSlot(wasCurrent: Boolean) {
        synchronized(queueLock) {
            runningTotalDecodes = (runningTotalDecodes - 1).coerceAtLeast(0)
            if (!wasCurrent) {
                runningBackgroundDecodes = (runningBackgroundDecodes - 1).coerceAtLeast(0)
            }
        }
        dispatchNextDecodeTickets()
    }

    private fun dispatchNextDecodeTickets() {
        val toResume = mutableListOf<CancellableContinuation<Unit>>()
        synchronized(queueLock) {
            while (waitingTickets.isNotEmpty() && runningTotalDecodes < 2) {
                val head = waitingTickets.peek() ?: break
                if (!head.cont.isActive) {
                    waitingTickets.poll()
                    continue
                }
                val headIsCurrent = head.priority == DecodePriority.CURRENT_VISIBLE
                if (headIsCurrent) {
                    waitingTickets.poll()
                    runningTotalDecodes++
                    toResume.add(head.cont)
                } else if (runningTotalDecodes == 0 && runningBackgroundDecodes == 0 && activeCurrentLoads.value == 0) {
                    waitingTickets.poll()
                    runningTotalDecodes++
                    runningBackgroundDecodes++
                    toResume.add(head.cont)
                } else {
                    break
                }
            }
        }
        for (c in toResume) {
            c.resume(Unit)
        }
    }

    private suspend fun obtainOrDownloadFile(url: String): File? {
        val localFile = cacheFileForUrl(url)
        if (localFile.exists() && localFile.length() > 64L) {
            return localFile
        }

        val entry = downloadMutex.withLock {
            if (localFile.exists() && localFile.length() > 64L) {
                return localFile
            }
            val existing = inFlightDownloads[url]
            if (existing != null && !existing.deferred.isCompleted) {
                existing.waiters++
                existing
            } else {
                val createdDeferred = ioScope.async {
                    downloadCompleteFile(url, localFile)
                    localFile.takeIf { it.exists() && it.length() > 64L }
                }
                InFlightDownload(createdDeferred, waiters = 1).also {
                    inFlightDownloads[url] = it
                }
            }
        }

        return try {
            entry.deferred.await()
        } finally {
            withContext(NonCancellable) {
                downloadMutex.withLock {
                    entry.waiters = (entry.waiters - 1).coerceAtLeast(0)
                    if (entry.deferred.isCompleted) {
                        if (inFlightDownloads[url] === entry) {
                            inFlightDownloads.remove(url)
                        }
                    } else if (entry.waiters == 0) {
                        // Short 150ms handoff grace window so an ADJACENT/PRELOAD upgrading to CURRENT_VISIBLE
                        // on page swipe keeps its half-finished HTTP stream without resetting the connection!
                        ioScope.launch {
                            delay(150L)
                            downloadMutex.withLock {
                                val cur = inFlightDownloads[url]
                                if (cur === entry && cur.waiters == 0) {
                                    inFlightDownloads.remove(url)
                                    if (!cur.deferred.isCompleted) {
                                        cur.deferred.cancel()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun downloadCompleteFile(url: String, destFile: File) {
        val tmpFile = File(destFile.parentFile, "${destFile.name}.part_${System.nanoTime()}")
        try {
            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return
                tmpFile.outputStream().buffered(65_536).use { fileOut ->
                    val chunk = ByteArray(65_536)
                    val stream = resp.body.byteStream()
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = stream.read(chunk)
                        if (read == -1) break
                        fileOut.write(chunk, 0, read)
                    }
                }
                if (tmpFile.length() > 0L) {
                    if (destFile.exists()) destFile.delete()
                    tmpFile.renameTo(destFile)
                    pruneViewerCacheIfNeeded()
                }
            }
        } catch (_: Exception) {
            tmpFile.delete()
        }
    }

    private fun decodeWithImageDecoder(
        file: File,
        targetMaxDimPx: Int,
        sampleDivisor: Int,
        preferWideGamutHdr: Boolean
    ): Pair<Bitmap, Float>? = runCatching {
        var resolvedRatio = 1f
        val source = ImageDecoder.createSource(file)
        val bmp = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE
            decoder.isMutableRequired = false
            if (preferWideGamutHdr && info.colorSpace?.isWideGamut == true) {
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.DISPLAY_P3))
            }
            // info.size ALREADY reflects EXIF rotation (90°/270° swapped cleanly by Android C++ ImageDecoder)!
            val realW = info.size.width.coerceAtLeast(1)
            val realH = info.size.height.coerceAtLeast(1)
            resolvedRatio = realW.toFloat() / realH.toFloat()

            if (sampleDivisor > 1 && max(realW, realH) >= targetMaxDimPx * 2) {
                decoder.setTargetSampleSize(sampleDivisor)
            } else {
                val maxSrc = max(realW, realH)
                if (maxSrc > targetMaxDimPx) {
                    val scale = targetMaxDimPx.toFloat() / maxSrc.toFloat()
                    val dstW = (realW * scale).toInt().coerceAtLeast(1)
                    val dstH = (realH * scale).toInt().coerceAtLeast(1)
                    decoder.setTargetSize(dstW, dstH)
                }
            }
        }
        bmp to resolvedRatio
    }.getOrNull()

    private fun cacheFileForUrl(url: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(32)
        return File(viewerStreamCacheDir, "img_$digest.bin")
    }

    fun diskCacheBytes(): Long {
        return viewerStreamCacheDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    fun clearDiskCache() {
        runCatching {
            viewerStreamCacheDir.listFiles()?.forEach { it.delete() }
        }
    }

    private fun pruneViewerCacheIfNeeded() {
        runCatching {
            val files = viewerStreamCacheDir.listFiles() ?: return
            if (files.size <= 56) return
            val sorted = files.sortedBy { it.lastModified() }
            sorted.take((files.size - 42).coerceAtLeast(0)).forEach { it.delete() }
        }
    }
}
