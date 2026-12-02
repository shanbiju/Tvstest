package com.rtrconnect.app

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GattOperationQueueTest {
    @Test
    fun callbacksReleaseOneOperationAtATime() = runTest {
        val queue = GattOperationQueue()
        val writes = mutableListOf<GattStep>()
        val job = async {
            runGattQueue(ApachePassiveProfile.steps) { step ->
                queue.perform(step.characteristic.toString()) { writes.add(step) }
            }
        }
        for ((index, step) in ApachePassiveProfile.steps.withIndex()) {
            runCurrent()
            assertEquals(ApachePassiveProfile.steps.take(index + 1), writes)
            queue.complete("unrelated callback", 0)
            runCurrent()
            assertFalse(job.isCompleted)
            assertEquals(index + 1, writes.size)
            queue.complete(step.characteristic.toString(), 0)
        }
        job.await()
    }

    @Test
    fun missingCallbackTimesOutAndReleasesQueue() = runTest {
        val queue = GattOperationQueue()
        val pending = async { runCatching { queue.perform("read", timeoutMs = 500) { true } } }
        runCurrent()
        advanceTimeBy(500)
        assertEquals("Timed out: read", pending.await().exceptionOrNull()?.message)
        val next = async { queue.perform("rssi") { true } }
        runCurrent()
        queue.complete("read", 0)
        assertFalse(next.isCompleted)
        queue.complete("rssi", 0)
        next.await()
    }

    @Test
    fun disconnectionAbortsPendingOperation() = runTest {
        val queue = GattOperationQueue()
        val job = async { runCatching { queue.perform("cccd") { true } } }
        runCurrent()
        queue.fail("GATT disconnected")
        assertEquals("GATT disconnected", job.await().exceptionOrNull()?.message)
    }

    @Test
    fun rejectionAndGattErrorPropagate() = runTest {
        val queue = GattOperationQueue()
        assertEquals("Android rejected read", runCatching {
            queue.perform("read") { false }
        }.exceptionOrNull()?.message)
        val current = async { runCatching { queue.perform("cccd") { true } } }
        runCurrent()
        queue.complete("cccd", 5)
        assertEquals("cccd returned GATT status 5", current.await().exceptionOrNull()?.message)
    }
}
