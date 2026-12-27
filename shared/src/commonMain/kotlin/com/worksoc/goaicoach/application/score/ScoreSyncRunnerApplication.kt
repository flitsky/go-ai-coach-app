package com.worksoc.goaicoach.application.score

import com.worksoc.goaicoach.application.contract.ScoreEstimateDisplayPlan
import com.worksoc.goaicoach.application.diagnostic.DiagnosticEventLogPort
import com.worksoc.goaicoach.application.diagnostic.NoopDiagnosticEventLog
import com.worksoc.goaicoach.application.diagnostic.runObservedEngineOperation
import com.worksoc.goaicoach.application.engine.EngineScoringClient
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.policy.EngineFallbackPolicy
import com.worksoc.goaicoach.shared.policy.EngineOperationKind
import com.worksoc.goaicoach.shared.policy.EngineOperationRequest
import com.worksoc.goaicoach.shared.policy.EngineTimeoutPolicy
import com.worksoc.goaicoach.shared.policy.engineOperationRequest
import com.worksoc.goaicoach.shared.scoring.ScoreSnapshot

suspend fun EngineScoringClient.runScoringRuleSyncDisplayPlan(
    state: GameState,
    profile: EngineProfile,
    previousSnapshots: List<ScoreSnapshot>,
    engineMessage: String,
    operationRequest: EngineOperationRequest,
    diagnosticEventLog: DiagnosticEventLogPort = NoopDiagnosticEventLog,
): ScoreEstimateDisplayPlan {
    val estimate = runObservedEngineOperation(
        request = operationRequest,
        diagnosticEventLog = diagnosticEventLog,
    ) {
        syncAndEstimateGraphScore(state, profile)
    }
    return buildEngineEstimateDisplayPlan(
        state = state,
        estimate = estimate,
        previousSnapshots = previousSnapshots,
        engineMessage = engineMessage,
        trimAfterMove = true,
    )
}

/**
 * 세 score sync 러너(계가 규칙·무르기 후·복원 대국)의 흐름 한 벌(refactor backlog #39). 러너는 작업 종류·
 * [runDisplay]·후속 분석 시점만 정하고, 작업 요청(폴백은 늘 로컬 규칙), [runEngineWork] 안의 엔진 호출,
 * [applyCompletion]은 여기 한 곳이다. 현재 국면·세대는 엔진이 답한 **뒤에** 읽는다 — 먼저 읽어 두면 그사이 둔 수나
 * 새 대국을 못 보고 옛 국면의 집 차이를 띄운다.
 */
internal class ScoreSyncFlow(
    kind: EngineOperationKind,
    private val state: GameState,
    sessionGeneration: Long,
    timeoutPolicy: EngineTimeoutPolicy,
    private val fallbackMessage: String,
    private val currentState: () -> GameState,
    private val currentSessionGeneration: () -> Long,
    private val runEngineWork: suspend (suspend () -> Result<ScoreEstimateDisplayPlan>) -> Result<ScoreEstimateDisplayPlan>,
    private val applyCompletion: (ScoreSyncCompletionApplyPlan) -> GameState?,
    private val requestFollowUpAnalysis: (GameState) -> Unit,
    private val runDisplay: suspend (EngineOperationRequest) -> ScoreEstimateDisplayPlan,
) {
    private val operation = engineOperationRequest(
        kind = kind,
        state = state,
        sessionGeneration = sessionGeneration,
        timeoutPolicy = timeoutPolicy,
        fallbackPolicy = EngineFallbackPolicy.LocalRules,
    )

    /** 후속 분석을 요청할 국면 — 결과를 버렸으면 `null`. */
    private suspend fun runInOperation(): GameState? {
        val display = runEngineWork { runCatching { runDisplay(operation) } }
        return applyCompletion(
            buildScoreSyncCompletionPlan(operation, currentState(), currentSessionGeneration(), display, fallbackMessage, state).toApplyPlan(),
        )
    }

    /** 띄우고 바로 돌아오는 작업(`launchTracked`) — 후속 분석을 작업이 아직 추적 중일 때, 블록 **안에서** 요청한다. */
    fun launchFollowingUpInside(runEngineOperation: (EngineOperationRequest, suspend () -> Unit) -> Unit) {
        runEngineOperation(operation) { runInOperation()?.let(requestFollowUpAnalysis) }
    }

    /** 블록을 기다리는 작업(`runTracked`) — 후속 분석을 `runEngineOperation`이 돌아온 **뒤에** 요청한다. */
    suspend fun runFollowingUpAfter(runEngineOperation: suspend (EngineOperationRequest, suspend () -> Unit) -> Unit) {
        var followUpAnalysisState: GameState? = null
        runEngineOperation(operation) { followUpAnalysisState = runInOperation() }
        followUpAnalysisState?.let(requestFollowUpAnalysis)
    }
}
