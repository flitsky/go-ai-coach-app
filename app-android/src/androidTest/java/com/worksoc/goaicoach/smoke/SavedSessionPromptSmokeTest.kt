package com.worksoc.goaicoach.smoke

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.worksoc.goaicoach.application.diagnostic.NoopDiagnosticEventLog
import com.worksoc.goaicoach.application.engine.EngineStartupResult
import com.worksoc.goaicoach.application.savedgame.SavedGameSnapshot
import com.worksoc.goaicoach.engine.EngineIdentity
import com.worksoc.goaicoach.engine.SessionGenerationRelay
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.match.SeatController
import com.worksoc.goaicoach.match.SidePlayerSetup
import com.worksoc.goaicoach.persistence.GameSessionStore
import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.enginecontract.EngineMode
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.policy.PlayLevelSetting
import com.worksoc.goaicoach.testsupport.FakeEngineSessionClient
import com.worksoc.goaicoach.ui.foundation.TestTags
import com.worksoc.goaicoach.ui.home.twoLineCardTitle
import com.worksoc.goaicoach.ui.l10n.UiLanguage
import com.worksoc.goaicoach.ui.l10n.UiStrings
import com.worksoc.goaicoach.ui.l10n.backNavigationLabelFor
import com.worksoc.goaicoach.ui.shell.GoCoachApp
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M-04 smoke coverage: the saved-session-prompt flow. Seeds a resumable
 * [SavedGameSnapshot] into the real [GameSessionStore] (SharedPreferences)
 * before composing, then verifies the breathing "이어하기" pill appears on
 * Home, tapping it shows the resume dialog (`ResumeSavedSessionDialog`), and
 * confirming resume navigates into the board with the saved move already
 * applied -- not just that some board appears, but that the *restored* state
 * (one pre-existing move, no taps needed) is what's shown.
 *
 * Both seats are Human so no AI turn is ever scheduled after resume --
 * [FakeNeverReadyEngineSessionClient] never reaches engine-ready, and an AI
 * seat would otherwise need that (same constraint [NewGameBoardTapSmokeTest]
 * documents for board-tap input).
 */
@RunWith(AndroidJUnit4::class)
class SavedSessionPromptSmokeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = UiStrings.forLanguage(UiLanguage.Korean)

    /**
     * Same shared_prefs wipe as the other smoke tests, but this one then
     * seeds a resumable snapshot right back in -- the whole point of this
     * test is to start from a state where one exists.
     */
    @Before
    fun seedResumableSavedSession() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        resetToFreshInstallState()

        val gameState = GameState.empty(boardSize = BoardSize.Nine)
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
        val snapshot = SavedGameSnapshot(
            gameState = gameState,
            playerSetup = PlayerSetup(
                black = SidePlayerSetup(controller = SeatController.Human),
                white = SidePlayerSetup(controller = SeatController.Human),
            ),
            playLevel = PlayLevelSetting(),
            topMovesEnabled = false,
            savedAtMillis = System.currentTimeMillis(),
        )
        GameSessionStore(context).save(snapshot)
    }

    @Test
    fun resumePromptAppearsAndRestoresSavedGameOnConfirm() {
        setApp()

        composeRule.onNodeWithText("▶ " + strings.resumeTitle).performClick()
        composeRule.onNodeWithText(strings.resumeTitle).assertIsDisplayed()

        composeRule.onNodeWithText(strings.yes).performClick()

        composeRule.onNodeWithTag(TestTags.GoBoard).assertIsDisplayed()
        composeRule.onNodeWithText("${strings.moveCountPrefix} 1${strings.moveCountSuffix}")
            .assertIsDisplayed()
    }

    /**
     * 엔진이 **켜지는 중**에 누른 「이어하기」도 저장된 판을 연다 — 예전엔 복원이 거절됐는데 빈 대국 화면이 열리고 저장된 판이 지워졌다.
     */
    @Test
    fun resumingWhileTheEngineIsStillStartingOpensAndKeepsTheSavedGame() {
        setApp(engineClient = FakeStillStartingEngineSessionClient())

        composeRule.onNodeWithText("▶ " + strings.resumeTitle).performClick()
        composeRule.onNodeWithText(strings.yes).performClick()

        composeRule.onNodeWithTag(TestTags.GoBoard).assertIsDisplayed()
        composeRule.onNodeWithText("${strings.moveCountPrefix} 1${strings.moveCountSuffix}")
            .assertIsDisplayed()
        composeRule.waitForIdle()
        assertNotNull("엔진이 켜지는 중에 이어했을 뿐인데 저장된 판이 지워졌다", savedSnapshot())
    }

    /** QA-02(2026-11-22) — 이어하기 창을 닫는 것(「아니요」 · 뒤로 · 바깥)은 저장된 판을 지우지 않는다. 예전엔 셋 다 `sessionStore.clear()`였다. */
    @Test
    fun closingResumeDialogKeepsSavedGame() {
        setApp()

        composeRule.onNodeWithText("▶ " + strings.resumeTitle).performClick()
        composeRule.onNodeWithText(strings.no).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("▶ " + strings.resumeTitle).assertIsDisplayed()
        assertNotNull("이어하기 창을 닫았을 뿐인데 저장된 판이 지워졌다", savedSnapshot())
    }

    /**
     * QA-03(2026-11-22) — 덮어쓰기 경고는 「새 대국을 **시작하면**」이라 말한다. 확인하고 로비에 들어갔다 물러나면 판은 그대로다
     * (지우는 건 로비의 「대국 시작하기」 — 사용자 2026-11-23, 10-24의 「확인 즉시 지움」을 되돌렸다).
     */
    @Test
    fun backingOutOfLobbyAfterOverwriteWarningKeepsSavedGame() {
        setApp()

        // 홈 카드는 이름을 두 줄로 접어 그린다(「일반\n대국」, #288) — 「일반 대국」 그대로는 왼쪽 페이지의 전적 라벨만 잡힌다.
        composeRule.onNodeWithText(twoLineCardTitle(strings.startMatch)).performClick()
        composeRule.onNodeWithText(strings.overwriteWarningTitle).assertIsDisplayed()
        composeRule.onNodeWithText(strings.confirm).performClick()
        composeRule.onNodeWithText(strings.matchSetup).assertIsDisplayed()

        // 로비의 ← 는 「닫기」가 아니라 「뒤로」라 읽힌다(QA-22, 2026-11-23).
        composeRule.onNodeWithContentDescription(backNavigationLabelFor(strings.language)).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("▶ " + strings.resumeTitle).assertIsDisplayed()
        assertNotNull("로비에서 물러났을 뿐인데 저장된 판이 지워졌다", savedSnapshot())
    }

    private fun savedSnapshot(): SavedGameSnapshot? =
        GameSessionStore(InstrumentationRegistry.getInstrumentation().targetContext).load()

    private fun setApp(engineClient: FakeEngineSessionClient = FakeNeverReadyEngineSessionClient()) {
        composeRule.setContent {
            GoCoachApp(
                engineClient = engineClient,
                // ⚠️ 이 화면이 쓰는 엔진은 **가짜**다 — 진단 리포트가 로컬 프로세스를 사칭하지
                // 않도록 스텁이라고 명시한다(`EngineModels.kt`의 `EngineMode` 머리말 참고).
                engineIdentity = {
                    EngineIdentity(mode = EngineMode.Stub, name = "Fake Engine", diagnostic = "smoke-test")
                },
                diagnosticEventLog = NoopDiagnosticEventLog,
                sessionGenerationRelay = SessionGenerationRelay(),
            )
        }
    }
}

/**
 * 같은 이유로 **끝내 준비되지 않는** 가짜 엔진 — 사유는 [NewGameBoardTapSmokeTest]의 같은 자리에 있다.
 * 이어받기 뒤 AI 차례가 절대 잡히지 않아야 이 테스트가 재는 것이 복원된 국면 하나로 고정된다.
 */
private class FakeNeverReadyEngineSessionClient : FakeEngineSessionClient() {
    override suspend fun startSession(profile: EngineProfile, state: GameState): EngineStartupResult =
        error("fake engine unavailable in smoke test")
}

/** 끝까지 **켜지는 중**인 가짜 엔진 — 실패도 준비도 아니라, 바쁜 채로 머문다. */
private class FakeStillStartingEngineSessionClient : FakeEngineSessionClient() {
    override suspend fun startSession(profile: EngineProfile, state: GameState): EngineStartupResult =
        awaitCancellation()
}
