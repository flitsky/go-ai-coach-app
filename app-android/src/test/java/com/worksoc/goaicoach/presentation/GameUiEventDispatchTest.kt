package com.worksoc.goaicoach.presentation

import com.worksoc.goaicoach.application.premium.state.FeatureId
import com.worksoc.goaicoach.application.premium.state.PaidFeatureRequest
import com.worksoc.goaicoach.application.savedgame.SavedGameSnapshot
import com.worksoc.goaicoach.match.AutoPlayDelaySetting
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.policy.PlayLevelSetting
import com.worksoc.goaicoach.shared.policy.SearchTimeLimit
import com.worksoc.goaicoach.shared.policy.SearchTimeSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameUiEventDispatchTest {
    /** 「추천 수」 단추와 「매 수 추천」 스위치는 같은 핸들러로 가되 **무엇이 켰는지**를 싣는다 — 스위치만 지금 못 물어보는 때에도 켜진 채 남는다. */
    @Test
    fun dispatchToggleTopMovesCallsShowOrHideFromCurrentState() {
        val calls = mutableListOf<String>()
        var enabled = false
        val handlers = gameUiEventHandlers(
            isTopMovesEnabled = { enabled },
            showTopMoves = { everyMove ->
                calls += if (everyMove) "show every move" else "show"
                enabled = true
            },
            hideTopMoves = {
                calls += "hide"
                enabled = false
            },
        )

        dispatchGameUiEvent(GameUiEvent.ToggleTopMoves, handlers)
        dispatchGameUiEvent(GameUiEvent.ToggleTopMoves, handlers)
        dispatchGameUiEvent(GameUiEvent.ChangeEveryMoveDisplay(EveryMoveDisplay.TopMoves, enabled = true), handlers)

        assertEquals(listOf("show", "hide", "show every move"), calls)
    }

    /** 「엔진 응답 지연」 팝업의 두 버튼(refactor backlog #74) — 각자 자기 핸들러로만 간다. */
    @Test
    fun dispatchEngineStuckChoicesReachTheirOwnHandlers() {
        val calls = mutableListOf<String>()
        val handlers = gameUiEventHandlers(
            forceResetEngine = { calls += "restart" },
            retryTimedOutAiTurn = { calls += "retry" },
        )

        dispatchGameUiEvent(GameUiEvent.RetryTimedOutAiTurn, handlers)
        dispatchGameUiEvent(GameUiEvent.ForceResetEngine, handlers)

        assertEquals(listOf("retry", "restart"), calls)
    }

    /** 「상대가 기권을 제안합니다」 팝업의 두 버튼(backlog #213) — 고른 답이 그대로 간다. */
    @Test
    fun dispatchAiResignationAnswersCarryTheChoice() {
        val answers = mutableListOf<Boolean>()
        val handlers = gameUiEventHandlers(answerAiResignation = { accepted -> answers += accepted })

        dispatchGameUiEvent(GameUiEvent.AnswerAiResignation(accepted = true), handlers)
        dispatchGameUiEvent(GameUiEvent.AnswerAiResignation(accepted = false), handlers)

        assertEquals(listOf(true, false), answers)
    }

    /** 첫 판 안내를 넘길 때 지금 차례의 시계를 새로 연다(QA-21, 2026-11-23) — 자기 핸들러로만 간다. */
    @Test
    fun dispatchRestartTurnClockRoutesToHandler() {
        val calls = mutableListOf<String>()
        val handlers = gameUiEventHandlers(restartTurnClock = { calls += "restartClock" })

        dispatchGameUiEvent(GameUiEvent.RestartTurnClock, handlers)

        assertEquals(listOf("restartClock"), calls)
    }

    @Test
    fun dispatchPlayAtAndPassSubmitMoveForCurrentPlayer() {
        val submitted = mutableListOf<Move>()
        val coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine)
        val handlers = gameUiEventHandlers(
            currentPlayer = { StoneColor.White },
            submitMove = { move -> submitted += move },
        )

        dispatchGameUiEvent(GameUiEvent.PlayAt(coordinate), handlers)
        dispatchGameUiEvent(GameUiEvent.Pass, handlers)

        assertEquals(
            listOf(
                Move.Play(StoneColor.White, coordinate),
                Move.Pass(StoneColor.White),
            ),
            submitted,
        )
    }

    @Test
    fun dispatchResignRoutesToResignHandler() {
        val calls = mutableListOf<String>()
        val handlers = gameUiEventHandlers(
            resignCurrentGame = { calls += "resign" },
        )

        dispatchGameUiEvent(GameUiEvent.ResignCurrentGame, handlers)

        assertEquals(listOf("resign"), calls)
    }

    @Test
    fun dispatchResumeAndDismissRouteToResumePromptHandlers() {
        val calls = mutableListOf<String>()
        val snapshot = SavedGameSnapshot(
            gameState = GameState.empty().play(Move.Pass(StoneColor.Black)),
            playerSetup = PlayerSetup(),
            playLevel = PlayLevelSetting(),
            topMovesEnabled = true,
            savedAtMillis = 123L,
        )
        val handlers = gameUiEventHandlers(
            dismissResumePrompt = { calls += "dismiss" },
            restoreSavedSession = { restored ->
                calls += "restore:${restored.savedAtMillis}"
            },
        )

        dispatchGameUiEvent(GameUiEvent.DismissResumePrompt, handlers)
        dispatchGameUiEvent(GameUiEvent.ResumeSavedSession(snapshot), handlers)

        assertEquals(listOf("dismiss", "restore:123"), calls)
    }

    @Test
    fun dispatchChangeAutoPlayDelayRoutesToHandler() {
        var selected = AutoPlayDelaySetting.Default
        val handlers = gameUiEventHandlers(
            changeAutoPlayDelay = { setting -> selected = setting },
        )

        dispatchGameUiEvent(GameUiEvent.ChangeAutoPlayDelay(AutoPlayDelaySetting.Slow), handlers)

        assertEquals(AutoPlayDelaySetting.Slow, selected)
    }

    @Test
    fun dispatchChangeSearchTimeSettingsRoutesToHandler() {
        var selected = SearchTimeSettings()
        val next = SearchTimeSettings(SearchTimeLimit.WithinThreeSeconds)
        val handlers = gameUiEventHandlers(
            changeSearchTimeSettings = { settings -> selected = settings },
        )

        dispatchGameUiEvent(GameUiEvent.ChangeSearchTimeSettings(next), handlers)

        assertEquals(next, selected)
    }

    @Test
    fun manualBenchmarkMenuEventRoutesToHandler() {
        val calls = mutableListOf<String>()
        val handlers = gameUiEventHandlers(
            showEngineBenchmark = { calls += "benchmark" },
        )

        assertTrue(calls.isEmpty())
        dispatchGameUiEvent(GameUiEvent.ShowEngineBenchmark, handlers)

        assertEquals(listOf("benchmark"), calls)
    }

    @Test
    fun dispatchToggleEvalWithGradientRoutesToHandler() {
        val calls = mutableListOf<String>()
        val handlers = gameUiEventHandlers(
            toggleEvalWithGradient = { calls += "evalWithGradient" },
        )

        dispatchGameUiEvent(GameUiEvent.ToggleEvalWithGradient, handlers)

        assertEquals(listOf("evalWithGradient"), calls)
    }

    @Test
    fun dispatchChangeBoardSizeRoutesToHandler() {
        var selected = BoardSize.Nine
        val handlers = gameUiEventHandlers(
            changeBoardSize = { boardSize -> selected = boardSize },
        )

        dispatchGameUiEvent(GameUiEvent.ChangeBoardSize(BoardSize.Thirteen), handlers)

        assertEquals(BoardSize.Thirteen, selected)
    }

    /**
     * 로비(`GameSetupLobby`)와 설정 화면(`SettingsScreen`)의 접바둑 드롭다운은 둘 다 이 이벤트를 낸다 —
     * 그것이 `GameSettingsController.changeHandicapCount` 한 곳에 닿아야 덤 자동 전환(refactor backlog #93)이
     * 두 화면을 함께 덮는다.
     */
    @Test
    fun dispatchChangeHandicapCountRoutesToHandler() {
        var selected = 0
        val handlers = gameUiEventHandlers(
            changeHandicapCount = { count -> selected = count },
        )

        dispatchGameUiEvent(GameUiEvent.ChangeHandicapCount(3), handlers)

        assertEquals(3, selected)
    }

    /**
     * 백로그 #313 — 유료 기능의 이벤트는 **문을 지나야만** 실행된다. 문이 받지 않으면 화면이 무엇을 보내든 아무 일도 없다.
     * 어느 이벤트가 어느 요청이 되는지도 여기서 고정한다 — 「매 수마다」 스위치가 단추로 읽히면 1회권을 먹는다.
     */
    @Test
    fun paidEventsRunOnlyThroughTheGate() {
        val ran = mutableListOf<String>()
        val asked = mutableListOf<PaidFeatureRequest>()
        var isGateOpen = false
        val handlers = gameUiEventHandlers(
            runPaidFeature = { request, action -> asked += request; if (isGateOpen) action() },
            toggleEvalWithGradient = { ran += "eval" },
            showTopMoves = { ran += "showTopMoves" },
            hideTopMoves = { ran += "hideTopMoves" },
            undoLastTurn = { ran += "undo" },
            updateUxOptions = { ran += "options" },
        )
        val events = listOf(
            GameUiEvent.ToggleEvalWithGradient to PaidFeatureRequest.ThisMove(FeatureId.Eval),
            GameUiEvent.ToggleTopMoves to PaidFeatureRequest.ThisMove(FeatureId.TopMoves),
            GameUiEvent.UndoLastTurn to PaidFeatureRequest.UndoOnce,
            GameUiEvent.ChangeEveryMoveDisplay(EveryMoveDisplay.Eval, enabled = true) to PaidFeatureRequest.EveryMove(FeatureId.Eval, turningOn = true),
            GameUiEvent.ChangeEveryMoveDisplay(EveryMoveDisplay.TopMoves, enabled = false) to PaidFeatureRequest.EveryMove(FeatureId.TopMoves, turningOn = false),
            GameUiEvent.ChangeEveryMoveDisplay(EveryMoveDisplay.MoveReview, enabled = true) to PaidFeatureRequest.EveryMove(FeatureId.MoveReview, turningOn = true),
        )

        events.forEach { (event, _) -> dispatchGameUiEvent(event, handlers) }
        assertEquals("문이 닫혔는데 유료 기능이 실행됐다.", emptyList<String>(), ran)
        assertEquals(events.map { it.second }, asked)

        isGateOpen = true
        events.forEach { (event, _) -> dispatchGameUiEvent(event, handlers) }
        assertEquals(listOf("eval", "showTopMoves", "undo", "options", "hideTopMoves", "options"), ran)
    }

    /** 표시 설정 이벤트로는 유료 표시 둘을 켤 수 없다(#313) — 나머지 설정은 보낸 대로 바뀐다. */
    @Test
    fun changingTheFreeOptionsNeverTurnsAPaidDisplayOn() {
        var options = KaTrainUxOptions()
        val handlers = gameUiEventHandlers(
            runPaidFeature = { _, _ -> },
            updateUxOptions = { change -> options = change(options) },
        )

        dispatchGameUiEvent(
            GameUiEvent.ChangeUxOptions(KaTrainUxOptions(showCoordinates = true, showOwnershipOverlay = true, showMoveReview = true)),
            handlers,
        )

        assertEquals(KaTrainUxOptions(showCoordinates = true), options)
    }
}
