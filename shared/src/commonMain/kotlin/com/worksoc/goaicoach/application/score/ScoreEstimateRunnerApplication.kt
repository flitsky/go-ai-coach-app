package com.worksoc.goaicoach.application.score

import com.worksoc.goaicoach.application.contract.GameSessionEffect
import com.worksoc.goaicoach.application.contract.ScoreEstimateDisplayPlan
import com.worksoc.goaicoach.application.contract.ScoreEstimateRequestPlan
import com.worksoc.goaicoach.application.diagnostic.DiagnosticEventLogPort
import com.worksoc.goaicoach.application.diagnostic.NoopDiagnosticEventLog
import com.worksoc.goaicoach.application.diagnostic.runObservedEngineOperation
import com.worksoc.goaicoach.application.engine.EngineOperationBusy
import com.worksoc.goaicoach.application.engine.EngineScoringClient
import com.worksoc.goaicoach.application.engine.runEngineIo
import com.worksoc.goaicoach.match.MatchMode
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.policy.EngineOperationRequest
import com.worksoc.goaicoach.shared.scoring.ScoreSnapshot

internal data class ScoreEstimateRunRequest(
    val engineClient: EngineScoringClient,
    val state: GameState,
    val previousSnapshots: List<ScoreSnapshot>,
    val isEngineReady: Boolean,
    val isEngineBusy: Boolean,
    val matchMode: MatchMode,
    val engineProfile: EngineProfile,
    val sessionGeneration: Long,
    val diagnosticEventLog: DiagnosticEventLogPort,
    val currentState: () -> GameState,
    val currentSessionGeneration: () -> Long,
    val launchEngineOperation: (EngineOperationRequest, suspend () -> Unit) -> Unit,
    val runEngineWork: suspend (suspend () -> ScoreEstimateWorkflowResult) -> ScoreEstimateWorkflowResult =
        { block -> runEngineIo { block() } },
    val applyLaunchUpdate: (ScoreEstimateLaunchStateUpdate) -> Unit,
    val applyCompletion: (ScoreEstimateCompletionApplyPlan) -> Unit,
)

suspend fun EngineScoringClient.runScoreEstimateDisplayPlan(
    request: ScoreEstimateRequestPlan.RequestEngineEstimate,
    previousSnapshots: List<ScoreSnapshot>,
    operationRequest: EngineOperationRequest? = null,
    diagnosticEventLog: DiagnosticEventLogPort = NoopDiagnosticEventLog,
): ScoreEstimateDisplayPlan {
    val estimate = runObservedEngineOperation(
        request = operationRequest ?: scoreEstimateOperationToken(request).operation,
        diagnosticEventLog = diagnosticEventLog,
    ) {
        estimateScoreForState(
            state = request.state,
            profile = request.profile,
        )
    }
    return buildEngineEstimateDisplayPlan(
        state = request.state,
        estimate = estimate,
        previousSnapshots = previousSnapshots,
    )
}

internal suspend fun EngineScoringClient.runScoreEstimateEffect(
    effect: GameSessionEffect.RunScoreEstimate,
    previousSnapshots: List<ScoreSnapshot>,
    operationRequest: EngineOperationRequest? = null,
    diagnosticEventLog: DiagnosticEventLogPort = NoopDiagnosticEventLog,
): ScoreEstimateDisplayPlan =
    runScoreEstimateDisplayPlan(
        request = effect.request,
        previousSnapshots = previousSnapshots,
        operationRequest = operationRequest,
        diagnosticEventLog = diagnosticEventLog,
    )

internal suspend fun EngineScoringClient.runScoreEstimateWorkflowResult(
    effect: GameSessionEffect.RunScoreEstimate,
    previousSnapshots: List<ScoreSnapshot>,
    operationRequest: EngineOperationRequest? = null,
    diagnosticEventLog: DiagnosticEventLogPort = NoopDiagnosticEventLog,
): ScoreEstimateWorkflowResult =
    runCatching {
        runScoreEstimateEffect(
            effect = effect,
            previousSnapshots = previousSnapshots,
            operationRequest = operationRequest,
            diagnosticEventLog = diagnosticEventLog,
        )
    }.fold(
        onSuccess = { display -> ScoreEstimateWorkflowResult.Success(display) },
        onFailure = { error ->
            // 엔진이 다른 오퍼레이션을 하고 있어 포기한 것은 실패가 아니다 — 바쁘다고만 알린다(refactor backlog #15).
            if (error is EngineOperationBusy) ScoreEstimateWorkflowResult.Busy(error) else ScoreEstimateWorkflowResult.Failure(error)
        },
    )

internal fun runScoreEstimateApplication(request: ScoreEstimateRunRequest) {
    val requestPlan = buildScoreEstimateRequestPlan(
        state = request.state,
        previousSnapshots = request.previousSnapshots,
        isEngineReady = request.isEngineReady,
        isEngineBusy = request.isEngineBusy,
        matchMode = request.matchMode,
        engineProfile = request.engineProfile,
    )
    val launchUpdate = requestPlan.toScoreEstimateLaunchStateUpdate()
    request.applyLaunchUpdate(launchUpdate)
    val effect = launchUpdate.effect ?: return
    val token = scoreEstimateOperationToken(
        effect.request,
        sessionGeneration = request.sessionGeneration,
    )
    request.launchEngineOperation(token.operation) {
        val result = request.runEngineWork {
            request.engineClient.runScoreEstimateWorkflowResult(
                effect = effect,
                previousSnapshots = request.previousSnapshots,
                operationRequest = token.operation,
                diagnosticEventLog = request.diagnosticEventLog,
            )
        }
        // 엔진이 답한 **뒤에** 읽는다 — 먼저 읽어 두면 그사이 바뀐 국면·세대를 못 보고 낡은 형세를 띄운다.
        request.applyCompletion(
            buildScoreEstimateCompletionPlan(
                result = result,
                token = token,
                currentState = request.currentState(),
                currentSessionGeneration = request.currentSessionGeneration(),
            ).toApplyPlan(),
        )
    }
}
