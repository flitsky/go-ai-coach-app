package com.worksoc.goaicoach.application.topmoves

internal fun applyTopMoveAnalysisCompletionApplication(
    request: TopMoveAnalysisCompletionApplyRunRequest,
) {
    when (val applyPlan = request.applyPlan) {
        is TopMoveAnalysisCompletionApplyPlan.ApplySuccess -> {
            request.applyTopMoveAnalysisUpdate(applyPlan.update, applyPlan.analysisKey)
            applyPlan.update.undoRestoreResult?.let { cached ->
                request.putUndoRestoreCache(applyPlan.analysisKey, cached)
            }
            applyPlan.update.cachedResult?.let { cached ->
                request.putAnalysisCache(applyPlan.analysisKey, cached)
            }
        }

        is TopMoveAnalysisCompletionApplyPlan.ApplyFailure ->
            request.applyFailureDisplay(applyPlan.display)

        is TopMoveAnalysisCompletionApplyPlan.Discard -> {
            request.appendEngineOperationDiscardLog(applyPlan.discard)
            // 키를 쥔 채 버리면 같은 국면의 자동 요청이 "같은 키"로 건너뛰어진다 — 추천 수를 켰는데 판이 빈 채로 남는다.
            request.releaseDiscardedAnalysisKey()
        }

        is TopMoveAnalysisCompletionApplyPlan.Defer ->
            request.deferAfterBusy(applyPlan)
    }
}
