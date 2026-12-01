package wtf.x.android.stash.core.util

import kotlinx.coroutines.CancellationException

/**
 * Like [kotlin.runCatching], except [CancellationException] is always rethrown so structured
 * concurrency in ViewModel / Repository coroutines is never swallowed as a failure state.
 */
suspend inline fun <R> runSuspendCatching(block: () -> R): Result<R> {
    return try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }
}
