package com.rtrconnect.app

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Serializes callback-driven Android operations. Confine calls to the transport dispatcher. */
internal class GattOperationQueue {
    private data class Operation(val key: String, val result: CompletableDeferred<Unit>)

    private var pending: Operation? = null

    suspend fun perform(key: String, timeoutMs: Long = 8_000, start: () -> Boolean) {
        check(pending == null) { "GATT operation already in flight" }
        val operation = Operation(key, CompletableDeferred())
        pending = operation
        try {
            check(start()) { "Android rejected $key" }
            withTimeoutOrNull(timeoutMs) { operation.result.await() } ?: error("Timed out: $key")
        } finally {
            if (pending === operation) pending = null
        }
    }

    fun complete(key: String, status: Int, onSuccess: () -> Unit = {}) {
        val operation = pending?.takeIf { it.key == key } ?: return
        if (operation.result.isCompleted) return
        if (status == 0) {
            onSuccess()
            operation.result.complete(Unit)
        } else operation.result.completeExceptionally(IllegalStateException("$key returned GATT status $status"))
    }

    fun fail(detail: String) {
        pending?.result?.completeExceptionally(IllegalStateException(detail))
    }

    fun reset() {
        pending?.result?.cancel()
        pending = null
    }
}
