package com.worksoc.goaicoach.application.score

import com.worksoc.goaicoach.application.contract.ScoreEstimateDisplayPlan
import com.worksoc.goaicoach.application.diagnostic.DiagnosticEventLogPort
import com.worksoc.goaicoach.application.engine.EngineScoringClient
import com.worksoc.goaicoach.application.engine.runEngineIo
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.policy.EngineOperationKind
import com.worksoc.goaicoach.shared.policy.EngineOperationRequest
import com.worksoc.goaicoach.shared.policy.EngineTimeoutPolicy
import com.worksoc.goaicoach.shared.scoring.ScoreSnapshot

data class PostUndoScoreSyncRunRequest(
    val engineClient: EngineScoringClient,
    val state: GameState,
    val profile: EngineProfile,
    val previousSnapshots: List<ScoreSnapshot>,
    val sessionGeneration: Long,
    val timeoutPolicy: EngineTimeoutPolicy,
    val diagnosticEventLog: DiagnosticEventLogPort,
    val currentState: () -> GameState,
    val currentSessionGeneration: () -> Long,
    val runEngineOperation: suspend (EngineOperationRequest, suspend () -> Unit) -> Unit,
    val runEngineWork: suspend (suspend () -> Result<ScoreEstimateDisplayPlan>) -> Result<ScoreEstimateDisplayPlan> =
        { block -> runEngineIo { block() } },
    val applyCompletion: (ScoreSyncCompletionApplyPlan) -> GameState?,
    val requestFollowUpAnalysis: (GameState) -> Unit,
    val engineMessage: String = "Local undo settled; engine analysis synced.",
    val fallbackMessage: String = "Local undo engine sync failed.",
)

suspend fun runPostUndoScoreSyncApplication(request: PostUndoScoreSyncRunRequest) {
    ScoreSyncFlow(
        kind = EngineOperationKind.PostUndoSync,
        state = request.state,
        sessionGeneration = request.sessionGeneration,
        timeoutPolicy = request.timeoutPolicy,
        fallbackMessage = request.fallbackMessage,
        currentState = request.currentState,
        currentSessionGeneration = request.currentSessionGeneration,
        runEngineWork = request.runEngineWork,
        applyCompletion = request.applyCompletion,
        requestFollowUpAnalysis = request.requestFollowUpAnalysis,
    ) { operation ->
        request.engineClient.runScoringRuleSyncDisplayPlan(
            state = request.state,
            profile = request.profile,
            previousSnapshots = request.previousSnapshots,
            engineMessage = request.engineMessage,
            operationRequest = operation,
            diagnosticEventLog = request.diagnosticEventLog,
        )
    }.runFollowingUpAfter(request.runEngineOperation)
}
