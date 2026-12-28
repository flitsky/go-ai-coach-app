package com.worksoc.goaicoach.application.session

import com.worksoc.goaicoach.application.contract.AutoAiTurnDisplayPlan
import com.worksoc.goaicoach.application.contract.GameSessionRuntimeState
import com.worksoc.goaicoach.application.contract.ScoreEstimateDisplayPlan
import com.worksoc.goaicoach.application.engine.EngineBenchmarkDisplayPlan
import com.worksoc.goaicoach.application.engine.EngineStartupDisplayPlan
import com.worksoc.goaicoach.application.savedgame.SavedGameRestorePlan
import com.worksoc.goaicoach.application.score.EndgameFailureDisplayPlan
import com.worksoc.goaicoach.application.score.FinalScoreDisplayPlan
import com.worksoc.goaicoach.application.score.ScoreEstimateFailureDisplayPlan
import com.worksoc.goaicoach.application.score.ScoringRuleChangePlan
import com.worksoc.goaicoach.application.time.currentEpochMillis
import com.worksoc.goaicoach.application.undo.UndoLocalStatePlan
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameSetup
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.policy.MoveAnalysisSnapshot

data class GameSessionCoreState(
    val gameState: GameState,
    val isGameEnded: Boolean,
    val analysisState: GameSessionAnalysisState,
    val scoreState: GameSessionScoreState,
    val runtimeState: GameSessionRuntimeState,
    val moveReviewState: GameSessionMoveReviewState,
    val engineMessage: String,
    val turnTimeState: GameSessionTurnTimeState = GameSessionTurnTimeState.reset(gameState, 0L),
    /**
     * 다시보기에서 이어 둔 판이면 **사람이 두지 않은 앞부분** — 물려받은 수순과, 사람이 두기 전에 AI가 이은 수([applyAutoAiTurnDisplayPlan]).
     * 무르면 남은 데까지만 남는다([applyUndoLocalStatePlan]) — 그 뒤에 둔 수는 원 기록과 같은 자리여도 둔 것이다.
     * 이어 둔 판이 아니면 `null`. 판을 새로 열 때마다 갈린다.
     */
    val inheritedMoves: List<Move>? = null,
) {
    /**
     * **이어 두기만 하고 한 수도 두지 않은 판**인가(백로그 #320, 사용자 2026-12-28) — 그대로 끝내도 원 기록과 다를 것이 없어 대국 기록에 새로
     * 남기지 않는다. 기권은 둔 수가 아니고 통과는 둔 수다. ⚠️ 좌석을 보고 재지 않는다 — 좌석은 대국 중에도, 끝난 판에서도 바뀐다.
     */
    val isUntouchedContinuation: Boolean
        get() {
            val inherited = inheritedMoves ?: return false
            return gameState.moves.drop(inherited.size).all { move -> move is Move.Resign }
        }

    fun applyScoreEstimateDisplayPlan(score: ScoreEstimateDisplayPlan): GameSessionCoreState =
        copy(
            scoreState = scoreState.applyScoreEstimateDisplayPlan(score),
            engineMessage = score.engineMessage,
        )

    fun applyScoreEstimateFailureDisplayPlan(
        failure: ScoreEstimateFailureDisplayPlan,
    ): GameSessionCoreState =
        copy(
            scoreState = scoreState.applyScoreEstimateFailureDisplayPlan(failure),
            engineMessage = failure.engineMessage,
        )

    fun applyTopMoveAnalysisFailureDisplayPlan(
        failure: TopMoveAnalysisFailureDisplayPlan,
    ): GameSessionCoreState =
        copy(
            analysisState = analysisState.applyTopMoveAnalysisFailureDisplayPlan(failure),
            engineMessage = failure.engineMessage,
        )

    fun applyEngineStartupDisplayPlan(startup: EngineStartupDisplayPlan): GameSessionCoreState =
        copy(
            scoreState = if (startup.scoreSnapshots.isNotEmpty()) {
                scoreState.replaceSnapshots(startup.scoreSnapshots)
            } else {
                scoreState
            },
            analysisState = startup.candidateText?.let { text ->
                analysisState.copy(candidateText = text)
            } ?: analysisState,
            engineMessage = startup.engineMessage,
        )

    fun applyEngineBenchmarkDisplayPlan(benchmark: EngineBenchmarkDisplayPlan): GameSessionCoreState =
        copy(
            analysisState = analysisState.copy(candidateText = benchmark.candidateText),
            engineMessage = benchmark.engineMessage,
        )

    fun applyFinalScoreDisplayPlan(final: FinalScoreDisplayPlan): GameSessionCoreState =
        copy(
            gameState = final.gameState,
            isGameEnded = true,
            scoreState = scoreState.applyFinalScoreDisplayPlan(final),
            analysisState = analysisState.copy(candidateText = final.candidateText),
            engineMessage = final.engineMessage,
        )

    fun applyEndgameFailureDisplayPlan(failure: EndgameFailureDisplayPlan): GameSessionCoreState =
        copy(
            scoreState = scoreState.applyEndgameFailureDisplayPlan(failure),
            analysisState = analysisState.copy(candidateText = failure.candidateText),
            engineMessage = failure.engineMessage,
        )

    /**
     * [advanceMatchGeneration]는 기본 true(실제로 새 대국이 시작되는 경우, 예:
     * [GameUiEvent.StartConfiguredGame])다. [applyGameSetupPreview]처럼 아직 대국을 시작한
     * 것이 아니라 홈 화면으로 돌아가며 다음 대국 미리보기 보드만 새로 그리는 경우에는
     * false로 호출해야 한다 — 그렇지 않으면 매치 제너레이션이 실제 대국 시작 없이도
     * 계속 올라가, 그 번호에 묶인 프리미엄 광고 시청 활성화(1판 한정)가 시간이 한참
     * 남았는데도 아무 대국도 시작하지 않은 채로 무효 판정되는 문제가 생긴다.
     */
    fun applyGameSessionResetPlan(
        reset: GameSessionResetPlan,
        advanceMatchGeneration: Boolean = true,
    ): GameSessionCoreState =
        copy(
            gameState = reset.gameState,
            isGameEnded = false,
            runtimeState = runtimeState.nextSessionGeneration().let { next ->
                if (advanceMatchGeneration) next.nextMatchGeneration() else next
            },
            analysisState = GameSessionAnalysisState.reset(
                candidateText = reset.candidateText,
                reviewAnalysis = reset.reviewAnalysis,
            ),
            scoreState = GameSessionScoreState.reset(
                scoreText = reset.scoreText,
                scoreSnapshots = reset.scoreSnapshots,
                endgameLog = reset.endgameLog,
            ),
            moveReviewState = GameSessionMoveReviewState.reset(
                moveReviewText = reset.moveReviewText,
                lastMoveText = reset.lastMoveText,
            ),
            engineMessage = reset.engineMessage,
            turnTimeState = GameSessionTurnTimeState.reset(
                state = reset.gameState,
                nowMillis = currentEpochMillis(),
            ),
            inheritedMoves = null,
        )

    /**
     * Previews the configured opening while keeping the session outside an active game.
     * `advanceMatchGeneration = false` — 아직 실제로 대국을 시작한 것이 아니므로 매치
     * 제너레이션은 그대로 둔다(위 [applyGameSessionResetPlan] 문서 참고).
     */
    fun applyGameSetupPreview(setup: GameSetup): GameSessionCoreState =
        applyGameSetupPreview(
            ruleset = setup.ruleset,
            boardSize = setup.boardSize,
            handicapCount = setup.handicapCount,
            komi = setup.komi,
        )

    /** 위 [applyGameSetupPreview]를 네 값으로 풀어 받는 형태 — 뜻은 같다. */
    fun applyGameSetupPreview(
        ruleset: Ruleset,
        boardSize: BoardSize,
        handicapCount: Int,
        komi: Double = com.worksoc.goaicoach.shared.domain.DefaultKomi,
    ): GameSessionCoreState =
        applyGameSessionResetPlan(
            buildNewLocalGameSessionPlan(
                message = "Ready to start a new game.",
                ruleset = ruleset,
                boardSize = boardSize,
                handicapCount = handicapCount,
                komi = komi,
            ),
            advanceMatchGeneration = false,
        ).copy(isGameEnded = true)

    fun applySavedGameRestorePlan(restore: SavedGameRestorePlan): GameSessionCoreState =
        copy(
            gameState = restore.gameState,
            isGameEnded = false,
            analysisState = GameSessionAnalysisState.reset(
                candidateText = restore.candidateText,
                reviewAnalysis = restore.reviewAnalysis,
            ),
            scoreState = GameSessionScoreState.reset(
                scoreText = restore.scoreText,
                scoreSnapshots = restore.scoreSnapshots,
                endgameLog = restore.endgameLog,
            ),
            runtimeState = runtimeState.applySelection(restore.runtime).nextSessionGeneration().nextMatchGeneration(),
            moveReviewState = GameSessionMoveReviewState.reset(
                moveReviewText = restore.moveReviewText,
                lastMoveText = restore.lastMoveText,
            ),
            engineMessage = restore.engineMessage,
            turnTimeState = GameSessionTurnTimeState.reset(
                state = restore.gameState,
                nowMillis = currentEpochMillis(),
            ),
            inheritedMoves = restore.inheritedMoves,
        )

    fun applyUndoLocalStatePlan(undo: UndoLocalStatePlan): GameSessionCoreState =
        copy(
            gameState = undo.gameState,
            inheritedMoves = inheritedMoves?.take(undo.gameState.moves.size),
            isGameEnded = false,
            runtimeState = runtimeState.nextSessionGeneration(),
            analysisState = GameSessionAnalysisState.reset(
                candidateText = undo.candidateText,
                reviewAnalysis = undo.reviewAnalysis,
            ),
            scoreState = GameSessionScoreState.reset(
                scoreText = undo.scoreText,
                scoreSnapshots = undo.scoreSnapshots,
                endgameLog = undo.endgameLog,
            ),
            moveReviewState = moveReviewState.applyUndoLocalStatePlan(undo),
            turnTimeState = turnTimeState.restartCurrentTurn(
                state = undo.gameState,
                nowMillis = currentEpochMillis(),
            ),
        )

    fun applyScoringRuleChangePlan(ruleChange: ScoringRuleChangePlan): GameSessionCoreState =
        copy(
            gameState = ruleChange.gameState,
            analysisState = GameSessionAnalysisState.reset(
                candidateText = ruleChange.candidateText,
                reviewAnalysis = ruleChange.reviewAnalysis,
            ),
            scoreState = GameSessionScoreState.reset(
                scoreText = ruleChange.scoreText,
                scoreSnapshots = ruleChange.scoreSnapshots,
                endgameLog = ruleChange.endgameLog,
            ),
            engineMessage = ruleChange.engineMessage ?: engineMessage,
        )

    fun applyPlayerSetupChangePlan(change: PlayerSetupChangePlan.Apply): GameSessionCoreState =
        copy(
            runtimeState = runtimeState.applySelection(change.runtime),
            analysisState = GameSessionAnalysisState.reset(
                candidateText = change.topMoveClearMessage,
                reviewAnalysis = change.reviewAnalysis,
            ),
        )

    fun applyHumanEngineSyncFailurePlan(failure: HumanEngineSyncFailurePlan): GameSessionCoreState =
        copy(
            scoreState = scoreState.replaceSnapshots(failure.scoreSnapshots),
            analysisState = analysisState.copy(candidateText = failure.candidateText),
            engineMessage = failure.engineMessage,
        )

    /** @param hasHumanSeat 사람이 앉은 판인가 — AI끼리 두는 판에서는 AI의 수가 곧 둔 수다([isUntouchedContinuation]). */
    fun applyAutoAiTurnDisplayPlan(display: AutoAiTurnDisplayPlan, hasHumanSeat: Boolean): GameSessionCoreState =
        copy(
            gameState = display.gameState,
            inheritedMoves = if (hasHumanSeat && isUntouchedContinuation) display.gameState.moves else inheritedMoves,
            runtimeState = runtimeState.applyAutoAiTurnDisplayPlan(display),
            analysisState = analysisState
                .copy(
                    candidateMoves = emptyList(),
                    candidateText = display.candidateText,
                    reviewAnalysis = MoveAnalysisSnapshot.empty(display.gameState),
                    reviewCandidateMoves = emptyList(),
                    lastAnalysisKey = null,
                )
                .let { next ->
                    display.gameState.moves.lastOrNull()?.let { move ->
                        next.recordSideAnalysisText(
                            player = move.player,
                            text = display.candidateText,
                        )
                    } ?: next
                },
            scoreState = scoreState.applyScoreEstimateDisplayPlan(display.scoreDisplay),
            moveReviewState = moveReviewState.applyAutoAiTurnDisplayPlan(display),
            engineMessage = display.scoreDisplay.engineMessage,
        )

    fun applyAutoAiTurnFailureDisplayPlan(failure: AutoAiTurnFailureDisplayPlan): GameSessionCoreState =
        copy(
            analysisState = analysisState.copy(candidateText = failure.candidateText),
            engineMessage = failure.engineMessage,
        )

    fun applyHumanMoveLocalResult(result: HumanMoveLocalResult): GameSessionCoreState =
        copy(
            gameState = result.afterMove,
            analysisState = analysisState
                .clearTopMoveSpots()
                .clearReviewAnalysis(result.afterMove)
                .copy(lastAnalysisKey = null),
            scoreState = scoreState.copy(
                scoreText = "Score estimate not current.",
                scoreEstimate = null,
            ),
            moveReviewState = moveReviewState.applyHumanMoveLocalResult(result),
        )
}
