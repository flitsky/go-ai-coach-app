package com.worksoc.goaicoach.application.topmoves

import com.worksoc.goaicoach.application.analysis.CachedAnalysisResult
import com.worksoc.goaicoach.application.contract.AnalysisCacheKey
import com.worksoc.goaicoach.application.engine.EngineAnalysisClient
import com.worksoc.goaicoach.application.session.GameSessionControllerState
import com.worksoc.goaicoach.application.session.TopMoveAnalysisFailureDisplayPlan
import com.worksoc.goaicoach.application.session.TopMoveAnalysisUpdate
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.policy.EngineOperationRequest
import com.worksoc.goaicoach.shared.policy.EngineOperationResultGuard

class TopMovesController(
    private val engineClient: EngineAnalysisClient,
    private val currentControllerState: () -> GameSessionControllerState,
    private val isGameEnded: () -> Boolean,
    private val isEngineReady: () -> Boolean,
    private val isEngineBusy: () -> Boolean,
    /**
     * 엔진의 오퍼레이션 락이 지금 쥐여 있는가(`EngineLifecycleClient.isEngineOperationInFlight`, refactor backlog #15).
     * **자동 요청을 미룰지·미룬 것을 다시 걸지 가르는 데만** 본다 — [isEngineBusy](세대로 거른 장부)가 모르는 낡은 작업이
     * 엔진을 쥐고 있으면 띄워 봐야 곧바로 포기한다. 띄웠다 포기하면 busy가 켜졌다 꺼지며 트리거 효과가 다시 돌아 요청과
     * 포기가 되풀이될 수 있다. ⚠️ 손으로 켠 요청·표시 게이트([showForCurrentState])에는 섞지 않는다 — 거기서 "바쁨"은
     * 토글을 끄고 "사람 차례에만" 문구를 띄운다. 손으로 켠 요청이 포기하면 [deferAfterBusy]가 미룬다.
     */
    private val isEngineOperationInFlight: () -> Boolean,
    private val shouldShowResumePrompt: () -> Boolean,
    private val currentPlayerSetup: () -> PlayerSetup,
    private val showMoveReviewEnabled: () -> Boolean,
    private val pendingPostUndoEngineSync: () -> Boolean,
    private val analysisCacheEnabled: () -> Boolean,
    private val cachedResultFor: (AnalysisCacheKey) -> CachedAnalysisResult?,
    private val currentGameState: () -> GameState,
    private val currentAnalysisKey: () -> AnalysisCacheKey?,
    private val currentSessionGeneration: () -> Long,
    private val launchEngineOperation: (EngineOperationRequest, suspend () -> Unit) -> Unit,
    private val applyLaunchUpdate: (TopMoveAnalysisLaunchStateUpdate) -> Unit,
    private val applyTopMoveAnalysisUpdate: (TopMoveAnalysisUpdate, AnalysisCacheKey) -> Unit,
    private val putUndoRestoreCache: (AnalysisCacheKey, CachedAnalysisResult) -> Unit,
    private val putAnalysisCache: (AnalysisCacheKey, CachedAnalysisResult) -> Unit,
    private val applyFailureDisplay: (TopMoveAnalysisFailureDisplayPlan) -> Unit,
    private val appendEngineOperationDiscardLog: (EngineOperationResultGuard.Discard) -> Unit,
    private val applyShowTopMovesStateUpdate: (ShowTopMovesStateUpdate) -> Unit,
    private val deferredAutomaticAnalysis: TopMoveAnalysisDeferral,
) {
    fun requestAnalysis(targetState: GameState, automatic: Boolean, deep: Boolean = false) {
        if (automatic && (isEngineBusy() || isEngineOperationInFlight())) {
            deferredAutomaticAnalysis.defer(
                targetState = targetState,
                deep = deep,
            )
            return
        }
        runTopMoveAnalysisApplication(
            TopMoveAnalysisRunRequest(
                engineClient = engineClient,
                controllerState = currentControllerState(),
                targetState = targetState,
                deep = deep,
                automatic = automatic,
                pendingPostUndoEngineSync = pendingPostUndoEngineSync(),
                isGameEnded = isGameEnded(),
                isEngineReady = isEngineReady(),
                isEngineBusy = isEngineBusy(),
                shouldShowResumePrompt = shouldShowResumePrompt(),
                playerSetup = currentPlayerSetup(),
                showMoveReviewEnabled = showMoveReviewEnabled(),
                analysisCacheEnabled = analysisCacheEnabled(),
                cachedResultFor = cachedResultFor,
                currentState = currentGameState,
                currentAnalysisKey = currentAnalysisKey,
                currentSessionGeneration = currentSessionGeneration,
                launchEngineOperation = launchEngineOperation,
                applyLaunchUpdate = applyLaunchUpdate,
                applyTopMoveAnalysisUpdate = applyTopMoveAnalysisUpdate,
                putUndoRestoreCache = putUndoRestoreCache,
                putAnalysisCache = putAnalysisCache,
                applyFailureDisplay = applyFailureDisplay,
                appendEngineOperationDiscardLog = appendEngineOperationDiscardLog,
                deferAfterBusy = ::deferAfterBusy,
                releaseDiscardedAnalysisKey = ::releaseDiscardedAnalysisKey,
            ),
        )
    }

    /**
     * 엔진이 다른 오퍼레이션을 하고 있어 분석이 기다리지 않고 포기했다(refactor backlog #15). 실패로 보이지 않고, 자동
     * 요청이 바쁠 때 늘 가던 길([deferredAutomaticAnalysis])로 미룬다 — 엔진이 한가해지면 [resumeDeferredAnalysisIfIdle]이
     * 다시 건다. 손으로 켠 요청도 같다(다시 걸 때는 자동 요청으로 간다 — 켜 둔 토글이 그 조건을 채운다).
     */
    private fun deferAfterBusy(deferral: TopMoveAnalysisCompletionApplyPlan.Defer) {
        deferredAutomaticAnalysis.defer(
            targetState = deferral.targetState,
            deep = deferral.deep,
        )
        applyLaunchUpdate(
            TopMoveAnalysisLaunchStateUpdate(
                analysisState = currentControllerState().core.analysisState.releaseDeferredTopMoveAnalysisKey(),
            ),
        )
    }

    /** 버린 분석이 걸어 둔 키를 푼다. 그사이 다른 분석이 제 키를 걸었으면 그대로 둔다 — 풀면 같은 분석이 두 번 돈다. */
    private fun releaseDiscardedAnalysisKey(analysisKey: AnalysisCacheKey) {
        val analysisState = currentControllerState().core.analysisState
        if (analysisState.lastAnalysisKey != analysisKey) return
        applyLaunchUpdate(TopMoveAnalysisLaunchStateUpdate(analysisState = analysisState.releaseDeferredTopMoveAnalysisKey()))
    }

    fun resumeDeferredAnalysisIfIdle(): Boolean {
        val request = deferredAutomaticAnalysis.takeWhenIdle(isEngineBusy() || isEngineOperationInFlight()) ?: return false
        requestAnalysis(
            targetState = request.targetState,
            automatic = true,
            deep = request.deep,
        )
        return true
    }

    /**
     * 추천 수를 켠다. [everyMove]는 메뉴·설정의 「매 수 추천」 스위치다 — 대국 화면의 「추천 수」 단추와 달리 지금 못 물어보는
     * 때에도 설정은 켜진다([toShowTopMovesApplicationPlan]).
     */
    fun showForCurrentState(everyMove: Boolean = false) {
        runShowTopMovesApplication(
            ShowTopMovesRunRequest(
                controllerState = currentControllerState(),
                isGameEnded = isGameEnded(),
                isEngineReady = isEngineReady(),
                isEngineBusy = isEngineBusy(),
                shouldShowResumePrompt = shouldShowResumePrompt(),
                playerSetup = currentPlayerSetup(),
                everyMove = everyMove,
                applyUpdate = applyShowTopMovesStateUpdate,
                requestAnalysis = { analysisRequest ->
                    requestAnalysis(
                        targetState = analysisRequest.targetState,
                        automatic = false,
                        deep = analysisRequest.deep,
                    )
                },
            ),
        )
    }

    fun hide() {
        deferredAutomaticAnalysis.clear()
        runHideTopMovesApplication(
            HideTopMovesRunRequest(
                controllerState = currentControllerState(),
                applyUpdate = applyShowTopMovesStateUpdate,
            ),
        )
    }
}
