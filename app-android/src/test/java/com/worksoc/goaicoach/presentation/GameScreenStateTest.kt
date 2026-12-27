package com.worksoc.goaicoach.presentation

import com.worksoc.goaicoach.application.analysis.PositionAnalysisCacheOptimizationUiState
import com.worksoc.goaicoach.application.contract.GameSessionRuntimeState
import com.worksoc.goaicoach.application.engine.EngineBenchmarkUiState
import com.worksoc.goaicoach.application.engine.localScoreSnapshot
import com.worksoc.goaicoach.application.engine.operation.EngineActivityIndicator
import com.worksoc.goaicoach.application.movereview.MoveReviewMarker
import com.worksoc.goaicoach.application.movereview.MoveReviewTone
import com.worksoc.goaicoach.application.premium.state.PaidDisplays
import com.worksoc.goaicoach.application.rankmeasure.rankMeasurePlayerSetup
import com.worksoc.goaicoach.application.savedgame.SavedGameSnapshot
import com.worksoc.goaicoach.application.savedgame.SavedSessionUiState
import com.worksoc.goaicoach.application.session.*
import com.worksoc.goaicoach.application.session.AutoAiTurnUiState
import com.worksoc.goaicoach.application.session.GameSessionAnalysisState
import com.worksoc.goaicoach.application.session.GameSessionControllerState
import com.worksoc.goaicoach.application.session.GameSessionCoreState
import com.worksoc.goaicoach.application.session.GameSessionMoveReviewState
import com.worksoc.goaicoach.application.session.GameSessionScoreState
import com.worksoc.goaicoach.application.session.GameSessionSettingsState
import com.worksoc.goaicoach.match.AutoPlayDelaySetting
import com.worksoc.goaicoach.match.MatchMode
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
import com.worksoc.goaicoach.shared.enginecontract.OwnershipEstimate
import com.worksoc.goaicoach.shared.enginecontract.ScoreEstimate
import com.worksoc.goaicoach.shared.policy.KgsRank
import com.worksoc.goaicoach.shared.policy.PlayLevelSetting
import com.worksoc.goaicoach.shared.policy.SearchTimeLimit
import com.worksoc.goaicoach.shared.policy.SearchTimeSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameScreenStateTest {
    @Test
    fun buildGameScreenStateExposesCurrentTurnAndDefaultUxOptions() {
        val gameState = GameState.empty(nextPlayer = StoneColor.White)
        val screenState = buildGameScreenState(defaultInput(gameState = gameState))

        assertEquals(StoneColor.White, screenState.nextPlayer)
        assertFalse(screenState.uxOptions.showCoordinates)
        assertTrue(screenState.uxOptions.showLastMoveRing)
        assertTrue(screenState.uxOptions.showOwnershipOverlay)
        assertFalse(screenState.uxOptions.showMoveNumbers)
        assertEquals(AutoPlayDelaySetting.Default, screenState.autoPlayDelaySetting)
        assertEquals("AI turn: White", screenState.turnStatusText)
        assertEquals("Time B 1.2s / W 0.0s", screenState.turnTimeText)
        assertNull(screenState.resumePrompt)
    }

    @Test
    fun nonBlockingTopMoveSearchDoesNotDisableUndoOrEval() {
        val gameState = GameState.empty()
            .play(
                Move.Play(
                    StoneColor.Black,
                    com.worksoc.goaicoach.shared.domain.BoardCoordinate.fromLabel("E5", BoardSize.Nine),
                ),
            )
        val screenState = buildGameScreenState(
            defaultInput(
                gameState = gameState,
                isEngineBusy = true,
                isEngineBlockingBusy = false,
            ),
        )

        val actions = screenState.actionButtons.associateBy { it.role }
        assertTrue(requireNotNull(actions[GameActionButtonRole.Undo]).enabled)
        assertTrue(requireNotNull(actions[GameActionButtonRole.Eval]).enabled)
    }

    @Test
    fun buildGameScreenStateShowsResumePromptWithoutWaitingForTheEngine() {
        val resumableState = GameState.empty()
            .play(Move.Pass(StoneColor.Black))
        val snapshot = SavedGameSnapshot(
            gameState = resumableState,
            playerSetup = PlayerSetup(),
            playLevel = PlayLevelSetting(),
            topMovesEnabled = true,
            savedAtMillis = 123L,
        )

        // 엔진이 켜지는 중에도 보인다 — 홈의 덮어쓰기 경고가 이 값을 본다.
        val visible = buildGameScreenState(
            defaultInput(
                pendingSavedSession = snapshot,
                shouldShowResumePrompt = true,
                hasCompletedEngineStartup = false,
                isEngineBusy = true,
            ),
        )

        assertEquals(snapshot, visible.resumePrompt?.snapshot)
    }

    @Test
    fun buildGameScreenStateBuildsDefaultActionButtonStates() {
        val screenState = buildGameScreenState(defaultInput())

        assertEquals(
            listOf(
                GameActionButtonRole.Pass,
                GameActionButtonRole.Undo,
                GameActionButtonRole.TopMoves,
                GameActionButtonRole.Eval,
            ),
            screenState.actionButtons.map { it.role },
        )
        assertTrue(screenState.actionButtons.first { it.role == GameActionButtonRole.Pass }.enabled)
        assertTrue(screenState.actionButtons.first { it.role == GameActionButtonRole.Pass }.isFilled)
        assertFalse(screenState.actionButtons.first { it.role == GameActionButtonRole.Undo }.enabled)
        assertFalse(screenState.actionButtons.first { it.role == GameActionButtonRole.TopMoves }.isFilled)
        assertTrue(screenState.actionButtons.first { it.role == GameActionButtonRole.Eval }.enabled)
    }

    @Test
    fun buildGameScreenStateKeepsTopMovesButtonActiveWhileBusyWhenToggleIsOn() {
        val screenState = buildGameScreenState(
            defaultInput(
                isEngineBusy = true,
                isEngineBlockingBusy = true,
                topMovesEnabled = true,
            ),
        )

        val topMoves = screenState.actionButtons.first { it.role == GameActionButtonRole.TopMoves }
        assertTrue(topMoves.enabled)
        assertTrue(topMoves.isFilled)
        assertFalse(screenState.actionButtons.first { it.role == GameActionButtonRole.Pass }.enabled)
        assertTrue(screenState.actionButtons.first { it.role == GameActionButtonRole.Eval }.enabled)
    }

    /**
     * **승급 대국에서는 형세 보기·추천 수·무르기가 꺼진다**(백로그 #219, 사용자 2026-10-06 「셋 다 끔」) — 도움을 받고 이긴 판은
     * 기력을 재지 못한다. 설정에 켜 둔 토글도 꺼진 것으로 그린다: 켜진 채 잠기면 "켜 둔 토글은 언제나 끌 수 있어야 한다"와 부딪힌다.
     * 착수·패스는 그대로다. 판이 끝나면 일반 대국과 같은 규칙으로 돌아간다(복기는 막지 않는다).
     */
    @Test
    fun aRankMeasureGameTurnsOffEvalTopMovesAndUndo() {
        // 흑(사람)·백이 한 수씩 둔 뒤 — 다시 사람 차례다(패스가 열려 있는지 함께 본다).
        val humanToPlay = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate(2, 2)))
            .play(Move.Play(StoneColor.White, BoardCoordinate(6, 6)))
        val rankMeasure = rankMeasurePlayerSetup(StoneColor.Black, KgsRank.kyu(18))
        fun buttons(playerSetup: PlayerSetup, isGameEnded: Boolean = false) =
            buildGameScreenState(
                defaultInput(gameState = humanToPlay, topMovesEnabled = true, showOwnershipOverlay = true, playerSetup = playerSetup, isGameEnded = isGameEnded),
            ).actionButtons.associateBy { it.role }

        val measuring = buttons(rankMeasure)
        listOf(GameActionButtonRole.Eval, GameActionButtonRole.TopMoves, GameActionButtonRole.Undo).forEach { role ->
            assertFalse("$role must be off in a rank-measure game", requireNotNull(measuring[role]).enabled)
        }
        assertFalse(requireNotNull(measuring[GameActionButtonRole.Eval]).isFilled)
        assertFalse(requireNotNull(measuring[GameActionButtonRole.TopMoves]).isFilled)
        assertTrue("passing is play, not help", requireNotNull(measuring[GameActionButtonRole.Pass]).enabled)

        val regular = buttons(PlayerSetup())
        listOf(GameActionButtonRole.Eval, GameActionButtonRole.TopMoves, GameActionButtonRole.Undo).forEach { role ->
            assertTrue("$role stays as it was in a regular game", requireNotNull(regular[role]).enabled)
        }
        assertTrue("an ended rank-measure game shows its toggles as they are", requireNotNull(buttons(rankMeasure, isGameEnded = true)[GameActionButtonRole.TopMoves]).isFilled)
    }

    /**
     * 백로그 #313 — **잠긴 값은 화면 상태에 실리지 않는다.** 새 화면이 확인을 빠뜨려도 새어 나갈 것이 없다. 점수 그래프의 승률은
     * 유료가 아니라 누구에게나 실린다. 승급 대국은 열려 있어도 끝날 때까지 영역과 점수가 없다(#219).
     */
    @Test
    fun lockedDisplaysNeverReachTheScreenState() {
        val state = GameState.empty().play(Move.Play(StoneColor.Black, BoardCoordinate(2, 2)))
        val ownership = OwnershipEstimate(blackLikelyPoints = 1, whiteLikelyPoints = 2, neutralOrUnclearPoints = 3, threshold = 0.5)
        fun screen(paidDisplays: PaidDisplays, isOn: Boolean = true, isGameEnded: Boolean = false, playerSetup: PlayerSetup = PlayerSetup()) =
            buildGameScreenState(
                defaultInput(gameState = state, showOwnershipOverlay = isOn, isGameEnded = isGameEnded, playerSetup = playerSetup, paidDisplays = paidDisplays).copy(
                    uxOptions = KaTrainUxOptions(showOwnershipOverlay = isOn, showMoveReview = true),
                    candidateMoves = listOf(CandidateMove(Move.Pass(StoneColor.White))),
                    moveReviews = listOf(MoveReviewMarker(BoardCoordinate(2, 2), moveNumber = 1, tone = MoveReviewTone.Good)),
                    scoreEstimate = ScoreEstimate(EngineStatus.ready("ready"), whiteWinRate = 0.4, whiteScoreLead = -3.5, ownership = ownership, summary = ""),
                ),
            )
        val locked = PaidDisplays(eval = false, topMoves = false, moveReview = false)

        screen(locked).let { shown ->
            assertTrue(shown.analysis.candidateMoves.isEmpty())
            assertTrue(shown.analysis.moveReviews.isEmpty())
            assertFalse(shown.analysis.showsMoveReview)
            assertNull(shown.score.ownership)
            assertNull(shown.score.whiteScoreLead)
            assertEquals(0.4, shown.score.whiteWinRate)
        }
        screen(Unlocked).let { shown ->
            assertEquals(1, shown.analysis.candidateMoves.size)
            assertEquals(1, shown.analysis.moveReviews.size)
            assertTrue(shown.analysis.showsMoveReview)
            assertEquals(ownership, shown.score.ownership)
            assertEquals(-3.5, shown.score.whiteScoreLead)
        }
        // 켜지 않았으면 대국 중에는 없고, 끝난 판의 영역은 켜지 않았어도 있다(단추의 점수는 켠 사람에게만).
        assertNull(screen(Unlocked, isOn = false).score.ownership)
        screen(Unlocked, isOn = false, isGameEnded = true).let { ended ->
            assertEquals(ownership, ended.score.ownership)
            assertNull(ended.score.whiteScoreLead)
        }
        val rankMeasure = rankMeasurePlayerSetup(StoneColor.Black, KgsRank.kyu(18))
        assertNull(screen(Unlocked, playerSetup = rankMeasure).score.ownership)
        assertNull(screen(Unlocked, playerSetup = rankMeasure).score.whiteScoreLead)
        assertEquals(ownership, screen(Unlocked, playerSetup = rankMeasure, isGameEnded = true).score.ownership)
    }

    @Test
    fun coachingButtonsShareTheSameGateOnceTheGameEnded() {
        // 2026-08-30 실기 버그: 대국이 끝나거나 새 대국을 준비하는 동안 **형세 버튼만** 눌렸고,
        // 누르면 1회권이 실제로 차감됐다(9 → 8 → 7). 추천 수는 `!isGameEnded`를 봤는데 형세는
        // 보지 않아 조건이 갈려 있었다. 둘은 같은 게이트를 써야 한다.
        val ended = buildGameScreenState(
            defaultInput(isGameEnded = true, topMovesEnabled = false, showOwnershipOverlay = false),
        )

        val actions = ended.actionButtons.associateBy { it.role }
        assertFalse(requireNotNull(actions[GameActionButtonRole.Eval]).enabled)
        assertFalse(requireNotNull(actions[GameActionButtonRole.TopMoves]).enabled)
    }

    /**
     * **새 판 준비 중은 끝난 판이 아니다**(QA-06, 2026-11-23). 판은 엔진이 답한 뒤에 갈려 그동안 `isGameEnded`·수순이 앞 판의
     * 것이다 — 결과 배지 · 재대국/복기하기/대국 설정 · 「← 홈」이 그대로 남아 앞 판의 복기가 열렸다. 그 구간에는 칸이
     * 기권 · 통과 · 무르기로 돌아오므로, 종국을 보지 않는 `canUndoLastTurn`만으로는 앞 판의 수순을 무를 수 있었다.
     * 앱 시작의 엔진 기동(`StartingUp`) 중에 되살린 끝난 판은 끝난 판 그대로다.
     */
    @Test
    fun preparingANewGameIsNotAFinishedGame() {
        // 흑(사람)·백이 한 수씩 — 진행 중이면 무르기가 열리는 판이다(아래 판정이 종국 가드를 재게 하는 전제).
        val previousGame = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate(2, 2)))
            .play(Move.Play(StoneColor.White, BoardCoordinate(6, 6)))
        fun screen(isGameEnded: Boolean, hasCompletedEngineStartup: Boolean = true, indicator: EngineActivityIndicator? = null) =
            buildGameScreenState(
                defaultInput(gameState = previousGame, isGameEnded = isGameEnded, hasCompletedEngineStartup = hasCompletedEngineStartup)
                    .copy(engineActivityIndicator = indicator),
            )
        fun GameScreenState.undoEnabled() = requireNotNull(actionButtons.associateBy { it.role }[GameActionButtonRole.Undo]).enabled

        assertTrue("전제: 진행 중인 이 판은 무를 수 있다", screen(isGameEnded = false).undoEnabled())

        val preparing = screen(isGameEnded = true, indicator = EngineActivityIndicator.PreparingNewGame)
        assertTrue(preparing.isPreparingNewGame)
        assertFalse("새 판 준비 중에 끝난 판의 것(배지 · 끝난 판 버튼 · 「← 홈」)을 그린다", preparing.showsFinishedGame)
        assertTrue("`isGameEnded` 자체는 그대로다(종료 버튼 묶음·계가 오버레이가 기댄다)", preparing.isGameEnded)
        assertFalse("새 판 준비 중에 앞 판의 수순을 무를 수 있다", preparing.undoEnabled())

        val restoredAtColdStart = screen(isGameEnded = true, hasCompletedEngineStartup = false, indicator = EngineActivityIndicator.StartingUp)
        assertFalse(restoredAtColdStart.isPreparingNewGame)
        assertTrue("앱 시작 기동 중에 되살린 끝난 판이 끝난 판으로 보이지 않는다", restoredAtColdStart.showsFinishedGame)

        assertTrue("평범한 끝난 판", screen(isGameEnded = true).showsFinishedGame)
        assertFalse("진행 중인 판은 준비 중인 새 판이 아니다", screen(isGameEnded = false, indicator = EngineActivityIndicator.PreparingNewGame).isPreparingNewGame)
    }

    /**
     * **빈 판에서 형세는 닫히고, 추천 수는 열린다** (2026-09-18 사용자 제보로 #43이 반만 뒤집혔다).
     *
     * #43은 *"빈 판의 형세는 덤만 반영된 자명한 값이고 추천 수는 정석 첫수"* 라며 **둘을 함께**
     * 막았다. 그 전제가 뒤집혔다 — *"첫수를 둬야 하는 상황에서도 어디다 둘지 추천받을 수
     * 있어야 한다."* 빈 판에서 둘은 성질이 다르다: 형세는 아직 **답이 없고**(둔 돌이 없다),
     * 추천 수는 **답이 있다**(첫 수 자리).
     *
     * ⚠️ 토글이 꺼진 상태로 확인해야 한다 — 켜져 있으면 `coachingButtonEnabled`가
     * "끌 수는 있어야 한다"로 열어 주어 이 조건을 통과해 버린다.
     */
    @Test
    fun onAnEmptyBoardEvalStaysClosedButTopMovesIsOpen() {
        val empty = buildGameScreenState(
            defaultInput(showOwnershipOverlay = false, topMovesEnabled = false),
        ).actionButtons.associateBy { it.role }

        assertFalse(
            "빈 판에서 형세가 열렸다 — 둔 돌이 없어 덤만 반영된 자명한 값인데 1회권이 나간다(#43).",
            requireNotNull(empty[GameActionButtonRole.Eval]).enabled,
        )
        assertTrue(
            "빈 판에서 추천 수가 잠겼다 — 첫 수를 두려는 사람이 코치를 못 부른다(2026-09-18 사용자 제보).",
            requireNotNull(empty[GameActionButtonRole.TopMoves]).enabled,
        )
    }

    @Test
    fun evalOpensAsSoonAsOneMoveIsPlayed() {
        val afterFirstMove = buildGameScreenState(
            defaultInput(
                gameState = GameState.empty().play(
                    Move.Play(
                        StoneColor.Black,
                        com.worksoc.goaicoach.shared.domain.BoardCoordinate.fromLabel("E5", BoardSize.Nine),
                    ),
                ),
                showOwnershipOverlay = false,
                topMovesEnabled = false,
            ),
        ).actionButtons.associateBy { it.role }

        assertTrue(requireNotNull(afterFirstMove[GameActionButtonRole.Eval]).enabled)
    }

    @Test
    fun anAlreadyShownOverlayCanStillBeTurnedOffOnAnEmptyBoard() {
        // #43의 가드를 `canRequest` 쪽에만 넣은 이유. 프리미엄 사용자가 형세를 켜 둔 채 새
        // 대국을 시작하면 빈 판인데 표시가 켜져 있는데, 그때 버튼까지 잠그면 끄지 못하고 갇힌다.
        val screenState = buildGameScreenState(defaultInput(showOwnershipOverlay = true))

        assertTrue(screenState.actionButtons.first { it.role == GameActionButtonRole.Eval }.enabled)
    }

    @Test
    fun coachingButtonsCloseWhileTheEngineBlocks() {
        // AI가 생각하는 중에 분석을 요청해 봐야 지금 국면의 답이 아니다. 그런데도 표는 나간다.
        // 차단 여부와 무관하게 `isEngineBusy`면 잠근다 — 요청을 받아 주는 쪽
        // (`buildScoreEstimateRequestPlan`)이 바로 그 조건에서 거절하기 때문이다.
        val busy = buildGameScreenState(
            defaultInput(
                isEngineBusy = true,
                isEngineBlockingBusy = false,
                topMovesEnabled = false,
                showOwnershipOverlay = false,
            ),
        )

        val actions = busy.actionButtons.associateBy { it.role }
        assertFalse(requireNotNull(actions[GameActionButtonRole.Eval]).enabled)
        assertFalse(requireNotNull(actions[GameActionButtonRole.TopMoves]).enabled)
    }

    /** 엔진 없이 받는 형세는 화면에 아무것도 그리지 않는다 — 사람끼리 두는 판도 준비될 때까지 잠근다(#316). */
    @Test
    fun evalWaitsForTheEngineInATwoPlayerGameToo() {
        fun evalEnabled(isEngineReady: Boolean) = buildGameScreenState(
            defaultInput(
                gameState = GameState.empty().play(Move.Pass(StoneColor.Black)),
                showOwnershipOverlay = false,
            ).copy(matchMode = MatchMode.LocalTwoPlayer, isEngineReady = isEngineReady),
        ).actionButtons.first { it.role == GameActionButtonRole.Eval }.enabled

        assertFalse(evalEnabled(isEngineReady = false))
        assertTrue(evalEnabled(isEngineReady = true))
    }

    @Test
    fun topMovesClosesOnTheAiTurnBecauseItsGateChecksTheSeat() {
        // `shouldRequestTopMoveAnalysis`는 좌석까지 본다(`seatFor(nextPlayer).isHuman`). 형세 판단
        // 게이트는 좌석을 보지 않으므로 **두 버튼의 조건이 여기서 갈리는 것이 맞다** — 각자 자기
        // 게이트와 정확히 같아야 표가 새지 않는다.
        // ⚠️ 빈 판을 쓰면 안 된다 — 수순 0수에서는 **형세가 닫히므로**(#43의 절반은 유효하다)
        // "좌석 때문에 갈린다"는 이 테스트의 요지가 흐려진다. 흑이 한 수 두면 자연스럽게
        // 백(AI) 차례가 되고, 그때 형세는 열려 있고 추천 수만 좌석 때문에 닫힌다.
        // ⚠️ 2026-09-18부터 **빈 판에서도 추천 수는 열린다** — 그래서 빈 판을 쓰면 이 테스트가
        // 잡으려는 좌석 조건 대신 "둘 다 열림"을 보게 돼 아무것도 못 잡는다.
        val aiTurn = buildGameScreenState(
            defaultInput(
                gameState = GameState.empty().play(
                    Move.Play(
                        StoneColor.Black,
                        com.worksoc.goaicoach.shared.domain.BoardCoordinate.fromLabel("E5", BoardSize.Nine),
                    ),
                ),
                topMovesEnabled = false,
                showOwnershipOverlay = false,
            ),
        )

        val actions = aiTurn.actionButtons.associateBy { it.role }
        assertFalse(requireNotNull(actions[GameActionButtonRole.TopMoves]).enabled)
        assertTrue(requireNotNull(actions[GameActionButtonRole.Eval]).enabled)
    }

    @Test
    fun anAlreadyOnToggleStaysEnabledSoItCanBeTurnedOff() {
        // 게이트가 닫혔다고 켜진 표시까지 잠그면 사용자가 그것을 끄지 못한 채 갇힌다.
        val ended = buildGameScreenState(
            defaultInput(isGameEnded = true, topMovesEnabled = true, showOwnershipOverlay = true),
        )

        val actions = ended.actionButtons.associateBy { it.role }
        assertTrue(requireNotNull(actions[GameActionButtonRole.Eval]).enabled)
        assertTrue(requireNotNull(actions[GameActionButtonRole.TopMoves]).enabled)
    }

    @Test
    fun buildGameScreenStateInputCanBeDerivedFromControllerState() {
        val gameState = GameState.empty(nextPlayer = StoneColor.White)
        val controller = GameSessionControllerState(
            core = GameSessionCoreState(
                gameState = gameState,
                isGameEnded = false,
                analysisState = GameSessionAnalysisState.empty(gameState, candidateText = "analysis"),
                scoreState = GameSessionScoreState.reset(
                    scoreText = "score",
                    scoreSnapshots = listOf(localScoreSnapshot(gameState)),
                    endgameLog = "endgame",
                ),
                runtimeState = GameSessionRuntimeState(
                    playLevel = PlayLevelSetting(level = 3),
                    engineProfile = EngineProfile(name = "Test"),
                    analysisPreset = AnalysisPreset.Lite,
                ),
                moveReviewState = GameSessionMoveReviewState.reset(
                    moveReviewText = "review",
                    lastMoveText = "White pass",
                ),
                engineMessage = "engine",
            ),
            settings = GameSessionSettingsState(
                playerSetup = PlayerSetup(),
                autoPlayDelaySetting = AutoPlayDelaySetting.Slow,
                searchTimeSettings = SearchTimeSettings(SearchTimeLimit.WithinThreeSeconds),
                topMovesEnabled = true,
                boardSize = BoardSize.Nine,
            ),
            benchmark = EngineBenchmarkUiState(benchmarkText = "bench"),
            savedSession = SavedSessionUiState(),
            autoAiTurn = AutoAiTurnUiState(),
            positionCacheOptimization = PositionAnalysisCacheOptimizationUiState(),
        )

        val input = buildGameScreenStateInput(
            controller = controller,
            uxOptions = KaTrainUxOptions(showMoveNumbers = true),
            paidDisplays = Unlocked,
            engineName = "KataGo",
            engineDiagnostic = "ready",
            isEngineReady = true,
            isEngineBusy = false,
            isEngineBlockingBusy = false,
            analysisCacheStats = "entries=1",
            isScoreGraphExpanded = true,
            turnTimeText = "Time B 0.0s / W 0.0s",
            hasCompletedEngineStartup = true,
        )

        assertEquals(gameState, input.gameState)
        assertEquals(AutoPlayDelaySetting.Slow, input.autoPlayDelaySetting)
        assertEquals(PlayLevelSetting(level = 3), input.playLevel)
        assertEquals(StoneColor.White, input.matchSeats.current.player)
        assertTrue(input.topMovesEnabled)
        assertEquals("score", input.scoreText)
        assertTrue(input.uxOptions.showMoveNumbers)
        assertFalse(input.isAwaitingEngineTimeoutChoice)
    }

    /**
     * refactor backlog #74 — 시간 초과 표시가 **지금 국면(세대·수순 길이)** 과 맞을 때만 화면이 선택을 기다린다.
     * 무르기·새 대국·나가기가 세대를 올리면 저절로 풀린다.
     */
    @Test
    fun awaitingEngineTimeoutChoiceFollowsTheCurrentGenerationAndPosition() {
        fun screenFor(generation: Long, timedOut: AutoAiTurnTimeout?, resignationOffer: AutoAiTurnTimeout? = null): GameScreenState {
            val gameState = GameState.empty()
            val controller = GameSessionControllerState(
                core = GameSessionCoreState(
                    gameState = gameState,
                    isGameEnded = false,
                    analysisState = GameSessionAnalysisState.empty(gameState, candidateText = "analysis"),
                    scoreState = GameSessionScoreState.reset(
                        scoreText = "score",
                        scoreSnapshots = listOf(localScoreSnapshot(gameState)),
                        endgameLog = "endgame",
                    ),
                    runtimeState = GameSessionRuntimeState(
                        playLevel = PlayLevelSetting(),
                        engineProfile = EngineProfile(name = "Test"),
                        analysisPreset = AnalysisPreset.Lite,
                        sessionGeneration = generation,
                    ),
                    moveReviewState = GameSessionMoveReviewState.reset(moveReviewText = "review", lastMoveText = "None"),
                    engineMessage = "engine",
                ),
                settings = GameSessionSettingsState(
                    playerSetup = PlayerSetup(),
                    autoPlayDelaySetting = AutoPlayDelaySetting.None,
                    searchTimeSettings = SearchTimeSettings(),
                    topMovesEnabled = true,
                    boardSize = BoardSize.Nine,
                ),
                benchmark = EngineBenchmarkUiState(benchmarkText = "bench"),
                savedSession = SavedSessionUiState(),
                autoAiTurn = AutoAiTurnUiState(timedOut = timedOut, resignationOffer = resignationOffer),
                positionCacheOptimization = PositionAnalysisCacheOptimizationUiState(),
            )
            return GoCoachScreenStateAssembler.assemble(
                GoCoachScreenStateAssembler.Input(
                    controller = controller,
                    uxOptions = KaTrainUxOptions(),
                    paidDisplays = Unlocked,
                    engineRuntime = GoCoachScreenStateAssembler.EngineRuntime(
                        name = "KataGo",
                        diagnostic = "ready",
                        isReady = true,
                        isBusy = false,
                        isBlockingBusy = false,
                        hasCompletedStartup = true,
                    ),
                    displayRuntime = GoCoachScreenStateAssembler.DisplayRuntime(
                        analysisCacheStats = "entries=0",
                        isScoreGraphExpanded = false,
                        turnTimeText = "",
                    ),
                ),
            )
        }
        val mark = AutoAiTurnTimeout(sessionGeneration = 7L, moveCount = 0)

        assertTrue(screenFor(generation = 7L, timedOut = mark).isAwaitingEngineTimeoutChoice)
        assertFalse("세대가 오르면 저절로 풀린다", screenFor(generation = 8L, timedOut = mark).isAwaitingEngineTimeoutChoice)
        assertFalse(screenFor(generation = 7L, timedOut = null).isAwaitingEngineTimeoutChoice)
        assertFalse(
            "수순 길이가 다르면(다른 국면) 기다리지 않는다",
            screenFor(generation = 7L, timedOut = mark.copy(moveCount = 1)).isAwaitingEngineTimeoutChoice,
        )

        // AI의 기권 제안(backlog #213)도 같은 표시 방식이다 — 제안이 선 국면에서만 팝업이 답을 기다린다. 둘은 서로 섞이지 않는다.
        assertTrue(screenFor(generation = 7L, timedOut = null, resignationOffer = mark).isAwaitingAiResignationChoice)
        assertFalse(screenFor(generation = 7L, timedOut = null, resignationOffer = mark).isAwaitingEngineTimeoutChoice)
        assertFalse(screenFor(generation = 7L, timedOut = mark).isAwaitingAiResignationChoice)
        assertFalse("세대가 오르면 저절로 풀린다", screenFor(generation = 8L, timedOut = null, resignationOffer = mark).isAwaitingAiResignationChoice)
        assertFalse(
            "수순 길이가 다르면(다른 국면) 기다리지 않는다",
            screenFor(generation = 7L, timedOut = null, resignationOffer = mark.copy(moveCount = 2)).isAwaitingAiResignationChoice,
        )
    }

    /**
     * **다음 대국의 조건은 설정에서, 지금 판의 조건은 `gameState`에서** 화면 상태까지 그대로 간다(refactor backlog #94).
     * 이어한 판(13줄·2점·6.5)을 둔 채 설정이 19줄·3점·0.5인 섞인 입력으로, 두 번의 전달(`buildGameScreenStateInput` →
     * `buildGameScreenState`)에서 한 칸이라도 지금 판 쪽을 집거나 빠뜨리면 빨개진다(#36의 모양).
     */
    @Test
    fun theNextGamesSetupComesFromTheSettingsAndTheLiveGameStaysTheLiveGame() {
        val resumed = GameState.withHandicap(BoardSize.Thirteen, Ruleset.Japanese, handicapCount = 2, komi = 6.5)
        val controller = GameSessionControllerState(
            core = GameSessionCoreState(
                gameState = resumed,
                isGameEnded = true,
                analysisState = GameSessionAnalysisState.empty(resumed),
                scoreState = GameSessionScoreState.reset(scoreText = "score", scoreSnapshots = emptyList(), endgameLog = "endgame"),
                runtimeState = GameSessionRuntimeState(PlayLevelSetting(), EngineProfile(), AnalysisPreset.Lite),
                moveReviewState = GameSessionMoveReviewState.reset(moveReviewText = "review", lastMoveText = "None"),
                engineMessage = "engine",
            ),
            settings = GameSessionSettingsState(
                playerSetup = PlayerSetup(),
                autoPlayDelaySetting = AutoPlayDelaySetting.Default,
                searchTimeSettings = SearchTimeSettings(),
                topMovesEnabled = false,
                boardSize = BoardSize.Nineteen,
                handicapCount = 3,
                komi = 0.5,
                ruleset = Ruleset.Chinese,
            ),
            benchmark = EngineBenchmarkUiState(benchmarkText = "bench"),
            savedSession = SavedSessionUiState(),
            autoAiTurn = AutoAiTurnUiState(),
            positionCacheOptimization = PositionAnalysisCacheOptimizationUiState(),
        )

        val screenState = buildGameScreenState(
            buildGameScreenStateInput(
                controller = controller,
                uxOptions = KaTrainUxOptions(),
                paidDisplays = Unlocked,
                engineName = "KataGo",
                engineDiagnostic = "ready",
                isEngineReady = true,
                isEngineBusy = false,
                isEngineBlockingBusy = false,
                analysisCacheStats = "entries=0",
                isScoreGraphExpanded = false,
                turnTimeText = "",
                hasCompletedEngineStartup = true,
            ),
        )

        assertEquals("로비·설정 화면의 판 크기가 설정이 아니다(#94)", BoardSize.Nineteen, screenState.setupBoardSize)
        assertEquals("로비·설정 화면의 접바둑이 설정이 아니다", 3, screenState.handicapCount)
        assertEquals("로비·설정 화면의 덤이 설정이 아니다(#94)", 0.5, screenState.setupKomi, 0.0)
        assertEquals("로비·설정 화면의 룰이 설정이 아니다(#22)", Ruleset.Chinese, screenState.setupRuleset)
        assertEquals("대국 화면이 그리는 지금 판이 바뀌었다", resumed, screenState.gameState)
    }

    @Test
    fun goCoachScreenStateAssemblerBuildsScreenStateFromRuntimeSnapshots() {
        val gameState = GameState.empty(nextPlayer = StoneColor.White)
        val controller = GameSessionControllerState(
            core = GameSessionCoreState(
                gameState = gameState,
                isGameEnded = false,
                analysisState = GameSessionAnalysisState.empty(gameState, candidateText = "analysis"),
                scoreState = GameSessionScoreState.reset(
                    scoreText = "score",
                    scoreSnapshots = listOf(localScoreSnapshot(gameState)),
                    endgameLog = "endgame",
                ),
                runtimeState = GameSessionRuntimeState(
                    playLevel = PlayLevelSetting(level = 2),
                    engineProfile = EngineProfile(name = "Assembler"),
                    analysisPreset = AnalysisPreset.Lite,
                ),
                moveReviewState = GameSessionMoveReviewState.reset(
                    moveReviewText = "review",
                    lastMoveText = "White pass",
                ),
                engineMessage = "engine",
            ),
            settings = GameSessionSettingsState(
                playerSetup = PlayerSetup(),
                autoPlayDelaySetting = AutoPlayDelaySetting.Normal,
                searchTimeSettings = SearchTimeSettings(SearchTimeLimit.WithinOneSecond),
                topMovesEnabled = true,
                boardSize = BoardSize.Nine,
            ),
            benchmark = EngineBenchmarkUiState(benchmarkText = "bench"),
            savedSession = SavedSessionUiState(),
            autoAiTurn = AutoAiTurnUiState(),
            positionCacheOptimization = PositionAnalysisCacheOptimizationUiState(),
        )

        val screenState = GoCoachScreenStateAssembler.assemble(
            GoCoachScreenStateAssembler.Input(
                controller = controller,
                uxOptions = KaTrainUxOptions(showMoveNumbers = true),
                paidDisplays = Unlocked,
                engineRuntime = GoCoachScreenStateAssembler.EngineRuntime(
                    name = "KataGo",
                    diagnostic = "ready",
                    isReady = true,
                    isBusy = false,
                    isBlockingBusy = false,
                    hasCompletedStartup = true,
                ),
                displayRuntime = GoCoachScreenStateAssembler.DisplayRuntime(
                    analysisCacheStats = "entries=1",
                    isScoreGraphExpanded = true,
                    turnTimeText = "Time B 0.0s / W 0.0s",
                ),
            ),
        )

        assertEquals(gameState, screenState.gameState)
        assertEquals("KataGo", screenState.engine.name)
        assertEquals("ready", screenState.engine.diagnostic)
        assertEquals("entries=1", screenState.analysis.cacheStats)
        assertEquals("score", screenState.score.text)
        assertTrue(screenState.score.isGraphExpanded)
        assertTrue(screenState.uxOptions.showMoveNumbers)
        assertEquals("Time B 0.0s / W 0.0s", screenState.turnTimeText)
    }

    private fun defaultInput(
        gameState: GameState = GameState.empty(),
        pendingSavedSession: SavedGameSnapshot? = null,
        shouldShowResumePrompt: Boolean = false,
        hasCompletedEngineStartup: Boolean = true,
        isEngineBusy: Boolean = false,
        isEngineBlockingBusy: Boolean = false,
        topMovesEnabled: Boolean = false,
        isGameEnded: Boolean = false,
        showOwnershipOverlay: Boolean = true,
        playerSetup: PlayerSetup = PlayerSetup(),
        paidDisplays: PaidDisplays = Unlocked,
    ): GameScreenStateInput =
        GameScreenStateInput(
            gameState = gameState,
            matchMode = MatchMode.HumanVsAi,
            playerSetup = playerSetup,
            autoPlayDelaySetting = AutoPlayDelaySetting.Default,
            searchTimeSettings = SearchTimeSettings(),
            playLevel = PlayLevelSetting(),
            matchSeats = PlayerSetup().seatSnapshot(
                nextPlayer = gameState.nextPlayer,
                isEngineReady = true,
                isEngineBlockingBusy = isEngineBlockingBusy,
            ),
            uxOptions = KaTrainUxOptions(showOwnershipOverlay = showOwnershipOverlay),
            paidDisplays = paidDisplays,
            engineName = "KataGo",
            engineDiagnostic = "ready",
            engineProfile = EngineProfile(),
            isEngineReady = true,
            isEngineBusy = isEngineBusy,
            engineMessage = "ready",
            analysisPreset = AnalysisPreset.Lite,
            analysisCacheStats = "entries=0, hits=0, misses=0",
            topMovesEnabled = topMovesEnabled,
            candidateMoves = emptyList(),
            moveReviews = emptyList(),
            scoreText = "No score estimate yet.",
            scoreEstimate = null,
            scoreSnapshots = emptyList(),
            isScoreGraphExpanded = false,
            turnTimeText = "Time B 1.2s / W 0.0s",
            pendingSavedSession = pendingSavedSession,
            shouldShowResumePrompt = shouldShowResumePrompt,
            cacheOptimizationPrompt = null,
            hasCompletedEngineStartup = hasCompletedEngineStartup,
            isGameEnded = isGameEnded,
            endgameLog = "No endgame result recorded.",
            setupBoardSize = gameState.boardSize,
            setupKomi = gameState.komi,
            setupRuleset = gameState.ruleset,
            isEngineBlockingBusy = isEngineBlockingBusy,
        )

    private companion object {
        val Unlocked = PaidDisplays(eval = true, topMoves = true, moveReview = true)
    }
}
