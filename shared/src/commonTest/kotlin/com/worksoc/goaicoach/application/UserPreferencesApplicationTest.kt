package com.worksoc.goaicoach.application

import com.worksoc.goaicoach.application.preferences.*
import com.worksoc.goaicoach.application.session.*
import com.worksoc.goaicoach.match.AutoPlayDelaySetting
import com.worksoc.goaicoach.match.HumanGameType
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.match.SeatController
import com.worksoc.goaicoach.match.SidePlayerSetup
import com.worksoc.goaicoach.match.asRegularGame
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.policy.KgsRank
import com.worksoc.goaicoach.shared.policy.PlayLevelGroup
import com.worksoc.goaicoach.shared.policy.PlayLevelSetting
import com.worksoc.goaicoach.shared.policy.SearchTimeLimit
import com.worksoc.goaicoach.shared.policy.SearchTimeSettings
import com.worksoc.goaicoach.shared.policy.toPlayLevelSetting
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UserPreferencesApplicationTest {
    @Test
    fun buildsInitialGameAndRuntimeFromSavedPreferences() {
        val setup = PlayerSetup(
            black = SidePlayerSetup(controller = SeatController.Human),
            white = SidePlayerSetup(
                controller = SeatController.Ai,
                playLevel = PlayLevelSetting(PlayLevelGroup.Beginner, level = 3),
            ),
        )
        val preferences = UserPreferencesSnapshot(
            playerSetup = setup,
            ruleset = Ruleset.Chinese,
            topMovesEnabled = false,
            autoPlayDelayMillis = AutoPlayDelaySetting.Study.millis,
            searchTimeSettings = SearchTimeSettings(SearchTimeLimit.WithinFiveSeconds),
            boardSize = BoardSize.Nine,
        )

        val plan = buildInitialUserPreferencesPlan(
            preferences = preferences,
            defaultPlayLevel = PlayLevelSetting(),
            currentProfile = EngineProfile(),
        )

        assertEquals(Ruleset.Chinese, plan.gameState.ruleset)
        // preferences가 handicapCount를 명시하지 않아 기본값(호선 = 0)을 그대로 쓴다 —
        // 접바둑이 없으므로 첫 수는 Black이다(2026-08-31 백로그 #52로 기본값 5 → 0).
        assertEquals(StoneColor.Black, plan.gameState.nextPlayer)
        assertEquals(setup, plan.playerSetup)
        assertEquals(PlayLevelSetting(PlayLevelGroup.Beginner, level = 3), plan.runtime.playLevel)
        assertEquals(5_000L, plan.runtime.engineProfile.analysisLimit.timeMillis)
        assertEquals(false, plan.topMovesEnabled)
        assertEquals(AutoPlayDelaySetting.Study, plan.autoPlayDelaySetting)
        assertEquals(
            GameSettings(
                ruleset = Ruleset.Chinese,
                topMovesEnabled = false,
                autoPlayDelaySetting = AutoPlayDelaySetting.Study,
                searchTimeSettings = SearchTimeSettings(SearchTimeLimit.WithinFiveSeconds),
                boardSize = BoardSize.Nine,
                // UserPreferencesSnapshot 위에서 handicapCount를 명시하지 않았으므로
                // 기본값(호선 = 0)을 그대로 쓴다 — 판 크기를 따라가던 옛 기본값이 아니다(#52).
                handicapCount = 0,
            ),
            plan.settings,
        )
    }

    /**
     * 초기 계획이 만드는 **설정 상태에도** 저장된 덤이 실려야 한다(refactor backlog #93이 찾음).
     * 화면의 덤(`gameState.komi`)만 저장값을 받고 설정 상태는 기본값 6.5로 비어 있으면, 미리보기를
     * 다시 그리는 순간(판 크기·접바둑 변경) 덤이 6.5로 돌아간다 — 그 증상은
     * `GameSettingsControllerTest.boardSizeChangeAfterRestartKeepsTheSavedKomi`가 본다.
     */
    @Test
    fun initialSettingsStateCarriesTheSavedKomi() {
        val plan = buildInitialUserPreferencesPlan(
            preferences = UserPreferencesSnapshot(handicapCount = 3, komi = 7.5),
            defaultPlayLevel = PlayLevelSetting(),
            currentProfile = EngineProfile(),
        )

        assertEquals(7.5, plan.gameState.komi)
        assertEquals(7.5, plan.toGameSessionSettingsState().komi, "설정 상태가 저장된 덤 대신 기본값을 들고 시작했다")
    }

    /** 룰도 같다(refactor backlog #22) — 새 대국·로비·자동저장이 설정 상태의 룰을 읽으므로, 빠지면 재시작 뒤 첫 판이 일본이다. */
    @Test
    fun initialSettingsStateCarriesTheSavedRuleset() {
        val plan = buildInitialUserPreferencesPlan(
            preferences = UserPreferencesSnapshot(ruleset = Ruleset.Chinese),
            defaultPlayLevel = PlayLevelSetting(),
            currentProfile = EngineProfile(),
        )

        assertEquals(Ruleset.Chinese, plan.toGameSessionSettingsState().ruleset, "설정 상태가 저장된 룰 대신 기본값을 들고 시작했다")
        assertEquals(Ruleset.Chinese, plan.toGameSessionSettingsState().nextGameSetup.ruleset)
    }

    @Test
    fun buildsSnapshotFromCurrentUiSettings() {
        val setup = PlayerSetup()

        val snapshot = buildUserPreferencesSnapshot(
            playerSetup = setup,
            boardSize = BoardSize.Nine,
            ruleset = Ruleset.Chinese,
            handicapCount = 5,
            komi = 0.5,
            topMovesEnabled = false,
            showCoordinates = false,
            showMoveNumbers = true,
            showLastMoveRing = false,
            showOwnershipOverlay = false,
            autoPlayDelaySetting = AutoPlayDelaySetting.Short,
            searchTimeSettings = SearchTimeSettings(SearchTimeLimit.WithinThreeSeconds),
        )

        assertEquals(setup, snapshot.playerSetup)
        assertEquals(Ruleset.Chinese, snapshot.ruleset)
        assertEquals(5, snapshot.handicapCount)
        assertEquals(0.5, snapshot.komi, 0.0001)
        assertFalse(snapshot.topMovesEnabled)
        assertFalse(snapshot.showCoordinates)
        assertTrue(snapshot.showMoveNumbers)
        assertFalse(snapshot.showLastMoveRing)
        assertFalse(snapshot.showOwnershipOverlay)
        assertEquals(AutoPlayDelaySetting.Short.millis, snapshot.autoPlayDelayMillis)
        assertEquals(SearchTimeSettings(SearchTimeLimit.WithinThreeSeconds), snapshot.searchTimeSettings)
    }

    @Test
    fun buildsSnapshotFromSessionSettingsState() {
        val setup = PlayerSetup(
            white = SidePlayerSetup(
                controller = SeatController.Ai,
                playLevel = PlayLevelSetting(PlayLevelGroup.Intermediate, level = 5),
            ),
        )
        val settingsState = GameSessionSettingsState(
            playerSetup = setup,
            autoPlayDelaySetting = AutoPlayDelaySetting.Study,
            searchTimeSettings = SearchTimeSettings(SearchTimeLimit.Off),
            topMovesEnabled = true,
            boardSize = BoardSize.Nine,
            handicapCount = 5,
        )

        val snapshot = buildUserPreferencesSnapshot(
            settingsState = settingsState,
            ruleset = Ruleset.Chinese,
            komi = 7.5,
            showCoordinates = true,
            showMoveNumbers = false,
            showLastMoveRing = true,
            showOwnershipOverlay = false,
        )

        assertEquals(setup, snapshot.playerSetup)
        assertEquals(Ruleset.Chinese, snapshot.ruleset)
        assertEquals(5, snapshot.handicapCount)
        assertEquals(7.5, snapshot.komi, 0.0001)
        assertTrue(snapshot.topMovesEnabled)
        assertEquals(AutoPlayDelaySetting.Study.millis, snapshot.autoPlayDelayMillis)
        assertEquals(SearchTimeSettings(SearchTimeLimit.Off), snapshot.searchTimeSettings)
        assertTrue(snapshot.showCoordinates)
        assertFalse(snapshot.showMoveNumbers)
        assertTrue(snapshot.showLastMoveRing)
        assertFalse(snapshot.showOwnershipOverlay)
    }

    @Test
    fun autosaveRunnerWritesCurrentPreferencesSnapshot() {
        val setup = PlayerSetup(
            black = SidePlayerSetup(controller = SeatController.Human),
            white = SidePlayerSetup(
                controller = SeatController.Ai,
                playLevel = PlayLevelSetting(PlayLevelGroup.Beginner, level = 4),
            ),
        )
        val settingsState = GameSessionSettingsState(
            playerSetup = setup,
            autoPlayDelaySetting = AutoPlayDelaySetting.Short,
            searchTimeSettings = SearchTimeSettings(SearchTimeLimit.WithinOneSecond),
            topMovesEnabled = true,
            boardSize = BoardSize.Nine,
            handicapCount = 3,
            komi = 0.5,
        )
        val store = RecordingUserPreferencesStore()

        runUserPreferencesAutosave(
            request = UserPreferencesAutosaveRequest(
                settingsState = settingsState,
                showCoordinates = true,
                showMoveNumbers = false,
                showLastMoveRing = true,
                showOwnershipOverlay = true,
                isDirectPlayEnabled = true,
            ),
            store = store,
        )

        val saved = store.saved
        assertEquals(setup, saved.playerSetup)
        assertEquals(Ruleset.Japanese, saved.ruleset)
        assertEquals(3, saved.handicapCount)
        // 덤은 설정 상태에서 온다 — 요청에 따로 싣는 칸이 없다(refactor backlog #94).
        assertEquals(0.5, saved.komi, 0.0001)
        assertTrue(saved.topMovesEnabled)
        assertEquals(AutoPlayDelaySetting.Short.millis, saved.autoPlayDelayMillis)
        assertEquals(SearchTimeSettings(SearchTimeLimit.WithinOneSecond), saved.searchTimeSettings)
        assertTrue(saved.showCoordinates)
        assertFalse(saved.showMoveNumbers)
        assertTrue(saved.showLastMoveRing)
        assertTrue(saved.showOwnershipOverlay)
        assertTrue(saved.isDirectPlayEnabled)
    }

    /**
     * **전달 누락 그물**(#36). 오토세이브는 `UserPreferencesAutosaveRequest` → 빌더 두 오버로드
     * → `toUserPreferencesSnapshot`을 거치는데, 중간 오버로드가 필드 하나를 **전달하지 않으면**
     * 다음 단계의 기본값이 조용히 이긴다. 파라미터에 기본값이 있으니 컴파일도 통과한다.
     *
     * 실제로 `isPlayHapticEnabled`를 추가할 때 두 번째 오버로드가 전달을 빠뜨려, 토글을 꺼도
     * 앱을 껐다 켜면 다시 켜져 있었다(2026-08-30 실기에서 발견).
     *
     * 그래서 **모든 불리언을 스냅샷 기본값의 반대로** 넣고 전부 살아남는지 본다. 전달을
     * 빠뜨리면 그 필드만 기본값으로 돌아오므로 즉시 실패한다 — 필드가 늘어도 여기에 한 줄씩
     * 추가하기만 하면 같은 그물이 유지된다.
     */
    @Test
    fun autosaveForwardsEveryToggleInsteadOfFallingBackToDefaults() {
        val store = RecordingUserPreferencesStore()

        runUserPreferencesAutosave(
            request = UserPreferencesAutosaveRequest(
                settingsState = GameSessionSettingsState(
                    playerSetup = PlayerSetup(),
                    autoPlayDelaySetting = AutoPlayDelaySetting.Short,
                    searchTimeSettings = SearchTimeSettings(SearchTimeLimit.WithinOneSecond),
                    topMovesEnabled = true,
                    boardSize = BoardSize.Nine,
                    handicapCount = 0,
                    komi = 7.5,
                    // 룰도 설정 상태에 실려 간다(refactor backlog #22) — 요청에 따로 받는 칸이 없다.
                    ruleset = Ruleset.Chinese,
                ),
                // 아래는 전부 UserPreferencesSnapshot 기본값의 **반대**다.
                // ⚠️ showOwnershipOverlay는 2026-09-20에 기본값이 true→false로 바뀌었다 —
                // 반대값도 함께 뒤집는다(안 그러면 "저장값 == 기본값"이 우연히 참이 돼 이
                // 카나리아가 무엇을 검사하는지와 무관하게 통과한다).
                showCoordinates = true,
                showMoveNumbers = true,
                showLastMoveRing = false,
                showOwnershipOverlay = true,
                isDirectPlayEnabled = false,
                showMoveReview = true,
                isPlayHapticEnabled = false,
                isBoardMaxSize = false,
            ),
            store = store,
        )

        val saved = store.saved
        val defaults = UserPreferencesSnapshot()
        val reverted = buildList {
            if (saved.showCoordinates == defaults.showCoordinates) add("showCoordinates")
            if (saved.showMoveNumbers == defaults.showMoveNumbers) add("showMoveNumbers")
            if (saved.showLastMoveRing == defaults.showLastMoveRing) add("showLastMoveRing")
            if (saved.showOwnershipOverlay == defaults.showOwnershipOverlay) add("showOwnershipOverlay")
            if (saved.isDirectPlayEnabled == defaults.isDirectPlayEnabled) add("isDirectPlayEnabled")
            if (saved.showMoveReview == defaults.showMoveReview) add("showMoveReview")
            if (saved.isPlayHapticEnabled == defaults.isPlayHapticEnabled) add("isPlayHapticEnabled")
            // ⚠️ `isBoardMaxSize`는 그물이 생긴 뒤에 추가된 필드인데 목록에 오르지 않아
            // **2026-08-31까지 검사 대상이 아니었다**(#39에서 채웠다).
            if (saved.isBoardMaxSize == defaults.isBoardMaxSize) add("isBoardMaxSize")
        }

        // `assertEquals(message, expected, actual)`는 List에서 Double 오버로드로 잡혀
        // 컴파일이 깨진다 — assertTrue로 간다.
        assertTrue(
            reverted.isEmpty(),
            "오토세이브 경로에서 기본값으로 되돌아간 필드가 있다 = 빌더 오버로드 어딘가가 " +
                "전달을 빠뜨렸다: " + reverted.joinToString(", "),
        )
    }

    /**
     * **승급 대국의 설정은 일반 대국 설정을 덮어쓰지 않는다**(백로그 #219). 그 판을 두는 동안의 좌석(사람 대 급수 AI)·판 크기·호선이
     * 저장되면, 다음에 「캐릭터 대국」을 열었을 때 고른 캐릭터와 걸어 둔 접바둑이 사라져 있다. 그 밖의 설정(탐색 시간 등)은 평소대로 저장한다.
     */
    @Test
    fun autosaveKeepsTheRegularGameSetupWhileARankMeasureGameIsLive() {
        val regularOpponent = PlayerSetup(white = SidePlayerSetup(SeatController.Ai, playLevel = PlayLevelSetting(level = 3)))
        val rankMeasure = PlayerSetup(
            black = SidePlayerSetup(SeatController.Human, humanGameType = HumanGameType.RankMeasure),
            white = SidePlayerSetup(SeatController.Ai, playLevel = KgsRank.kyu(15).toPlayLevelSetting()),
        )
        // 그 기록을 일반 대국으로 이어 둔 판(#320)도 상대가 급수 AI라 같다.
        listOf(rankMeasure, rankMeasure.asRegularGame()).forEach { live -> assertRegularSetupSurvives(regularOpponent, live) }
    }

    private fun assertRegularSetupSurvives(regularOpponent: PlayerSetup, live: PlayerSetup) {
        val store = RecordingUserPreferencesStore()
        store.save(UserPreferencesSnapshot(playerSetup = regularOpponent, boardSize = BoardSize.Nineteen, handicapCount = 3, komi = 0.5))

        runUserPreferencesAutosave(
            request = UserPreferencesAutosaveRequest(
                settingsState = GameSessionSettingsState(
                    playerSetup = live,
                    autoPlayDelaySetting = AutoPlayDelaySetting.Default,
                    searchTimeSettings = SearchTimeSettings(SearchTimeLimit.WithinTenSeconds),
                    topMovesEnabled = false,
                    boardSize = BoardSize.Nine,
                    handicapCount = 0,
                    ruleset = Ruleset.Japanese,
                ),
                showCoordinates = true,
                showMoveNumbers = false,
                showLastMoveRing = true,
                showOwnershipOverlay = false,
                isDirectPlayEnabled = true,
            ),
            store = store,
        )

        val saved = store.load()
        assertEquals(regularOpponent, saved.playerSetup)
        assertEquals(BoardSize.Nineteen, saved.boardSize)
        assertEquals(3, saved.handicapCount)
        assertEquals(0.5, saved.komi)
        assertEquals(SearchTimeLimit.WithinTenSeconds, saved.searchTimeSettings.limit, "settings that are not the game setup are saved as usual")
        assertEquals(true, saved.showCoordinates)
    }

    @Test
    fun autosaveRunnerPreservesFieldsItDoesNotManage() {
        // 회귀 방지: 오토세이브는 대국 설정(계가/덤/바둑판 등)만 관리한다. 온보딩 완료 여부나
        // 설정 세대처럼 오토세이브가 모르는 필드는, 매번 데이터 클래스 기본값으로 덮어쓰지 않고
        // store에 이미 저장된 현재 값을 그대로 보존해야 한다.
        //
        // ⚠️ **카나리아를 갈아 끼웠다**(QA-05, 2026-11-23 — 「크게」를 없애며 `appFontScale` 필드가 사라졌다).
        // 대체는 `settingsSchemaGeneration`(#188)이다 — 오토세이브가 실제로 이어 붙이는데 지금까지 어떤 테스트도
        // 보지 않던 필드다. 남은 둘은 종류가 서로 다르다: `hasSeenOnboarding`은 **한 번만 참이 되는 플래그**,
        // `settingsSchemaGeneration`은 **마이그레이션이 돌았는지 적는 세대**다. ⚠️ 여기서 더 줄이는 항목은 대체
        // 카나리아를 함께 마련할 것(`UserPreferencesAutosaveApplication`의 `copy` KDoc에도 적었다).
        val store = RecordingUserPreferencesStore()
        store.save(
            UserPreferencesSnapshot(
                hasSeenOnboarding = true,
                // ⚠️ 기본값(현재 세대)이 아닌 값이어야 무언가를 잡는다 — 덮이면 기본값으로 돌아가는데, 기본값을
                // 넣어 두면 덮여도 같아 보인다. 이 저장소는 마이그레이션을 하지 않으므로 0을 그대로 돌려준다.
                settingsSchemaGeneration = 0,
            ),
        )

        runUserPreferencesAutosave(
            request = UserPreferencesAutosaveRequest(
                settingsState = GameSessionSettingsState(
                    playerSetup = PlayerSetup(),
                    autoPlayDelaySetting = AutoPlayDelaySetting.Default,
                    searchTimeSettings = SearchTimeSettings(),
                    topMovesEnabled = false,
                    boardSize = BoardSize.Thirteen,
                    handicapCount = 0,
                    ruleset = Ruleset.Japanese,
                ),
                showCoordinates = false,
                showMoveNumbers = false,
                showLastMoveRing = true,
                showOwnershipOverlay = true,
                isDirectPlayEnabled = true,
            ),
            store = store,
        )

        assertTrue(store.saved.hasSeenOnboarding)
        assertEquals(
            0,
            store.saved.settingsSchemaGeneration,
            "오토세이브가 설정 세대를 현재 세대로 덮었다 — 마이그레이션이 이미 돈 것처럼 보여, 아직 안 돈 " +
                "사용자에게는 영영 안 돈다(#188, 함정 2번).",
        )
    }

    private class RecordingUserPreferencesStore : UserPreferencesStorePort {
        lateinit var saved: UserPreferencesSnapshot

        override fun save(snapshot: UserPreferencesSnapshot) {
            saved = snapshot
        }

        override fun load(): UserPreferencesSnapshot =
            if (::saved.isInitialized) saved else UserPreferencesSnapshot()
    }
}
