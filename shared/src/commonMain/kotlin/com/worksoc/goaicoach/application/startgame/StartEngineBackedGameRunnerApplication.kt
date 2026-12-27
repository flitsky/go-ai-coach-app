package com.worksoc.goaicoach.application.startgame

import com.worksoc.goaicoach.application.contract.GameSessionEffect
import com.worksoc.goaicoach.application.contract.RuntimePlayLevelSelection
import com.worksoc.goaicoach.application.diagnostic.DiagnosticEventLogPort
import com.worksoc.goaicoach.application.engine.EngineLifecycleClient
import com.worksoc.goaicoach.application.engine.EngineStartupWorkflowResult
import com.worksoc.goaicoach.application.engine.operation.recordEngineOperationDiscardLog
import com.worksoc.goaicoach.application.engine.runEngineBackedNewGameWorkflowResult
import com.worksoc.goaicoach.application.engine.runEngineIo
import com.worksoc.goaicoach.application.runtime.RuntimeEventLogPort
import com.worksoc.goaicoach.application.runtime.RuntimeLogContext
import com.worksoc.goaicoach.application.runtime.runtimeEngineGameStartFailureLog
import com.worksoc.goaicoach.application.runtime.runtimeEngineGameStartSuccessLog
import com.worksoc.goaicoach.application.session.GameSessionScoreState
import com.worksoc.goaicoach.application.time.currentEpochMillis
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.policy.EngineFallbackPolicy
import com.worksoc.goaicoach.shared.policy.EngineOperationKind
import com.worksoc.goaicoach.shared.policy.EngineOperationRequest
import com.worksoc.goaicoach.shared.policy.EngineOperationResultGuard
import com.worksoc.goaicoach.shared.policy.EngineTimeoutPolicy
import com.worksoc.goaicoach.shared.policy.engineOperationRequest
import com.worksoc.goaicoach.shared.policy.evaluateEngineOperationResultGuard

internal data class StartEngineBackedGameRunRequest(
    val plan: StartConfiguredGamePlan.StartEngineGame,
    val engineClient: EngineLifecycleClient,
    val currentState: GameState,
    val sessionGeneration: Long,
    /** 엔진이 답한 **뒤에** 묻는 지금 세대 — [sessionGeneration]과 다르면 그 사이 판을 떠난 것이다. */
    val currentSessionGeneration: () -> Long,
    val runtimeContextProvider: () -> RuntimeLogContext,
    val runtimeEventLog: RuntimeEventLogPort,
    val diagnosticEventLog: DiagnosticEventLogPort,
    val applyRuntime: (RuntimePlayLevelSelection) -> Unit,
    val launchEngineOperation: (EngineOperationRequest, suspend () -> Unit) -> Unit,
    val resetLocalGame: (message: String, ruleset: Ruleset, boardSize: BoardSize) -> Unit,
    val currentScoreStateProvider: () -> GameSessionScoreState,
    val replaceScoreState: (GameSessionScoreState) -> Unit,
    val currentStateProvider: () -> GameState,
    val requestFollowUpAnalysis: (GameState) -> Unit,
    val nowMillis: () -> Long = { currentEpochMillis() },
)

internal fun runStartEngineBackedGameApplication(
    request: StartEngineBackedGameRunRequest,
) {
    val targetRuleset = request.plan.ruleset
    val runtime = request.plan.runtime
    request.applyRuntime(runtime)
    request.runtimeEventLog.append(
        runtimeEngineGameStartRequestLog(
            context = request.runtimeContextProvider(),
            ruleset = targetRuleset,
            runtime = runtime,
        ),
    )
    val operation = engineOperationRequest(
        kind = EngineOperationKind.EngineNewGame,
        state = request.currentState,
        sessionGeneration = request.sessionGeneration,
        timeoutPolicy = EngineTimeoutPolicy(label = "engine-new-game"),
        fallbackPolicy = EngineFallbackPolicy.LocalEngine,
    )
    request.launchEngineOperation(operation) {
        val startMillis = request.nowMillis()
        val result =
            runEngineIo {
                request.engineClient.runEngineBackedNewGameWorkflowResult(
                    effect = GameSessionEffect.StartEngineBackedGame(
                        currentState = request.currentStateProvider(),
                        profile = runtime.engineProfile,
                        boardSize = request.plan.boardSize,
                        ruleset = targetRuleset,
                    ),
                    operationRequest = operation,
                    diagnosticEventLog = request.diagnosticEventLog,
                )
            }
        // 「준비 중」에 나갔거나 다른 판을 열었으면 답을 버린다 — 적용하면 홈에서 대국이 저 혼자 시작되고, 방금 이어한 판이 빈 판이 된다.
        // 세대만 견준다: 새 판은 이 답이 와야 깔리므로 국면은 요청한 것 그대로 넘긴다.
        val guard = evaluateEngineOperationResultGuard(
            request = operation,
            currentState = request.currentState,
            currentSessionGeneration = request.currentSessionGeneration(),
        )
        if (guard is EngineOperationResultGuard.Discard) {
            val context = request.runtimeContextProvider()
            recordEngineOperationDiscardLog(
                context = context,
                discard = guard,
                currentState = context.gameState,
                runtimeEventLog = request.runtimeEventLog,
                diagnosticEventLog = request.diagnosticEventLog,
            )
            return@launchEngineOperation
        }
        val nextAnalysisState = when (result) {
            is EngineStartupWorkflowResult.Success -> {
                request.runtimeEventLog.append(
                    runtimeEngineGameStartSuccessLog(
                        context = request.runtimeContextProvider(),
                        elapsedMs = request.nowMillis() - startMillis,
                        message = result.result.message,
                    ),
                )
                request.resetLocalGame(result.result.message, targetRuleset, request.plan.boardSize)
                val resetState = request.currentStateProvider()
                // No moves have been played on resetState yet (handicap stones only, if any), so
                // there is no engine estimate to show for it. Only replace the snapshots when the
                // engine actually returned one - falling back to a local flood-fill territory
                // estimate here would misreport the whole empty board as one side's territory
                // (see the B+157.5 misdisplay).
                result.result.scoreSnapshot?.let { snapshot ->
                    request.replaceScoreState(
                        request.currentScoreStateProvider().replaceSnapshots(listOf(snapshot)),
                    )
                }
                resetState
            }

            is EngineStartupWorkflowResult.Failure -> {
                request.runtimeEventLog.append(
                    runtimeEngineGameStartFailureLog(
                        context = request.runtimeContextProvider(),
                        elapsedMs = request.nowMillis() - startMillis,
                        error = result.error,
                    ),
                )
                request.resetLocalGame(result.error.message ?: "New AI game failed.", targetRuleset, request.plan.boardSize)
                request.currentStateProvider()
            }
        }
        request.requestFollowUpAnalysis(nextAnalysisState)
    }
}
