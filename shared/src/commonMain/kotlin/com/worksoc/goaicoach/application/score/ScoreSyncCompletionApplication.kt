package com.worksoc.goaicoach.application.score

import com.worksoc.goaicoach.application.contract.ScoreEstimateDisplayPlan
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.policy.EngineOperationApplyPlan
import com.worksoc.goaicoach.shared.policy.EngineOperationRequest
import com.worksoc.goaicoach.shared.policy.EngineOperationResultGuard
import com.worksoc.goaicoach.shared.policy.buildEngineOperationApplyPlan

sealed class ScoreSyncCompletionPlan {
    data class ApplySuccess(
        val display: ScoreEstimateDisplayPlan,
        val followUpAnalysisState: GameState,
    ) : ScoreSyncCompletionPlan()

    data class ApplyFailure(
        val engineMessage: String,
        val followUpAnalysisState: GameState,
    ) : ScoreSyncCompletionPlan()

    data class Discard(
        val discard: EngineOperationResultGuard.Discard,
    ) : ScoreSyncCompletionPlan()
}

sealed class ScoreSyncCompletionApplyPlan {
    data class ApplySuccess(
        val display: ScoreEstimateDisplayPlan,
        val followUpAnalysisState: GameState,
    ) : ScoreSyncCompletionApplyPlan()

    data class ApplyFailure(
        val engineMessage: String,
        val followUpAnalysisState: GameState,
    ) : ScoreSyncCompletionApplyPlan()

    data class Discard(
        val discard: EngineOperationResultGuard.Discard,
    ) : ScoreSyncCompletionApplyPlan()
}

data class ScoreSyncCompletionRequest(
    val operation: EngineOperationRequest,
    val currentState: GameState,
    val currentSessionGeneration: Long,
    val followUpAnalysisState: GameState,
)

fun ScoreSyncCompletionPlan.toApplyPlan(): ScoreSyncCompletionApplyPlan =
    when (this) {
        is ScoreSyncCompletionPlan.ApplySuccess ->
            ScoreSyncCompletionApplyPlan.ApplySuccess(
                display = display,
                followUpAnalysisState = followUpAnalysisState,
            )

        is ScoreSyncCompletionPlan.ApplyFailure ->
            ScoreSyncCompletionApplyPlan.ApplyFailure(
                engineMessage = engineMessage,
                followUpAnalysisState = followUpAnalysisState,
            )

        is ScoreSyncCompletionPlan.Discard ->
            ScoreSyncCompletionApplyPlan.Discard(discard)
    }

fun buildScoreSyncSuccessCompletionPlan(
    request: ScoreSyncCompletionRequest,
    display: ScoreEstimateDisplayPlan,
): ScoreSyncCompletionPlan =
    buildScoreSyncSuccessCompletionPlan(
        operation = request.operation,
        currentState = request.currentState,
        currentSessionGeneration = request.currentSessionGeneration,
        display = display,
        followUpAnalysisState = request.followUpAnalysisState,
    )

fun buildScoreSyncSuccessCompletionPlan(
    operation: EngineOperationRequest,
    currentState: GameState,
    currentSessionGeneration: Long,
    display: ScoreEstimateDisplayPlan,
    followUpAnalysisState: GameState,
): ScoreSyncCompletionPlan =
    when (
        val applyPlan = buildEngineOperationApplyPlan(
            request = operation,
            currentState = currentState,
            currentSessionGeneration = currentSessionGeneration,
        )
    ) {
        EngineOperationApplyPlan.Apply ->
            ScoreSyncCompletionPlan.ApplySuccess(
                display = display,
                followUpAnalysisState = followUpAnalysisState,
            )

        is EngineOperationApplyPlan.Discard ->
            ScoreSyncCompletionPlan.Discard(applyPlan.discard)
    }

fun buildScoreSyncFailureCompletionPlan(
    request: ScoreSyncCompletionRequest,
    error: Throwable,
    fallbackMessage: String,
): ScoreSyncCompletionPlan =
    buildScoreSyncFailureCompletionPlan(
        operation = request.operation,
        currentState = request.currentState,
        currentSessionGeneration = request.currentSessionGeneration,
        error = error,
        fallbackMessage = fallbackMessage,
        followUpAnalysisState = request.followUpAnalysisState,
    )

fun buildScoreSyncFailureCompletionPlan(
    operation: EngineOperationRequest,
    currentState: GameState,
    currentSessionGeneration: Long,
    error: Throwable,
    fallbackMessage: String,
    followUpAnalysisState: GameState,
): ScoreSyncCompletionPlan =
    when (
        val applyPlan = buildEngineOperationApplyPlan(
            request = operation,
            currentState = currentState,
            currentSessionGeneration = currentSessionGeneration,
        )
    ) {
        EngineOperationApplyPlan.Apply ->
            ScoreSyncCompletionPlan.ApplyFailure(
                engineMessage = error.message ?: fallbackMessage,
                followUpAnalysisState = followUpAnalysisState,
            )

        is EngineOperationApplyPlan.Discard ->
            ScoreSyncCompletionPlan.Discard(applyPlan.discard)
    }

/** 엔진이 돌려준 결과([display])를 판정한다. 현재 국면·세대는 엔진이 답한 **뒤에** 읽은 값이어야 낡은 결과를 버린다. */
fun buildScoreSyncCompletionPlan(
    operation: EngineOperationRequest,
    currentState: GameState,
    currentSessionGeneration: Long,
    display: Result<ScoreEstimateDisplayPlan>,
    fallbackMessage: String,
    followUpAnalysisState: GameState,
): ScoreSyncCompletionPlan =
    display.fold(
        onSuccess = { plan ->
            buildScoreSyncSuccessCompletionPlan(
                operation = operation,
                currentState = currentState,
                currentSessionGeneration = currentSessionGeneration,
                display = plan,
                followUpAnalysisState = followUpAnalysisState,
            )
        },
        onFailure = { error ->
            buildScoreSyncFailureCompletionPlan(
                operation = operation,
                currentState = currentState,
                currentSessionGeneration = currentSessionGeneration,
                error = error,
                fallbackMessage = fallbackMessage,
                followUpAnalysisState = followUpAnalysisState,
            )
        },
    )
