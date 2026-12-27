package com.worksoc.goaicoach.application.concurrency

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * [block]의 값, 또는 실패. **대신할 것이 있을 때만** 쓴다 — 형세 추정이 실패해도 AI의 수는 남고, 엔진의 계가가 실패해도 로컬
 * 계가가 남는다.
 *
 * `runCatching`과 다른 점은 하나다: **일 자체가 취소됐으면 올린다**(무르기·나가기·새 대국). 삼키면 취소된 일이 끝난 결과처럼
 * 위로 올라간다(refactor backlog #74). 엔진의 시간 초과는 `CancellationException`이지만 이 일의 취소가 아니므로 실패로 돌려준다 —
 * 둘을 가르는 것은 예외의 종류가 아니라 **이 일이 아직 살아 있는가**다.
 */
suspend fun <T> runCatchingUnlessCancelled(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (failure: Throwable) {
        currentCoroutineContext().ensureActive()
        Result.failure(failure)
    }
