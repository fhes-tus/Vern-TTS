package com.veritas.reader

import kotlin.coroutines.cancellation.CancellationException

/**
 * [runCatching] for code that suspends. Plain runCatching also catches the cancellation of the
 * coroutine, so leaving a screen looked like a failure and the work carried on. This lets
 * cancellation through and catches everything else.
 */
internal inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Throwable) {
    Result.failure(failure)
}
