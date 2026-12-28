package com.worksoc.goaicoach.ui

import com.worksoc.goaicoach.architecture.RepoPaths
import com.worksoc.goaicoach.architecture.readContractSource
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.ui.play.LeaveGameStep
import com.worksoc.goaicoach.ui.play.resignCurrentGameIfAllowed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 뒤로가기 기권이 대국 기록에 남는지를 **순서로** 못박는 소스 계약(백로그 #96).
 *
 * ⚠️ **이 결함은 순수 함수 테스트로 잡히지 않는다.** `runGameHistoryAppendIfCompleted`의 기권
 * 테스트(`resignationIsRecordedRegardlessOfFinalScoreJudgement`)는 **버그가 살아 있는 동안에도
 * 통과했다** — 함수는 옳았고 깨진 것은 **호출 순서**였다. 그래서 그물을 소스에 친다.
 */
class GameExitRecordingContractTest {

    private val shell = codeOnly(RepoPaths.uiFile("GoCoachApp.kt").readContractSource())

    /**
     * ⚠️ **기록이 `refreshNewGamePreview()`보다 앞서야 한다.**
     *
     * `refreshNewGamePreview()`는 `applyGameSetupPreview`로 **새 미리보기 판을 적용**한다 —
     * 즉 `gameState.moves`가 통째로 갈린다. 화면의 효과가 아직 기록하지 못한 끝난 판에서 나가면
     * 이 호출이 마지막 기회인데, 순서가 뒤집히면 기록 함수가 볼 때 `Move.Resign`이 이미 사라지고 없다.
     *
     * ⚠️ 순서를 되돌려도 **다른 테스트는 전부 초록**이다. 이 단언 하나가 유일한 그물이다.
     */
    @Test
    fun theFinishedGameIsRecordedBeforeTheBoardIsRebuilt() {
        val record = shell.indexOf("recordFinishedGameOnExit(")
        val refresh = shell.indexOf("refreshNewGamePreview()")
        assertTrue("나가는 길목의 기록 호출을 찾지 못했다(#96).", record >= 0)
        assertTrue("`refreshNewGamePreview()` 호출을 찾지 못했다 — 이 계약의 전제가 무너졌다.", refresh >= 0)
        assertTrue(
            "끝난 대국을 기록하기 전에 판을 갈아엎는다 — 뒤로가기 기권이 대국 기록에 남지 않는다(#96). " +
                "`recordFinishedGameOnExit(...)`를 `refreshNewGamePreview()` **앞으로** 옮길 것.",
            record < refresh,
        )
    }

    /**
     * ⚠️ **기록은 `exitToHome` 안에 있어야 한다 — 기권 확인 버튼 안이 아니라.**
     * 나가는 길목은 하나가 아니다(뒤로가기·로비 뒤로가기·기권 확인). 특정 버튼에만 붙이면
     * 나머지 경로가 같은 방식으로 조용히 샌다.
     */
    @Test
    fun theRecordingSitsOnTheSharedExitPathNotOneButton() {
        val exitBlock = shell.substringAfter("exitToHome = {").substringBefore("}")
        assertTrue(
            "기록이 `exitToHome` 블록 안에 없다 — 나가는 경로가 여럿이라 한 버튼에만 붙이면 샌다(#96).",
            exitBlock.contains("recordFinishedGameOnExit("),
        )
    }

    /**
     * **대국 중의 뒤로 가기는 대국 화면의 「기권」 버튼과 같은 일을 한다**(사용자 2026-10-07) — 판이 그 자리에서 끝난다.
     * 기권 확인 뒤에 무조건 나가 버리면, 연패로 기력이 내려간 것을 알리는 팝업을 볼 자리가 없다(폰에서 그렇게 지나갔다).
     * 나가는 것은 **기권이 들어가지 않았을 때**(AI끼리 두는 판)의 폴백뿐이다.
     */
    @Test
    fun aBackKeyResignationEndsTheGameInPlaceInsteadOfLeaving() {
        val confirm = shell.substringAfter("if (showResignConfirmFromBack)").substringBefore("dismissButton")
        assertTrue("뒤로 가기 기권 확인이 기권을 보내지 않는다.", confirm.contains("dispatch(GameUiEvent.ResignCurrentGame)"))
        assertTrue(
            "뒤로 가기 기권이 판을 끝낸 뒤에도 무조건 메인으로 나간다 — 기권 버튼과 동작이 갈리고 기력 변동 팝업을 못 본다.",
            confirm.contains("if (!isGameEnded) exitToHome()") && confirm.lines().none { it.trim() == "exitToHome()" },
        )
    }

    /** 누가 던지는지는 컨트롤러가 정한다(#319) — 셸이 「둘 차례인 색」으로 기권을 만들면 AI 차례의 기권이 거절되어 판이 기록 없이 사라진다. */
    @Test
    fun theShellLetsTheControllerDecideWhoResigns() {
        assertTrue(
            "셸의 기권 처리가 `HumanMoveController.resign`을 거치지 않는다 — AI가 생각하는 중의 기권이 기록되지 않는다(#319).",
            shell.contains("resignCurrentGameIfAllowed(isGameEnded, controllers.humanMoveController::resign)"),
        )
    }

    /** 거절된 기권이 판을 끝내면 안 된다 — 결과 없는 끝난 판에 갇히고, 저장된 판이 기록 없이 지워진다. */
    @Test
    fun aRefusedResignationDoesNotEndTheGame() {
        var ended = 0
        resignCurrentGameIfAllowed(isGameEnded = false, resign = { false }) { ended++ }
        assertEquals(0, ended)

        resignCurrentGameIfAllowed(isGameEnded = false, resign = { true }) { ended++ }
        assertEquals(1, ended)
    }

    /** 둘 다 통과한 판을 계가하는 중에는 나가지 않고 결과를 기다린다 — 기권을 받으면 다 둔 판이 패로 적히고, 나가면 그 판이 사라진다(#316). */
    @Test
    fun leavingWaitsForTheScoreWhileItIsBeingCounted() {
        val playing = GameState.empty().play(Move.Pass(StoneColor.Black))
        val bothPassed = playing.play(Move.Pass(StoneColor.White))
        fun leaveGameStepFor(isGameEnded: Boolean, state: GameState, isEngineBlockingBusy: Boolean, untouched: Boolean = false) =
            com.worksoc.goaicoach.ui.play.leaveGameStepFor(isGameEnded, state, isEngineBlockingBusy, isUntouchedContinuation = untouched)

        assertEquals(LeaveGameStep.AskToResign, leaveGameStepFor(isGameEnded = false, playing, isEngineBlockingBusy = true))
        // 다시보기에서 이어 두기만 한 판은 기록할 것이 없어 묻지 않고 나간다(#320).
        assertEquals(LeaveGameStep.Leave, leaveGameStepFor(isGameEnded = false, playing, isEngineBlockingBusy = true, untouched = true))
        assertEquals(LeaveGameStep.WaitForScore, leaveGameStepFor(isGameEnded = false, bothPassed, isEngineBlockingBusy = true))
        // 계가가 결과 없이 멎었으면 갇히지 않게 예전처럼 묻는다.
        assertEquals(LeaveGameStep.AskToResign, leaveGameStepFor(isGameEnded = false, bothPassed, isEngineBlockingBusy = false))
        assertEquals(LeaveGameStep.Leave, leaveGameStepFor(isGameEnded = true, bothPassed, isEngineBlockingBusy = false))
    }

    /** 주석을 걷어낸 코드만 남긴다 — 처방이 KDoc에도 적혀 있어 걷어내지 않으면 거짓 통과한다. */
    /**
     * 승급 대국의 결과 창에서 바로 복기로 가 일반 대국으로 이어 둘 수 있다(#320). ① 판을 되살리면 판 크기·접바둑·덤을 그 판에 맞춘다 —
     * 안 그러면 승급 대국의 것이 다음 대국 설정으로 저장된다 ② 답하지 않은 승급 창은 승급 대국의 화면에만 뜬다.
     */
    @Test
    fun aContinuedRankMatchLeavesNothingOfTheRankMatchBehind() {
        val restore = shell.substringAfter("savedSessionController.restore(snap)").substringBefore("ScreenDestination.InGame")
        assertTrue(restore.contains("settingsState = settingsState.withBoardOfRestoredGame(snap, preferencesStore.load())"))
        val content = codeOnly(RepoPaths.uiFile("GoCoachContent.kt").readContractSource())
        assertTrue(content.contains("screenState.playerSetup.isRankMeasure()) RankMeasureChangeDialog("))
    }

    private fun codeOnly(source: String): String = source
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines()
        .joinToString("\n") { it.substringBefore("//") }
}
