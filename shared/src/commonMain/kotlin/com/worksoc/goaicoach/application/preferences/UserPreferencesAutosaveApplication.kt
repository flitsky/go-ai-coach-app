package com.worksoc.goaicoach.application.preferences

import com.worksoc.goaicoach.application.session.GameSessionSettingsState
import com.worksoc.goaicoach.match.isKeptOutOfRegularSettings

/**
 * 자동저장 요청. ⚠️ **덤과 계가 규칙은 따로 받지 않는다** — [settingsState]의 값이 곧 저장할 값이다(refactor backlog
 * #94 덤, #22 룰). 따로 받던 때는 셸이 지금 판의 `gameState.komi`·`gameState.ruleset`을 넘겼고, 이어하기·분기 대국
 * 도중에는 **그 판의** 덤·룰이 설정의 판 크기·접바둑과 함께 저장됐다(앱이 죽으면 다음 실행의 설정이 *"3점 + 6.5"*,
 * 또는 앞 판의 룰이 된다). 칸이 없으니 그 둘째 출처를 다시 넘길 수 없다.
 */
data class UserPreferencesAutosaveRequest(
    val settingsState: GameSessionSettingsState,
    val showCoordinates: Boolean,
    val showMoveNumbers: Boolean,
    val showLastMoveRing: Boolean,
    val showOwnershipOverlay: Boolean,
    val isDirectPlayEnabled: Boolean,
    val showMoveReview: Boolean = false,
    val isPlayHapticEnabled: Boolean = true,
    val isPlayEffectEnabled: Boolean = true,
    val isBoardMaxSize: Boolean = true,
    val isLargeHeldStoneEnabled: Boolean = true,
)

/**
 * [current]에서 읽어온, 이 오토세이브가 관리하지 않는 필드([UserPreferencesSnapshot
 * .hasSeenOnboarding], [UserPreferencesSnapshot.settingsSchemaGeneration])를 그대로 보존한다.
 * 그렇지 않으면(과거 실제 버그였음) 매 오토세이브마다 데이터 클래스 기본값으로 덮어써져,
 * 예를 들어 온보딩을 이미 마친 사용자가 대국 설정을 한 번만 바꿔도 다음 실행 때 온보딩
 * 화면이 다시 뜨는 회귀가 생긴다.
 *
 * ⚠️ **여기 이어 붙이는 필드가 곧 카나리아 목록이다** — `UserPreferencesApplicationTest
 * .autosaveRunnerPreservesFieldsItDoesNotManage`가 이 둘을 지킨다. 새 필드를 스냅샷에 넣고
 * 이 `copy`에 배선하지 않으면 **조용히 기본값으로 돌아간다**(함정 2번). ⚠️ 반대로 이 목록에서
 * 필드를 **빼는** 항목(#73이 `gameSetupUxMode`를, QA-05가 `appFontScale`을 그렇게 지웠다)은 카나리아를
 * 하나 줄이는 것이므로, 남은 수가 둘 이하가 되면 대체 카나리아를 함께 마련할 것 — `appFontScale` 자리는
 * `settingsSchemaGeneration`(기본값이 아닌 값으로)이 이었다(2026-11-23).
 */
internal fun buildUserPreferencesAutosaveSnapshot(
    request: UserPreferencesAutosaveRequest,
    current: UserPreferencesSnapshot,
): UserPreferencesSnapshot =
    buildUserPreferencesSnapshot(
        settingsState = request.settingsState,
        ruleset = request.settingsState.ruleset,
        komi = request.settingsState.komi,
        showCoordinates = request.showCoordinates,
        showMoveNumbers = request.showMoveNumbers,
        showLastMoveRing = request.showLastMoveRing,
        showOwnershipOverlay = request.showOwnershipOverlay,
        isDirectPlayEnabled = request.isDirectPlayEnabled,
        showMoveReview = request.showMoveReview,
        isPlayHapticEnabled = request.isPlayHapticEnabled,
        isPlayEffectEnabled = request.isPlayEffectEnabled,
        isBoardMaxSize = request.isBoardMaxSize,
        isLargeHeldStoneEnabled = request.isLargeHeldStoneEnabled,
    ).copy(
        hasSeenOnboarding = current.hasSeenOnboarding,
        // ⚠️ **설정 세대도 오토세이브가 관리하지 않는다**(백로그 #188) — 빼면 저장할 때마다
        // 세대가 기본값(현재 세대)으로 덮여, **마이그레이션이 이미 돈 것처럼 보인다.** 그러면
        // 아직 안 돈 사용자에게 영영 안 돌거나, 반대로 매번 다시 돌아 사용자가 고른 값을 계속
        // 되돌린다. 이 한 줄이 그 둘을 함께 막는다.
        settingsSchemaGeneration = current.settingsSchemaGeneration,
    ).keepingRegularGameSetup(request, current)

/**
 * **승급 대국의 설정은 일반 대국 설정을 덮어쓰지 않는다**(백로그 #219). 승급 대국은 제 좌석(사람 대 그 급수의 AI)·제 판 크기·
 * 호선으로 두는데, 그것이 살아 있는 설정에 올라와 있는 동안 자동저장이 그대로 적으면 다음에 「캐릭터 대국」을 열었을 때 상대가
 * 캐릭터가 아니라 급수 AI이고, 걸어 둔 접바둑도 사라져 있다. 그 판을 두는 동안에는 **저장돼 있던 일반 설정**을 그대로 둔다 —
 * 판을 나가면 셸이 거기서 되돌린다. 승급 대국의 기록을 일반 대국으로 이어 둔 판도 상대가 급수 AI라 같다([isKeptOutOfRegularSettings], #320).
 */
private fun UserPreferencesSnapshot.keepingRegularGameSetup(
    request: UserPreferencesAutosaveRequest,
    current: UserPreferencesSnapshot,
): UserPreferencesSnapshot =
    if (request.settingsState.playerSetup.isKeptOutOfRegularSettings()) {
        copy(playerSetup = current.playerSetup, boardSize = current.boardSize, handicapCount = current.handicapCount, komi = current.komi)
    } else {
        this
    }

fun runUserPreferencesAutosave(
    request: UserPreferencesAutosaveRequest,
    store: UserPreferencesStorePort,
) {
    val current = store.load()
    store.save(buildUserPreferencesAutosaveSnapshot(request, current))
}
