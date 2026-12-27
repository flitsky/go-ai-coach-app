package com.worksoc.goaicoach.application.concurrency

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** 시간 초과와 취소는 같은 예외 계열이다 — 가르는 것은 **이 일이 아직 살아 있는가**뿐이다. */
class CancellationAwareCatchingTest {
    @Test
    fun aCancelledJobDoesNotGoOnWithAFailureInItsHand() = runBlocking {
        var wentOn = false
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            runCatchingUnlessCancelled { awaitCancellation() }
            wentOn = true
        }

        job.cancel()
        job.join()

        assertFalse(wentOn, "취소된 차례가 끝난 결과처럼 이어졌다")
    }

    @Test
    fun anEngineTimeoutIsAFailureTheCallerCanReplace() = runBlocking {
        val result = runCatchingUnlessCancelled { withTimeout(1L) { awaitCancellation() } }

        assertTrue(result.isFailure)
    }
}
