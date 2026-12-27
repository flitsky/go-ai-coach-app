package com.worksoc.goaicoach.application.topmoves

import com.worksoc.goaicoach.application.autoai.shouldRequestTopMoveAnalysis
import com.worksoc.goaicoach.application.contract.AnalysisCacheKey
import com.worksoc.goaicoach.application.contract.TopMoveAnalysisPlan
import com.worksoc.goaicoach.application.session.GameSessionAnalysisState
import com.worksoc.goaicoach.application.session.GameSessionControllerState
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.enginecontract.AnalysisPreset
import com.worksoc.goaicoach.shared.enginecontract.CandidateMove
import com.worksoc.goaicoach.shared.policy.MoveAnalysisSnapshot

internal fun planShowTopMoves(
    reviewAnalysis: MoveAnalysisSnapshot,
    lastAnalysisKey: AnalysisCacheKey?,
    currentPlan: TopMoveAnalysisPlan,
    analysisPreset: AnalysisPreset,
    isEngineBusy: Boolean,
): ShowTopMovesPlan {
    if (reviewAnalysis.hasEngineCandidates && lastAnalysisKey == currentPlan.analysisKey) {
        val candidateMoves = reviewAnalysis.candidatesForDisplay()
        return ShowTopMovesPlan.ShowCached(
            candidateMoves = candidateMoves,
            engineMessage = "Showing ${candidateMoves.scoredCandidateCount()} scored best move from current ${analysisPreset.label} analysis.",
        )
    }

    return ShowTopMovesPlan.RequestAnalysis(
        deep = false,
        candidateMoves = emptyList(),
    )
}

internal fun GameSessionControllerState.toShowTopMovesPlan(
    isEngineBusy: Boolean,
): ShowTopMovesPlan =
    planShowTopMoves(
        reviewAnalysis = core.analysisState.reviewAnalysis,
        lastAnalysisKey = core.analysisState.lastAnalysisKey,
        currentPlan = buildTopMoveAnalysisPlan(
            targetState = gameState,
            engineProfile = core.runtimeState.engineProfile,
            analysisPreset = core.runtimeState.analysisPreset,
            deep = false,
        ),
        analysisPreset = core.runtimeState.analysisPreset,
        isEngineBusy = isEngineBusy,
    )

/**
 * 지금 못 물어보는 때(상대 차례 · 엔진이 바쁨 · 대국 밖)의 답은 누른 것에 따라 갈린다. 「추천 수」 단추는 이번 수의 표시라 도로 끄고,
 * 「매 수 추천」 스위치([everyMove])는 설정이라 **값만 켜 둔다** — 여기서 끄면 누른 스위치가 말없이 되돌아간다. 분석은 다음 사람
 * 차례의 자동 요청이 건다.
 */
fun GameSessionControllerState.toShowTopMovesApplicationPlan(
    isGameEnded: Boolean,
    isEngineReady: Boolean,
    isEngineBusy: Boolean,
    shouldShowResumePrompt: Boolean,
    playerSetup: PlayerSetup,
    everyMove: Boolean = false,
): ShowTopMovesApplicationPlan {
    if (
        !shouldRequestTopMoveAnalysis(
            isGameEnded = isGameEnded,
            isEngineReady = isEngineReady,
            isEngineBusy = isEngineBusy,
            shouldShowResumePrompt = shouldShowResumePrompt,
            playerSetup = playerSetup,
            targetState = gameState,
        )
    ) {
        return ShowTopMovesApplicationPlan(
            update = if (everyMove) {
                ShowTopMovesStateUpdate(
                    settingsState = settings.showTopMoves(),
                    analysisState = core.analysisState,
                    engineMessage = null,
                )
            } else {
                ShowTopMovesStateUpdate(
                    settingsState = settings.hideTopMoves(),
                    analysisState = core.analysisState.clearTopMoveSpots(),
                    engineMessage = "Top Moves is available only on human turns.",
                )
            },
        )
    }

    return when (val plan = toShowTopMovesPlan(isEngineBusy = isEngineBusy)) {
        is ShowTopMovesPlan.ShowCached ->
            ShowTopMovesApplicationPlan(
                update = ShowTopMovesStateUpdate(
                    settingsState = settings.showTopMoves(),
                    analysisState = core.analysisState.copy(candidateMoves = plan.candidateMoves),
                    engineMessage = plan.engineMessage,
                ),
            )

        is ShowTopMovesPlan.RequestAnalysis ->
            ShowTopMovesApplicationPlan(
                update = ShowTopMovesStateUpdate(
                    settingsState = settings.showTopMoves(),
                    analysisState = core.analysisState.copy(candidateMoves = plan.candidateMoves),
                    engineMessage = plan.engineMessage,
                ),
                analysisRequest = ShowTopMovesAnalysisRequest(
                    targetState = gameState,
                    deep = plan.deep,
                ),
            )
    }
}

internal fun runShowTopMovesApplication(request: ShowTopMovesRunRequest) {
    val plan = request.controllerState.toShowTopMovesApplicationPlan(
        isGameEnded = request.isGameEnded,
        isEngineReady = request.isEngineReady,
        isEngineBusy = request.isEngineBusy,
        shouldShowResumePrompt = request.shouldShowResumePrompt,
        playerSetup = request.playerSetup,
        everyMove = request.everyMove,
    )
    request.applyUpdate(plan.update)
    plan.analysisRequest?.let(request.requestAnalysis)
}

internal fun GameSessionControllerState.toHideTopMovesStateUpdate(): ShowTopMovesStateUpdate =
    ShowTopMovesStateUpdate(
        settingsState = settings.hideTopMoves(),
        analysisState = core.analysisState.clearTopMoveSpots(),
        engineMessage = "Top Moves hidden. Background move review keeps using fast best-1 analysis.",
    )

internal fun runHideTopMovesApplication(request: HideTopMovesRunRequest) {
    request.applyUpdate(request.controllerState.toHideTopMovesStateUpdate())
}

internal fun GameSessionAnalysisState.toSearchTimeTopMovesResetState(state: GameState): GameSessionAnalysisState =
    clearTopMoveSpots("Search time changed. Analysis cache will rebuild with the new time cap.")
        .clearReviewAnalysis(state)
        .copy(lastAnalysisKey = null)

fun runSearchTimeTopMovesResetApplication(request: SearchTimeTopMovesResetRunRequest) {
    request.applyAnalysisState(
        request.analysisState.toSearchTimeTopMovesResetState(request.state),
    )
}

private fun List<CandidateMove>.scoredCandidateCount(): Int =
    count { it.pointLoss != null }
