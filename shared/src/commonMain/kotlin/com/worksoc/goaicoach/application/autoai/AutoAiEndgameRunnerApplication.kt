package com.worksoc.goaicoach.application.autoai

import com.worksoc.goaicoach.application.contract.AutoAiTurnEndgamePlan
import com.worksoc.goaicoach.application.diagnostic.DiagnosticEventLogPort
import com.worksoc.goaicoach.application.engine.EngineGamePlayClient
import com.worksoc.goaicoach.application.engine.runEngineIo
import com.worksoc.goaicoach.application.runtime.RuntimeEventLogPort
import com.worksoc.goaicoach.application.runtime.RuntimeLogContext
import com.worksoc.goaicoach.application.score.EndgameFailureDisplayPlan
import com.worksoc.goaicoach.application.score.FinalScoreDisplayPlan
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.policy.EngineOperationResultGuard
import com.worksoc.goaicoach.shared.scoring.ScoreSnapshot

internal data class AutoAiEndgameRunRequest(
    val endgamePlan: AutoAiTurnEndgamePlan.Resolve,
    val engineClient: EngineGamePlayClient,
    val previousSnapshotsProvider: () -> List<ScoreSnapshot>,
    val currentStateProvider: () -> GameState,
    val currentSessionGenerationProvider: () -> Long,
    val runtimeContextProvider: () -> RuntimeLogContext,
    val runtimeEventLog: RuntimeEventLogPort,
    val diagnosticEventLog: DiagnosticEventLogPort,
    /** 계가에 실패한 판을 결과 없이 끝낸다 — 계가한 판은 [applyResolvedDisplay]가 결과와 함께 끝낸다. */
    val markGameEnded: () -> Unit,
    val applyResolvedDisplay: (FinalScoreDisplayPlan) -> Unit,
    val applyFailureDisplay: (EndgameFailureDisplayPlan) -> Unit,
    val appendEngineOperationDiscardLog: (EngineOperationResultGuard.Discard) -> Unit,
    val runEngineWork: suspend (suspend () -> AutoAiTurnEndgameDisplayPlan) -> AutoAiTurnEndgameDisplayPlan =
        { block -> runEngineIo { block() } },
)

/**
 * AI가 둔 수로 끝난 판(두 번 통과·꽉 찬 판)을 계가한다.
 *
 * ⚠️ **판은 결과가 난 뒤에 끝난다** — 사람이 두 번째로 통과한 판과 같다. 계가 전에 끝내면 「결과 없는 끝난 판」이 되어 저장된
 * 판이 비워지고, 그 사이 앱이 종료되면 대국이 기록 없이 사라진다.
 */
internal suspend fun runAutoAiEndgameApplication(
    request: AutoAiEndgameRunRequest,
) {
    val endgameOperationToken = autoAiEndgameOperationToken(
        request.endgamePlan,
        sessionGeneration = request.currentSessionGenerationProvider(),
    )
    request.runtimeEventLog.append(
        runtimeAiTurnEndgameDetectedLog(
            context = request.runtimeContextProvider(),
            state = request.endgamePlan.state,
        ),
    )
    val endgameDisplay = request.runEngineWork {
        request.engineClient.runAutoAiEndgameDisplayPlan(
            plan = request.endgamePlan,
            previousSnapshots = request.previousSnapshotsProvider(),
            operationRequest = endgameOperationToken.operation,
            diagnosticEventLog = request.diagnosticEventLog,
        )
    }
    when (
        val endgameCompletion = buildAutoAiEndgameCompletionPlan(
            token = endgameOperationToken,
            currentState = request.currentStateProvider(),
            currentSessionGeneration = request.currentSessionGenerationProvider(),
            display = endgameDisplay,
        )
    ) {
        is AutoAiEndgameCompletionPlan.ApplyResolved -> {
            request.runtimeEventLog.append(
                runtimeAiTurnEndgameSuccessLog(
                    context = request.runtimeContextProvider(),
                    state = request.endgamePlan.state,
                    endgame = endgameCompletion.display.resolution,
                ),
            )
            request.applyResolvedDisplay(endgameCompletion.display.display)
        }

        is AutoAiEndgameCompletionPlan.ApplyFailed -> {
            request.runtimeEventLog.append(
                runtimeAiTurnEndgameFailureLog(
                    context = request.runtimeContextProvider(),
                    state = request.endgamePlan.state,
                    error = endgameCompletion.display.error,
                ),
            )
            request.applyFailureDisplay(endgameCompletion.display.display)
            request.markGameEnded()
        }

        is AutoAiEndgameCompletionPlan.Discard ->
            request.appendEngineOperationDiscardLog(endgameCompletion.discard)
    }
}
