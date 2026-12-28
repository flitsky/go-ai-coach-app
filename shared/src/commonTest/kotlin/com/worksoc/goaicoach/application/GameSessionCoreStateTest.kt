package com.worksoc.goaicoach.application

import com.worksoc.goaicoach.application.analysis.*
import com.worksoc.goaicoach.application.autoai.*
import com.worksoc.goaicoach.application.contract.*
import com.worksoc.goaicoach.application.engine.localScoreSnapshot
import com.worksoc.goaicoach.application.humanmove.*
import com.worksoc.goaicoach.application.movereview.*
import com.worksoc.goaicoach.application.savedgame.SavedGameRestorePlan
import com.worksoc.goaicoach.application.score.*
import com.worksoc.goaicoach.application.session.*
import com.worksoc.goaicoach.application.startgame.*
import com.worksoc.goaicoach.application.topmoves.*
import com.worksoc.goaicoach.application.undo.*
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.enginecontract.AnalysisPreset
import com.worksoc.goaicoach.shared.enginecontract.CandidateMove
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.enginecontract.EngineStatus
import com.worksoc.goaicoach.shared.enginecontract.ScoreEstimate
import com.worksoc.goaicoach.shared.policy.MoveAnalysisSnapshot
import com.worksoc.goaicoach.shared.policy.PlayLevelGroup
import com.worksoc.goaicoach.shared.policy.PlayLevelSetting
import com.worksoc.goaicoach.shared.policy.SearchTimeSettings
import com.worksoc.goaicoach.shared.scoring.ScoreSnapshot
import com.worksoc.goaicoach.shared.scoring.ScoreSnapshotSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GameSessionCoreStateTest {
    @Test
    fun applyGameSetupPreviewShowsConfiguredHandicapWithoutStartingTheGame() {
        val next = baseCoreState(isGameEnded = false).applyGameSetupPreview(
            ruleset = Ruleset.Japanese,
            boardSize = BoardSize.Nine,
            handicapCount = 5,
        )

        assertTrue(next.isGameEnded)
        assertEquals(5, next.gameState.handicapCount)
        assertEquals(5, next.gameState.stones.size)
        assertEquals("Ready to start a new game.", next.engineMessage)
    }

    @Test
    fun applyGameSetupPreviewDoesNotAdvanceMatchGeneration() {
        // 회귀 방지: 홈 화면으로 돌아가거나(exitToHome) 대국 종료 후 설정을 바꾸는 것은
        // 실제로 새 대국을 시작하는 것이 아니므로, 프리미엄 매치 바인딩용 matchGeneration을
        // 건드리면 안 된다 — 그렇지 않으면 광고 시청으로 받은 프리미엄(1시간 한도)이 대국을
        // 새로 시작하지도 않았는데 시간이 한참 남은 채로 무효 판정되는 문제가 생긴다.
        val runtimeState = GameSessionRuntimeState(
            playLevel = PlayLevelSetting(),
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            matchGeneration = 3L,
        )
        val next = baseCoreState(isGameEnded = true, runtimeState = runtimeState).applyGameSetupPreview(
            ruleset = Ruleset.Japanese,
            boardSize = BoardSize.Nine,
            handicapCount = 0,
        )

        assertEquals(3L, next.runtimeState.matchGeneration)
    }

    @Test
    fun applyGameSessionResetPlanRebuildsCoreDisplayState() {
        val reset = GameSessionResetPlan(
            gameState = GameState.empty(),
            candidateText = "Captured: Black 0 / White 0",
            reviewAnalysis = MoveAnalysisSnapshot.empty(GameState.empty()),
            scoreText = "No score estimate yet.",
            scoreSnapshots = listOf(localScoreSnapshot(GameState.empty())),
            moveReviewText = "No move review yet.",
            lastMoveText = "None",
            endgameLog = "No endgame result recorded.",
            engineMessage = "New game started.",
        )

        val next = baseCoreState(isGameEnded = true)
            .copy(inheritedMoves = listOf(Move.Pass(StoneColor.Black)))
            .applyGameSessionResetPlan(reset)

        assertEquals(reset.gameState, next.gameState)
        assertFalse(next.isGameEnded)
        assertEquals("Captured: Black 0 / White 0", next.analysisState.candidateText)
        assertEquals("No score estimate yet.", next.scoreState.scoreText)
        assertNull(next.scoreState.scoreEstimate)
        assertEquals("No move review yet.", next.moveReviewState.moveReviewText)
        assertEquals("None", next.moveReviewState.lastMoveText)
        assertEquals(emptyList<MoveReviewMarker>(), next.moveReviewState.moveReviews)
        assertEquals(1L, next.runtimeState.sessionGeneration)
        // 새 대국 시작은 프리미엄 매치 바인딩용 matchGeneration도 함께 증가시켜야 한다.
        assertEquals(1L, next.runtimeState.matchGeneration)
        assertEquals("New game started.", next.engineMessage)
        assertNull(next.inheritedMoves, "a new game does not continue a recorded one")
    }

    @Test
    fun applyAutoAiTurnDisplayPlanUpdatesRuntimeAnalysisScoreAndMoveReviewTogether() {
        val afterMove = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
        val playLevel = PlayLevelSetting(group = PlayLevelGroup.Beginner, level = 7)
        val profile = playLevel.toEngineProfile(
            EngineProfile(),
            SearchTimeSettings(com.worksoc.goaicoach.shared.policy.SearchTimeLimit.WithinThreeSeconds),
        )
        val display = AutoAiTurnDisplayPlan(
            playLevel = playLevel,
            profile = profile,
            analysisPreset = playLevel.analysisPreset,
            gameState = afterMove,
            turnEngineMessage = "AI selected Black E5.",
            candidateText = "candidate reset",
            lastMoveText = "Black E5",
            scoreDisplay = ScoreEstimateDisplayPlan(
                scoreText = "Score updated.",
                scoreEstimate = null,
                scoreSnapshots = listOf(localScoreSnapshot(afterMove)),
                engineMessage = "Score estimate complete.",
            ),
            shouldResolveEndgame = false,
            endgamePrePassCandidates = emptyList(),
            nextAnalysisState = afterMove,
        )

        val next = baseCoreState().applyAutoAiTurnDisplayPlan(display, hasHumanSeat = true)

        assertEquals(afterMove, next.gameState)
        assertEquals(playLevel, next.runtimeState.playLevel)
        assertEquals(profile, next.runtimeState.engineProfile)
        assertEquals(playLevel.analysisPreset, next.runtimeState.analysisPreset)
        assertEquals("candidate reset", next.analysisState.candidateText)
        assertEquals("candidate reset", next.analysisState.sideAnalysisTexts[StoneColor.Black])
        assertFalse(next.analysisState.reviewAnalysis.hasEngineCandidates)
        assertEquals("Score updated.", next.scoreState.scoreText)
        assertEquals("Black E5", next.moveReviewState.lastMoveText)
        assertEquals("Score estimate complete.", next.engineMessage)
    }

    private fun undoTo(state: GameState, vararg reviews: MoveReviewMarker) = UndoLocalStatePlan(
        gameState = state,
        candidateText = "Undo cleared current Top Moves.",
        reviewAnalysis = MoveAnalysisSnapshot.empty(state),
        scoreText = "Score estimate not current.",
        scoreSnapshots = emptyList(),
        moveReviewText = "Move review cleared by undo.",
        moveReviews = reviews.toList(),
        lastMoveText = "Black D4",
        endgameLog = "Endgame log cleared by undo.",
    )

    private fun aiTurnDisplay(afterMove: GameState) = AutoAiTurnDisplayPlan(
        playLevel = PlayLevelSetting(),
        profile = EngineProfile(),
        analysisPreset = PlayLevelSetting().analysisPreset,
        gameState = afterMove,
        turnEngineMessage = "",
        candidateText = "",
        lastMoveText = "",
        scoreDisplay = ScoreEstimateDisplayPlan("", null, listOf(localScoreSnapshot(afterMove)), ""),
        shouldResolveEndgame = false,
        endgamePrePassCandidates = emptyList(),
        nextAnalysisState = afterMove,
    )

    @Test
    fun applyAutoAiTurnFailureDisplayPlanKeepsBoardAndScoreState() {
        val before = baseCoreState(
            analysisState = GameSessionAnalysisState.empty(
                state = GameState.empty(),
                candidateText = "previous candidates",
            ),
            engineMessage = "previous engine message",
        )
        val failure = buildAutoAiTurnFailureDisplayPlan(IllegalStateException("engine unavailable"))

        val next = before.applyAutoAiTurnFailureDisplayPlan(failure)

        assertEquals(before.gameState, next.gameState)
        assertEquals(before.scoreState, next.scoreState)
        assertEquals("engine unavailable", next.engineMessage)
        assertEquals(
            "AI turn failed. Current board state was not changed.",
            next.analysisState.candidateText,
        )
    }

    @Test
    fun applyScoreEstimateFailureDisplayPlanClearsEstimateAndKeepsBoard() {
        val estimate = ScoreEstimate(
            status = EngineStatus.ready("estimated"),
            whiteScoreLead = 0.5,
            whiteWinRate = 0.55,
            summary = "estimate",
        )
        val snapshot = ScoreSnapshot(moveNumber = 2, source = ScoreSnapshotSource.EngineEstimate)
        val before = baseCoreState(
            scoreState = GameSessionScoreState(
                scoreText = "existing score",
                scoreEstimate = estimate,
                scoreSnapshots = listOf(snapshot),
                endgameLog = "existing log",
            ),
            engineMessage = "previous message",
        )

        val next = before.applyScoreEstimateFailureDisplayPlan(
            ScoreEstimateFailureDisplayPlan(engineMessage = "score failed"),
        )

        assertEquals(before.gameState, next.gameState)
        assertEquals("existing score", next.scoreState.scoreText)
        assertNull(next.scoreState.scoreEstimate)
        assertEquals(listOf(snapshot), next.scoreState.scoreSnapshots)
        assertEquals("existing log", next.scoreState.endgameLog)
        assertEquals("score failed", next.engineMessage)
    }

    @Test
    fun applyTopMoveAnalysisFailureDisplayPlanClearsReviewAndMessage() {
        val beforeState = GameState.empty()
        val targetState = beforeState.play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
        val candidate = CandidateMove(
            move = Move.Play(
                player = StoneColor.Black,
                coordinate = BoardCoordinate.fromLabel("D4", BoardSize.Nine),
            ),
            pointLoss = 0.0,
        )
        val before = baseCoreState(
            gameState = beforeState,
            analysisState = GameSessionAnalysisState(
                candidateMoves = listOf(candidate),
                candidateText = "previous candidates",
                reviewAnalysis = MoveAnalysisSnapshot.from(beforeState, listOf(candidate)),
                reviewCandidateMoves = listOf(candidate),
                lastAnalysisKey = analysisKeyFor(
                    state = beforeState,
                    preset = AnalysisPreset.Lite,
                    limit = EngineProfile().analysisLimit,
                    deep = false,
                ),
            ),
            engineMessage = "previous message",
        )

        val next = before.applyTopMoveAnalysisFailureDisplayPlan(
            TopMoveAnalysisFailureDisplayPlan(
                targetState = targetState,
                engineMessage = "top moves failed",
                clearDisplayedTopMoves = true,
                candidateText = "Top Moves analysis failed.",
            ),
        )

        assertEquals(before.gameState, next.gameState)
        assertEquals(emptyList<CandidateMove>(), next.analysisState.candidateMoves)
        assertEquals("Top Moves analysis failed.", next.analysisState.candidateText)
        assertEquals(emptyList<CandidateMove>(), next.analysisState.reviewCandidateMoves)
        assertFalse(next.analysisState.reviewAnalysis.hasEngineCandidates)
        assertNull(next.analysisState.lastAnalysisKey)
        assertEquals("top moves failed", next.engineMessage)
    }

    @Test
    fun applyHumanMoveLocalResultClearsDisplayedTopMovesAndRefreshesReview() {
        val coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine)
        val beforeMove = GameState.empty()
        val afterMove = beforeMove.play(Move.Play(StoneColor.Black, coordinate))
        val candidate = CandidateMove(
            move = Move.Play(StoneColor.Black, coordinate),
            pointLoss = 0.0,
        )
        val marker = MoveReviewMarker(
            coordinate = coordinate,
            moveNumber = 1,
            tone = MoveReviewTone.Excellent,
        )
        val core = baseCoreState(
            gameState = beforeMove,
            analysisState = GameSessionAnalysisState(
                candidateMoves = listOf(candidate),
                candidateText = "candidate text",
                reviewAnalysis = MoveAnalysisSnapshot.from(beforeMove, listOf(candidate)),
                reviewCandidateMoves = listOf(candidate),
                lastAnalysisKey = analysisKeyFor(
                    state = beforeMove,
                    preset = AnalysisPreset.Lite,
                    limit = EngineProfile().analysisLimit,
                    deep = false,
                ),
            ),
        )
        val result = HumanMoveLocalResult(
            afterMove = afterMove,
            moveReview = MoveReviewResult(marker = marker, text = "Move review: E5 excellent."),
            moveReviews = listOf(marker),
            lastMoveText = "Black E5",
            capturedText = "Captured: Black 0 / White 0",
            localScoreSnapshot = localScoreSnapshot(afterMove),
            localFinalScore = null,
        )

        val next = core.applyHumanMoveLocalResult(result)

        assertEquals(afterMove, next.gameState)
        assertEquals(emptyList<CandidateMove>(), next.analysisState.candidateMoves)
        assertEquals("candidate text", next.analysisState.candidateText)
        assertFalse(next.analysisState.reviewAnalysis.hasEngineCandidates)
        assertNull(next.analysisState.lastAnalysisKey)
        assertEquals("Score estimate not current.", next.scoreState.scoreText)
        assertNull(next.scoreState.scoreEstimate)
        assertEquals("Move review: E5 excellent.", next.moveReviewState.moveReviewText)
        assertEquals(listOf(marker), next.moveReviewState.moveReviews)
        assertEquals("Black E5", next.moveReviewState.lastMoveText)
    }

    @Test
    fun applyUndoLocalStatePlanRewindsStateAndKeepsEngineMessage() {
        val marker = MoveReviewMarker(
            coordinate = BoardCoordinate.fromLabel("D4", BoardSize.Nine),
            moveNumber = 1,
            tone = MoveReviewTone.Good,
        )
        val undo = undoTo(GameState.empty(), marker)

        val next = baseCoreState(isGameEnded = true, engineMessage = "previous message")
            .applyUndoLocalStatePlan(undo)

        assertEquals(GameState.empty(), next.gameState)
        assertFalse(next.isGameEnded)
        assertEquals("Undo cleared current Top Moves.", next.analysisState.candidateText)
        assertEquals("Score estimate not current.", next.scoreState.scoreText)
        assertEquals("Move review cleared by undo.", next.moveReviewState.moveReviewText)
        assertEquals(listOf(marker), next.moveReviewState.moveReviews)
        assertEquals(1L, next.runtimeState.sessionGeneration)
        // 회귀 방지: 무르기는 엔진 오퍼레이션 무효화용 sessionGeneration은 올리지만,
        // 프리미엄 매치 바인딩용 matchGeneration은 건드리지 않아야 한다 — 그렇지 않으면
        // 프리미엄이 활성화된 상태에서 무르기를 누르는 순간 프리미엄이 풀려버린다.
        assertEquals(0L, next.runtimeState.matchGeneration)
        assertEquals("previous message", next.engineMessage)
    }

    @Test
    fun applySavedGameRestorePlanBumpsBothSessionAndMatchGeneration() {
        val playLevel = PlayLevelSetting(group = PlayLevelGroup.Intermediate, level = 5)
        val searchTimeSettings = SearchTimeSettings(com.worksoc.goaicoach.shared.policy.SearchTimeLimit.WithinThreeSeconds)
        val profile = playLevel.toEngineProfile(EngineProfile(), searchTimeSettings)
        val restore = SavedGameRestorePlan(
            gameState = GameState.empty(),
            playerSetup = PlayerSetup(),
            runtime = RuntimePlayLevelSelection(
                playLevel = playLevel,
                engineProfile = profile,
                analysisPreset = playLevel.analysisPreset,
                searchTimeSettings = searchTimeSettings,
            ),
            topMovesEnabled = false,
            candidateText = "restored candidates",
            reviewAnalysis = MoveAnalysisSnapshot.empty(GameState.empty()),
            scoreText = "restored score",
            scoreSnapshots = emptyList(),
            moveReviewText = "restored move review",
            lastMoveText = "None",
            endgameLog = "restored endgame log",
            engineMessage = "Saved game restored.",
            inheritedMoves = listOf(Move.Pass(StoneColor.Black)),
        )

        val next = baseCoreState(isGameEnded = true).applySavedGameRestorePlan(restore)

        assertEquals(1L, next.runtimeState.sessionGeneration)
        // 저장된 대국 로드는 새 매치를 여는 것과 동등하므로 matchGeneration도 함께 증가한다.
        assertEquals(1L, next.runtimeState.matchGeneration)
        assertEquals(restore.inheritedMoves, next.inheritedMoves)
    }

    /**
     * 「한 수도 안 둔 판」(백로그 #320) — 사람이 두기 전에 AI가 이은 수와 기권은 둔 것이 아니다. 무른 뒤에 두었으면 원 기록과
     * 같은 자리여도 둔 것이고, AI끼리 두는 판에서는 AI의 수가 곧 둔 수다. 좌석을 보고 재지 않으므로 끝난 판에서 다음 대국의 좌석을 골라도 답이 바뀌지 않는다.
     */
    @Test
    fun aContinuedGameIsUntouchedUntilAPersonPlays() {
        fun play(row: Int, column: Int, player: StoneColor) = Move.Play(player, BoardCoordinate(row, column))
        val inherited = GameState.empty().play(play(2, 2, StoneColor.Black))
        val continued = baseCoreState().copy(gameState = inherited, inheritedMoves = inherited.moves)
        fun GameSessionCoreState.on(state: GameState) = copy(gameState = state)
        fun GameSessionCoreState.aiPlays(move: Move, hasHumanSeat: Boolean = true) =
            applyAutoAiTurnDisplayPlan(aiTurnDisplay(gameState.play(move)), hasHumanSeat)
        val answered = continued.aiPlays(play(6, 6, StoneColor.White))

        assertTrue(continued.isUntouchedContinuation)
        assertTrue(answered.isUntouchedContinuation, "the AI answered, the person has not played")
        assertTrue(answered.on(answered.gameState.play(Move.Resign(StoneColor.Black))).isUntouchedContinuation)
        assertFalse(answered.on(answered.gameState.play(Move.Pass(StoneColor.Black))).isUntouchedContinuation)
        val played = answered.on(answered.gameState.play(play(2, 6, StoneColor.Black)))
        assertFalse(played.aiPlays(play(6, 2, StoneColor.White)).isUntouchedContinuation, "the next AI move does not hide the person's move")
        val undone = continued.applyUndoLocalStatePlan(undoTo(GameState.empty()))
        assertTrue(undone.isUntouchedContinuation, "going back is not playing")
        assertFalse(undone.on(inherited).aiPlays(play(4, 4, StoneColor.White)).isUntouchedContinuation, "played the recorded move again, by hand")
        assertFalse(continued.aiPlays(play(6, 6, StoneColor.White), hasHumanSeat = false).isUntouchedContinuation, "nobody sits here, so an AI move counts")
        assertFalse(continued.copy(inheritedMoves = null).isUntouchedContinuation, "not a continued game")
    }

    @Test
    fun applyPlayerSetupChangePlanUpdatesRuntimeAndAnalysisTogether() {
        val playLevel = PlayLevelSetting(group = PlayLevelGroup.Intermediate, level = 5)
        val searchTimeSettings = SearchTimeSettings(com.worksoc.goaicoach.shared.policy.SearchTimeLimit.WithinThreeSeconds)
        val profile = playLevel.toEngineProfile(EngineProfile(), searchTimeSettings)
        val runtime = RuntimePlayLevelSelection(
            playLevel = playLevel,
            engineProfile = profile,
            analysisPreset = playLevel.analysisPreset,
            searchTimeSettings = searchTimeSettings,
        )
        val change = PlayerSetupChangePlan.Apply(
            playerSetup = PlayerSetup(),
            runtime = runtime,
            reviewAnalysis = MoveAnalysisSnapshot.empty(GameState.empty()),
            topMoveClearMessage = "Player setup changed. Analysis cache will rebuild.",
        )

        val next = baseCoreState().applyPlayerSetupChangePlan(change)

        assertEquals(playLevel, next.runtimeState.playLevel)
        assertEquals(profile, next.runtimeState.engineProfile)
        assertEquals(playLevel.analysisPreset, next.runtimeState.analysisPreset)
        assertEquals("Player setup changed. Analysis cache will rebuild.", next.analysisState.candidateText)
        assertFalse(next.analysisState.reviewAnalysis.hasEngineCandidates)
    }

    @Test
    fun applyHumanEngineSyncFailurePlanUpdatesScoreAnalysisAndMessage() {
        val snapshots = listOf(localScoreSnapshot(GameState.empty()))
        val failure = HumanEngineSyncFailurePlan(
            scoreSnapshots = snapshots,
            candidateText = "Captured: Black 0 / White 0",
            engineMessage = "Human move accepted, but engine sync failed.",
        )

        val next = baseCoreState().applyHumanEngineSyncFailurePlan(failure)

        assertEquals(snapshots, next.scoreState.scoreSnapshots)
        assertEquals("Captured: Black 0 / White 0", next.analysisState.candidateText)
        assertEquals("Human move accepted, but engine sync failed.", next.engineMessage)
    }

    private fun baseCoreState(
        gameState: GameState = GameState.empty(),
        isGameEnded: Boolean = false,
        analysisState: GameSessionAnalysisState = GameSessionAnalysisState.empty(gameState),
        scoreState: GameSessionScoreState = GameSessionScoreState.reset(
            scoreText = "No score estimate yet.",
            scoreSnapshots = listOf(localScoreSnapshot(gameState)),
            endgameLog = "No endgame result recorded.",
        ),
        runtimeState: GameSessionRuntimeState = GameSessionRuntimeState(
            playLevel = PlayLevelSetting(),
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
        ),
        moveReviewState: GameSessionMoveReviewState = GameSessionMoveReviewState.reset(
            moveReviewText = "No move review yet.",
            lastMoveText = "None",
        ),
        engineMessage: String = "Engine not initialized.",
    ): GameSessionCoreState =
        GameSessionCoreState(
            gameState = gameState,
            isGameEnded = isGameEnded,
            analysisState = analysisState,
            scoreState = scoreState,
            runtimeState = runtimeState,
            moveReviewState = moveReviewState,
            engineMessage = engineMessage,
        )
}
