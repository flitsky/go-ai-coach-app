package com.worksoc.goaicoach.application.humanmove

import com.worksoc.goaicoach.application.contract.ScoreEstimateDisplayPlan
import com.worksoc.goaicoach.application.diagnostic.DiagnosticEventLogPort
import com.worksoc.goaicoach.application.engine.EngineGamePlayClient
import com.worksoc.goaicoach.application.runtime.RuntimeEventLogPort
import com.worksoc.goaicoach.application.runtime.RuntimeLogContext
import com.worksoc.goaicoach.application.score.FinalScoreDisplayPlan
import com.worksoc.goaicoach.application.score.buildLocalFinalScoreDisplayPlan
import com.worksoc.goaicoach.application.session.GameSessionAnalysisState
import com.worksoc.goaicoach.application.session.GameSessionMoveReviewState
import com.worksoc.goaicoach.application.session.GameSessionScoreState
import com.worksoc.goaicoach.application.session.HumanEngineSyncFailurePlan
import com.worksoc.goaicoach.application.session.HumanMoveLocalResult
import com.worksoc.goaicoach.application.session.TurnTimeMoveUpdate
import com.worksoc.goaicoach.application.time.currentEpochMillis
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.match.SeatController
import com.worksoc.goaicoach.match.resigningPlayer
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.domain.describe
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.policy.EngineOperationRequest
import com.worksoc.goaicoach.shared.policy.EngineOperationResultGuard
import com.worksoc.goaicoach.shared.policy.EngineTimeoutPolicy
import com.worksoc.goaicoach.shared.scoring.ScoreSnapshot
import com.worksoc.goaicoach.shared.scoring.ScoreTimeline

class HumanMoveController(
    private val engineClient: EngineGamePlayClient,
    private val diagnosticEventLog: DiagnosticEventLogPort,
    private val runtimeEventLog: RuntimeEventLogPort,
    private val currentGameState: () -> GameState,
    private val currentPlayerSetup: () -> PlayerSetup,
    private val currentAnalysisState: () -> GameSessionAnalysisState,
    private val currentMoveReviewState: () -> GameSessionMoveReviewState,
    private val currentScoreSnapshots: () -> List<ScoreSnapshot>,
    private val currentScoreState: () -> GameSessionScoreState,
    private val currentSessionGeneration: () -> Long,
    private val currentEngineProfile: () -> EngineProfile,
    private val currentRuntimeLogContext: () -> RuntimeLogContext,
    private val isEngineReady: () -> Boolean,
    private val isEngineBlockingBusy: () -> Boolean,
    private val cancelBackgroundOperations: () -> Unit,
    /** 도는 AI 차례를 취소한다 — 배선은 `EngineOperationLifecycleController::cancelInFlightAutoAiTurn`. AI가 생각하는 중의 기권이 부른다. */
    private val cancelInFlightAiTurn: () -> Unit,
    private val onEngineMessage: (String) -> Unit,
    private val onConsecutivePassesDetected: () -> Unit,
    private val clearUndoEngineInterventionQuietWindow: () -> Unit,
    private val recordTurnMove: (player: StoneColor, nowMillis: Long, nextPlayer: StoneColor) -> TurnTimeMoveUpdate,
    private val applyTurnTimeUpdate: (TurnTimeMoveUpdate) -> Unit,
    private val applyHumanMoveLocalResult: (HumanMoveLocalResult) -> Unit,
    private val replaceScoreState: (GameSessionScoreState) -> Unit,
    private val setAnalysisCandidateText: (String) -> Unit,
    private val applyFinalScoreDisplayPlan: (FinalScoreDisplayPlan) -> Unit,
    private val applyScoreEstimateDisplayPlan: (ScoreEstimateDisplayPlan) -> Unit,
    private val applyHumanEngineSyncFailurePlan: (HumanEngineSyncFailurePlan) -> Unit,
    private val appendEngineOperationDiscardLog: (EngineOperationResultGuard.Discard) -> Unit,
    private val timeoutPolicy: (EngineProfile) -> EngineTimeoutPolicy,
    private val launchEngineOperation: (EngineOperationRequest, suspend () -> Unit) -> Unit,
    private val requestFollowUpAnalysis: (GameState) -> Unit,
) {
    private fun applyHumanEngineSyncDisplayPlan(sync: HumanEngineSyncDisplayPlan): GameState? =
        when (sync) {
            is HumanEngineSyncDisplayPlan.FinalScore -> {
                applyFinalScoreDisplayPlan(sync.display)
                null
            }
            is HumanEngineSyncDisplayPlan.ScoreEstimate -> {
                applyScoreEstimateDisplayPlan(sync.display)
                setAnalysisCandidateText(sync.candidateText)
                sync.nextAnalysisState
            }
            HumanEngineSyncDisplayPlan.NoUpdate -> null
        }

    private fun appendHumanEngineSyncRuntimeLog(logPlan: HumanEngineSyncRuntimeLogPlan, elapsedMs: Long) {
        when (logPlan) {
            is HumanEngineSyncRuntimeLogPlan.Success ->
                runtimeEventLog.append(
                    runtimeHumanEngineSyncSuccessLog(
                        context = currentRuntimeLogContext(),
                        sync = logPlan.display,
                        elapsedMs = elapsedMs,
                    ),
                )
            is HumanEngineSyncRuntimeLogPlan.Failure ->
                runtimeEventLog.append(
                    runtimeHumanEngineSyncFailureLog(
                        context = currentRuntimeLogContext(),
                        failure = logPlan.failure,
                        elapsedMs = elapsedMs,
                    ),
                )
            HumanEngineSyncRuntimeLogPlan.None -> Unit
        }
    }

    fun applyCompletion(applyPlan: HumanEngineSyncCompletionApplyPlan, elapsedMs: Long): GameState? {
        appendHumanEngineSyncRuntimeLog(applyPlan.runtimeLogPlan, elapsedMs)
        return when (applyPlan) {
            is HumanEngineSyncCompletionApplyPlan.ApplySuccess ->
                applyHumanEngineSyncDisplayPlan(applyPlan.display)
            is HumanEngineSyncCompletionApplyPlan.ApplyFailure -> {
                applyHumanEngineSyncFailurePlan(applyPlan.failure)
                null
            }
            is HumanEngineSyncCompletionApplyPlan.Discard -> {
                appendEngineOperationDiscardLog(applyPlan.discard)
                null
            }
        }
    }

    /**
     * 사람이 기권한다 — **AI가 생각하는 중에도** 받는다(백로그 #319). 그때는 AI의 차례를 멈추고 던진다. 누가 던지는지는
     * [resigningPlayer]가 정한다.
     *
     * @return 받아들였는가. 기권할 사람이 없는 판(AI끼리)은 받지 않는다.
     */
    fun resign(): Boolean =
        currentPlayerSetup().resigningPlayer(currentGameState().nextPlayer)
            ?.let { player -> submitMove(Move.Resign(player)) }
            ?: false

    /**
     * 사람이 둔 수(착수 · 통과 · 기권)를 판에 놓는다. 착수와 통과는 **제 차례에만**, 기권은 차례와 무관하게 받는다.
     *
     * @return 받아들였는가. 거절된 수는 판을 바꾸지 않는다 — 기권은 이 답을 보고 판을 끝낸다.
     */
    fun submitMove(move: Move): Boolean {
        val playerSetup = currentPlayerSetup()
        val gameState = currentGameState()
        val isResignation = move is Move.Resign
        val mover = if (isResignation) move.player else gameState.nextPlayer
        if (playerSetup.sideFor(mover).controller != SeatController.Human) {
            onEngineMessage("It is not a human player's turn.")
            return false
        }
        if (move.player != mover) {
            onEngineMessage("Move player does not match the current turn.")
            return false
        }
        // 기권은 엔진에 보내지 않으므로 엔진이 바쁘다고 거절하지 않는다 — 거절하던 때는 「나가기 → 기권」이 판을 기록 없이 지웠다
        // (엔진이 켜지는 중 · 이어하기나 무르기의 동기화 중). 돌던 작업의 답은 국면이 바뀌어 버려진다.
        if (!isResignation && isEngineBlockingBusy()) {
            onEngineMessage("Engine is busy. Wait for the current action.")
            return false
        }

        val beforeMove = gameState
        val analysisState = currentAnalysisState()
        val previousReviewCandidates = analysisState.reviewCandidateMoves
        val localMove = applyHumanMoveLocally(
            beforeMove = beforeMove,
            move = move,
            reviewAnalysis = analysisState.reviewAnalysis,
            previousMoveReviews = currentMoveReviewState().moveReviews,
        )
            .onFailure { error ->
                onEngineMessage(error.message ?: "Illegal move.")
            }
            .getOrNull()
            ?: return false
        // 받은 수만 진행 중이던 분석을 물린다 — 둘 수 없는 자리를 누른 것만으로 취소하면 켜 둔 추천 수가 빈 채로 남고
        // 무르기 뒤 재동기화가 사라진다.
        cancelBackgroundOperations()
        // AI가 생각하는 중의 기권 — 그 차례를 멈춘다. 두면 버려질 수를 고르느라 기권 뒤의 동기화가 엔진을 기다린다.
        if (isResignation) cancelInFlightAiTurn()
        clearUndoEngineInterventionQuietWindow()

        val afterMove = localMove.afterMove
        if (afterMove.hasConsecutivePasses()) {
            onConsecutivePassesDetected()
        }
        // 흐른 시간은 **차례였던 쪽**의 것이다 — AI가 생각하는 중에 던진 기권에 AI의 시간을 얹지 않는다.
        val turnTimeUpdate = recordTurnMove(beforeMove.nextPlayer, currentEpochMillis(), afterMove.nextPlayer)

        runtimeEventLog.append(
            runtimeHumanMoveAcceptedLog(
                context = currentRuntimeLogContext(),
                beforeMove = beforeMove,
                localMove = localMove,
                turnTimeUpdate = turnTimeUpdate,
            ),
        )
        applyTurnTimeUpdate(turnTimeUpdate)
        applyHumanMoveLocalResult(localMove)

        if (!isEngineReady()) {
            val updatedSnapshots = ScoreTimeline.record(currentScoreSnapshots(), localMove.localScoreSnapshot)
            replaceScoreState(currentScoreState().replaceSnapshots(updatedSnapshots))
            val localFinalScore = localMove.localFinalScore
            if (localFinalScore != null) {
                applyFinalScoreDisplayPlan(
                    buildLocalFinalScoreDisplayPlan(
                        source = "local-human-consecutive-pass",
                        state = afterMove,
                        finalScore = localFinalScore,
                        previousSnapshots = updatedSnapshots,
                        detail = "triggerMove=${move.describe(beforeMove.boardSize)}",
                        engineMessage = "Local game ended after two passes. ${localFinalScore.status.message}",
                        candidateText = "Game ended after two passes.",
                    ),
                )
            } else {
                setAnalysisCandidateText(localMove.capturedText)
                onEngineMessage("Local move accepted without engine sync: ${move.describe(beforeMove.boardSize)}.")
            }
            return true
        }

        val profile = currentEngineProfile()
        runHumanEngineSyncApplication(
            HumanEngineSyncRunRequest(
                engineClient = engineClient,
                afterMove = afterMove,
                profile = profile,
                move = move,
                previousReviewCandidates = previousReviewCandidates,
                localMove = localMove,
                previousSnapshots = currentScoreSnapshots(),
                moveDescription = move.describe(beforeMove.boardSize),
                sessionGeneration = currentSessionGeneration(),
                timeoutPolicy = timeoutPolicy(profile),
                diagnosticEventLog = diagnosticEventLog,
                currentState = currentGameState,
                currentSessionGeneration = currentSessionGeneration,
                launchEngineOperation = launchEngineOperation,
                applyCompletion = ::applyCompletion,
                requestFollowUpAnalysis = requestFollowUpAnalysis,
            ),
        )
        return true
    }
}
