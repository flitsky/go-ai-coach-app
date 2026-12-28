package com.worksoc.goaicoach.application.rankmeasure

import com.worksoc.goaicoach.application.gamehistory.GameHistoryEntry
import com.worksoc.goaicoach.application.gamehistory.GameReplayData
import com.worksoc.goaicoach.application.preferences.UserPreferencesSnapshot
import com.worksoc.goaicoach.application.savedgame.SavedGameSnapshot
import com.worksoc.goaicoach.application.session.GameSessionSettingsState
import com.worksoc.goaicoach.match.HumanGameType
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.match.SeatController
import com.worksoc.goaicoach.match.SidePlayerSetup
import com.worksoc.goaicoach.match.isKeptOutOfRegularSettings
import com.worksoc.goaicoach.match.isRankMeasure
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.policy.KgsRank
import com.worksoc.goaicoach.shared.policy.customRank
import com.worksoc.goaicoach.shared.policy.toPlayLevelSetting
import kotlin.math.floor

/**
 * 6계층 — **승급 대국**(백로그 #219): 내 기력을 알아보고, 비슷한 상대와 되풀이해 두며 배운다.
 *
 * 사람 한 명이 **자기 기력과 같은 급수의 AI**와 둔다. 이기면 오르고 지면 내려서, 이기고 지기를 되풀이하는 급수가 곧 그 사람의
 * 실력 구간이다(사용자 2026-10-06). 오르내리는 규칙은 [adjustRankAfterResult]에 있다(사용자 2026-10-07 → 2026-10-15 #268). 상대는 그 급수의 사람 모델 프로필이 둔다 — 캐릭터(#215)와 같은 엔진 경로다
 * (`PlayLevelGroup.CustomRank` · `shared.playstyle.humanPlayStyle`).
 *
 * ## 무엇이 어디에 사는가
 * - **이 판이 승급 대국이라는 것**은 사람 좌석의 대국 종류([HumanGameType.RankMeasure])가 말한다 — 좌석 설정에 실려
 *   이어하기·대국 기록까지 간다(`PlayerSetup.isRankMeasure`, 5계층).
 * - **지금 두는 판의 급수**는 그 판의 AI 좌석이 갖는다(`SidePlayerSetup.playLevel`) — 판정 결과·대국 기록이 그것을 읽는다.
 * - **내 기력**(= 다음 판의 상대 급수)은 여기([RankMeasureState.rank])에 산다. 끝난 판이 이것을 고치고, 새 대국을 시작할 때
 *   좌석에 옮겨 적는다([withRankForNextMeasureGame]). 끝난 판의 화면이 방금 바뀐 급수로 바뀌어 보이지 않게 하려는 분리다.
 *
 * ⚠️ 알려진 틈 하나: 「재대국」을 누르고 새 판이 준비되는 1~2초 사이에는 끝난 판과 바뀐 급수의 좌석이 함께 있다. 그 사이에 앱이 죽으면
 * 다시 켰을 때 끝난 판의 상대가 바뀐 급수로 적혀 보인다(대국 기록과 기력은 맞다). 끝난 판의 화면이 살아 있는 좌석 설정을 읽는
 * 기존 동작에서 오는 것이고, 그것을 고치는 일은 이 기능의 범위 밖이다.
 *
 * ⚠️ `UserPreferencesSnapshot`에 얹지 않는다(함정 2) — 자동저장이 스냅샷을 처음부터 다시 조립해서, 배선하지 않은 필드는 조용히
 * 초기화된다. 제 저장소([RankMeasureStorePort])를 갖는다.
 */
data class RankMeasureState(
    /** 내 기력 — 다음 승급 대국의 상대 급수다. 기록이 없으면 20급에서 시작한다. */
    val rank: KgsRank = KgsRank.Weakest,
    /**
     * 기력 측정을 **시작했는가**. 시작하기 전에만 — 곧 최초 1회에 한해 — 기력을 스스로 고를 수 있다([chooseStartingRank]).
     * 첫 판을 시작하는 순간 잠기고, 그 뒤로는 이기고 지는 것만이 기력을 옮긴다.
     */
    val hasStarted: Boolean = false,
    /**
     * **최고 기력** — 이긴 적이 있거나 승급으로 닿은 가장 높은 급수. 아직 없으면 `null`(화면은 「측정 기록 없음」).
     * 스스로 고른 시작 급수는 거기서 한 판 이기기 전에는 기록이 아니다 — 고른 것이지 잰 것이 아니다.
     */
    val peakRank: KgsRank? = null,
    /** 지금까지의 연패 수 — 3연패마다([RankMeasureDemotionLosses]) 한 단계 내리고 다시 0부터 센다. 이기면 0으로 돌아간다. 급·단 구간이 함께 쓴다. */
    val consecutiveLosses: Int = 0,
    /**
     * 기력에 **이미 반영한** 마지막 판의 기록 id — 같은 판을 두 번 세지 않는다. 끝난 판의 화면은 여러 번 다시 그려지고,
     * 계가한 판은 앱을 껐다 켜도 그대로 복원된다(함정 88).
     */
    val lastCountedGameId: String? = null,
    /**
     * **아직 고르지 않은 승급**(사용자 2026-10-15, #268) — 15집 이상 차로 이긴 판은 기력을 곧바로 올리지 않고 사용자가 몇 단계 오를지 고른다
     * ([choosePromotion]). 저장소에 함께 남아, 고르기 전에 앱이 꺼져도 다시 켜면 다시 묻는다. 없으면 `null`.
     */
    val promotionOffer: RankPromotionOffer? = null,
) {
    /** 기력을 스스로 고를 수 있는가 — 측정을 시작하기 전, 최초 1회뿐이다. */
    val canChooseStartingRank: Boolean get() = !hasStarted
}

/** 스스로 고를 수 있는 시작 기력의 범위 — 20급부터 1급까지(사용자 2026-10-06). 단은 이겨서 오른다. */
val StrongestStartingRank: KgsRank = KgsRank.kyu(1)

/**
 * 한 단계 오르는 데 필요한 집 수 차이 — **급·단 공통**, 15집마다 한 단계 · 15집 미만이면 그대로(사용자 2026-10-15, #268).
 * (2026-10-13 #259의 「급 10집마다 · 단 10집 이상」을 갈아 끼웠다 — *"동일 급수 수준에서도 한번의 실수로 수십집 차이가 날 수 있으니까"*.)
 */
const val RankMeasureMarginPerStep: Double = 15.0

/** 급 구간에서 한 판에 오를 수 있는 최대 급 수(사용자 2026-10-15, #268 — #259의 7을 갈아 끼웠다). */
const val RankMeasureMaxPromotionSteps: Int = 3

/** 단 구간에서 한 판에 오를 수 있는 최대 단 수 — 크게 이겨도 한 단이다(사용자 2026-10-13 확인 · 2026-10-15 #268에서 그대로). */
const val RankMeasureMaxDanPromotionSteps: Int = 1

/**
 * 한 단계 내리는 데 필요한 연패 수 — 급·단 구간 공통(사용자 2026-10-15, #268 — 2026-10-07의 2연패를 갈아 끼웠다:
 * *"강급에 벌벌 떨지 않게"* · 빨리 다시 재고 싶은 사람은 「급수 초기화하기」를 쓴다).
 */
const val RankMeasureDemotionLosses: Int = 3

/** 급 구간의 빠른 승급이 닿는 끝 — 아무리 크게 이겨도 1단에서 멈추고, 그 위는 단 구간의 규칙으로 오른다(사용자 2026-10-07). */
val RankMeasureKyuPromotionCap: KgsRank = KgsRank.dan(1)

/**
 * 최초 1회의 기력 선택. 이미 측정을 시작했으면 아무것도 바꾸지 않는다 — 그 뒤로는 이기고 지는 것만이 기력을 옮긴다.
 * 범위(20급~1급)를 넘은 값은 끝으로 당긴다.
 */
fun RankMeasureState.chooseStartingRank(chosen: KgsRank): RankMeasureState =
    if (canChooseStartingRank) copy(rank = minOf(chosen, StrongestStartingRank)) else this

/** 승급 대국을 시작했다 — 이제 기력을 스스로 고를 수 없다. */
fun RankMeasureState.started(): RankMeasureState = if (hasStarted) this else copy(hasStarted = true)

/**
 * 한 판 이겼을 때 **고를 수 있는 가장 큰 폭**(사용자 2026-10-15, #268) — 이긴 집 수 차이를 15로 나눈 **몫**.
 * 급 구간은 한 판에 최대 3이고 1단에서 멈춘다([RankMeasureKyuPromotionCap]) · 단 구간은 한 판에 최대 1이고 9단에서 멈춘다.
 * 0이면 기력이 그대로다 — 고를 것이 없다. 예: 15급 20집 승 → 1 · 45집 승 → 3 · 90집 승 → 6이지만 최대 3 · 2급 45집 승 → 3이지만 1단까지라 2.
 *
 * ⚠️ 판 크기로 가르지 않는다 — 어느 판이든 같은 식이다(예전의 「9줄 3급 · 13줄 2급 · 19줄 1급」은 스레드가 넣었던 규칙이고
 * 사용자가 일관되지 않다고 거뒀다).
 *
 * @param margin 이긴 집 수 차이. 집 차이를 모르는 승리(형세 기록이 없는 기권승)는 `null`이고 0이다 — 15집 이상인지 알 수 없다.
 */
fun rankMeasurePromotionSteps(rank: KgsRank, margin: Double?): Int {
    val ceiling = if (rank.isDan) KgsRank.Strongest else RankMeasureKyuPromotionCap
    val perGame = if (rank.isDan) RankMeasureMaxDanPromotionSteps else RankMeasureMaxPromotionSteps
    return minOf(rankMeasureEarnedSteps(margin), perGame, (ceiling.step - rank.step).coerceAtLeast(0))
}

/** 고를 수 있는 폭이 집 수 차이의 몫보다 작아진 까닭(급 구간) — 고르는 창이 한 줄로 덧붙인다. */
enum class RankPromotionCap {
    None,

    /** 한 판의 최대(3급)에 걸렸다. */
    PerGame,

    /** 1단에서 멈췄다 — 한 판의 최대보다 더 정확한 까닭이라 둘 다 걸리면 이쪽이다. */
    OneDan,
}

/** [rankMeasurePromotionSteps]가 몫보다 작아진 까닭. 단 구간은 늘 [RankPromotionCap.None]이다(한 단은 규칙 문구가 말한다). */
fun rankPromotionCapFor(rank: KgsRank, margin: Double?): RankPromotionCap {
    if (rank.isDan) return RankPromotionCap.None
    val earned = rankMeasureEarnedSteps(margin)
    val offered = rankMeasurePromotionSteps(rank, margin)
    return when {
        offered >= earned -> RankPromotionCap.None
        rank.strongerBy(offered) == RankMeasureKyuPromotionCap -> RankPromotionCap.OneDan
        else -> RankPromotionCap.PerGame
    }
}

private fun rankMeasureEarnedSteps(margin: Double?): Int =
    if (margin == null) 0 else (kotlin.math.abs(margin) / RankMeasureMarginPerStep).toInt()

/**
 * **고를 수 있게 남겨 둔 승급**(사용자 2026-10-15, #268) — 「현재 급수에 머무른다 / +1급 … +[steps]급 승급한다」(단 구간은 「현재 단에 머무른다 /
 * +1단 승단한다」) 중에서 고른다([choosePromotion]). 크게 이긴 한 판이 곧 그만큼 센 것은 아니어서, 얼마나 오를지는 사람이 정한다.
 *
 * @property steps 고를 수 있는 가장 큰 폭 — 1 이상([rankMeasurePromotionSteps]).
 * @property margin 그 판을 이긴 집 수 차이 — 상대가 기권했으면 그 순간의 형세 점수차다([byResignation]). 고르는 창이 까닭으로 보인다.
 */
data class RankPromotionOffer(
    val steps: Int,
    val margin: Double,
    val byResignation: Boolean = false,
)

/**
 * 남겨 둔 승급을 **고른 대로** 반영한다 — 0이면 머무른다. 고를 수 있는 폭을 넘는 값은 그 폭으로 당긴다. 남겨 둔 것이 없으면 그대로다.
 * 오른 급수는 최고 기력에 든다.
 */
fun RankMeasureState.choosePromotion(steps: Int): RankMeasureState {
    val offer = promotionOffer ?: return this
    val target = rank.strongerBy(steps.coerceIn(0, offer.steps))
    return copy(rank = target, peakRank = maxOfNullable(peakRank, target), promotionOffer = null)
}

/**
 * 그 기력에서 둘 수 있는 판 크기(사용자 2026-10-06) — 기력이 오를수록 큰 판으로 좁힌다: 20~11급은 9·13·19줄 전부,
 * 10~1급은 13·19줄, 1~9단은 19줄만. 급수 차이는 판이 작을수록 덜 드러나서, 센 기력을 작은 판으로 재면 재는 것이 아니게 된다.
 */
fun rankMeasureBoardSizesFor(rank: KgsRank): List<BoardSize> =
    when {
        rank.isDan -> listOf(BoardSize.Nineteen)
        rank >= KgsRank.kyu(10) -> listOf(BoardSize.Thirteen, BoardSize.Nineteen)
        else -> listOf(BoardSize.Nine, BoardSize.Thirteen, BoardSize.Nineteen)
    }

/** [preferred]를 그 기력에서 둘 수 있으면 그대로, 아니면 둘 수 있는 **가장 작은** 판(가장 가까운 것이다 — 제한은 작은 판부터 닫힌다). */
fun rankMeasureBoardSizeFor(rank: KgsRank, preferred: BoardSize): BoardSize {
    val allowed = rankMeasureBoardSizesFor(rank)
    return if (preferred in allowed) preferred else allowed.first()
}

/** 승급 대국의 좌석 배치 — 사람([userColor], 대국 종류 = 기력 측정) 대 그 급수의 AI. */
fun rankMeasurePlayerSetup(userColor: StoneColor, rank: KgsRank): PlayerSetup {
    val user = SidePlayerSetup(controller = SeatController.Human, humanGameType = HumanGameType.RankMeasure)
    val opponent = SidePlayerSetup(controller = SeatController.Ai, playLevel = rank.toPlayLevelSetting())
    return if (userColor == StoneColor.Black) PlayerSetup(black = user, white = opponent) else PlayerSetup(black = opponent, white = user)
}

/** 승급 대국의 두 좌석 — 사람의 색과 상대의 급수. */
data class RankMeasureMatchup(
    val userColor: StoneColor,
    val opponentRank: KgsRank,
)

/**
 * 이 좌석 배치가 승급 대국이면 그 두 좌석, 아니면 `null`. 사람 좌석이 기력 측정이라고 표시돼 있고([HumanGameType.RankMeasure])
 * 상대가 급수를 직접 정한 AI여야 한다 — 표시 없이 급수만 직접 정한 AI(나중의 인공지능 캐릭터, #220)는 기력 측정이 아니다.
 */
fun PlayerSetup.rankMeasureMatchup(): RankMeasureMatchup? {
    val blackIsUser = black.isRankMeasureUser()
    val whiteIsUser = white.isRankMeasureUser()
    if (blackIsUser == whiteIsUser) return null
    val (userColor, opponent) = if (blackIsUser) StoneColor.Black to white else StoneColor.White to black
    if (opponent.controller != SeatController.Ai) return null
    val rank = opponent.playLevel.customRank() ?: return null
    return RankMeasureMatchup(userColor = userColor, opponentRank = rank)
}

private fun SidePlayerSetup.isRankMeasureUser(): Boolean =
    controller == SeatController.Human && humanGameType == HumanGameType.RankMeasure

/**
 * 새 승급 대국을 시작하기 직전의 좌석 배치 — 상대를 **내 기력**([RankMeasureState.rank])으로 맞춘다.
 * 승급 대국이 아니면 그대로 돌려준다. 바뀔 것이 없으면 **같은 값**이다(부르는 쪽이 `!=`로 가른다).
 */
fun PlayerSetup.withRankForNextMeasureGame(state: RankMeasureState): PlayerSetup {
    val matchup = rankMeasureMatchup() ?: return this
    return if (matchup.opponentRank == state.rank) this else rankMeasurePlayerSetup(matchup.userColor, state.rank)
}

/**
 * **끝난 승급 대국을 되살릴 때**의 설정 — 결과 창이 떠 있는 채로 프로세스가 죽었다 돌아온 경우다.
 *
 * 끝난 판의 복원은 판과 판정만 되살리고 좌석은 살아 있는 설정의 것을 쓴다. 일반 대국은 그 설정이 곧 그 판의 설정이라 문제가 없었지만,
 * 승급 대국의 좌석·판 크기·호선은 **일반 설정에 저장되지 않는다**([rankMeasurePlayerSetup] 참고) — 그대로 두면 되살아난 판이
 * 캐릭터와 둔 일반 대국으로 보이고(상대 이름·진영이 틀린다), 「재대국」이 일반 대국으로 시작하며, 이어하기 저장분도 그렇게 덮인다
 * (2026-10-06 에뮬레이터). 그래서 그 판의 것을 설정에 다시 올린다. 승급 기록을 일반 대국으로 이어 둔 판(#320)은 **좌석만** 올린다 —
 * 「재대국」은 여느 이어 둔 판처럼 일반 대국 설정의 판으로 연다. 여느 일반 대국이거나 아직 진행 중인 판이면 그대로 돌려준다.
 */
fun GameSessionSettingsState.withEndedRankMeasureGame(snapshot: SavedGameSnapshot): GameSessionSettingsState {
    if (snapshot.finalScoreJudgement == null || !snapshot.playerSetup.isKeptOutOfRegularSettings()) return this
    val seated = copy(playerSetup = snapshot.playerSetup)
    return if (snapshot.playerSetup.isRankMeasure()) seated.withRankMeasureBoard(snapshot.gameState) else seated
}

/**
 * 판을 되살릴 때(이어하기 · 다시보기에서 이어 두기 · 사진) 살아 있는 **판 크기·접바둑·덤**을 맞춘다(백로그 #320) — 승급 대국이면 그 판의 것,
 * 아니면 저장된 일반 대국 설정([regular]). 되살리기는 좌석만 그 판의 것으로 바꾸므로 안 맞추면 둘이 섞인다: 승급 대국이 끝난 화면에서 곧장
 * 다른 판을 이어 두면 승급 대국의 판이 일반 설정으로 저장되고, 앱이 꺼졌다 이어한 승급 대국의 「재대국」은 일반 설정의 접바둑으로 열려 기력에 세어진다.
 */
fun GameSessionSettingsState.withBoardOfRestoredGame(snapshot: SavedGameSnapshot, regular: UserPreferencesSnapshot): GameSessionSettingsState =
    if (snapshot.playerSetup.isRankMeasure()) {
        withRankMeasureBoard(snapshot.gameState)
    } else {
        copy(boardSize = regular.boardSize, handicapCount = regular.handicapCount, komi = regular.komi)
    }

/** 승급 대국은 늘 호선이다. */
private fun GameSessionSettingsState.withRankMeasureBoard(game: GameState): GameSessionSettingsState =
    copy(boardSize = game.boardSize, handicapCount = 0, komi = game.komi)

/**
 * 끝난 판이 기력을 어떻게 옮겼는가 — 사용자에게 **팝업으로** 알릴 일이다. 오를 수 있는 승리는 여기가 아니라
 * [RankMeasureState.promotionOffer]로 남는다 — 알리는 대신 고르게 한다(#268).
 */
sealed interface RankMeasureChange {
    /** 알릴 것이 없다(졌지만 아직 3연패가 아니거나, 15집 미만으로 이겼거나, 고를 승급을 남겼다). */
    data object None : RankMeasureChange

    /** 3연패로 한 단계 내렸다([RankMeasureDemotionLosses]). */
    data class Demoted(val from: KgsRank, val to: KgsRank) : RankMeasureChange

    /** 오를 만큼 이겼지만 이미 9단이다. */
    data object AtTheTop : RankMeasureChange
}

/** 끝난 판을 반영한 뒤의 상태와, 사용자에게 알릴 일. */
data class RankMeasureAdjustment(
    val state: RankMeasureState,
    val change: RankMeasureChange = RankMeasureChange.None,
)

/**
 * 끝난 승급 대국 한 판을 기력에 반영한다 — **사용자가 정한 규칙**(2026-10-07 → 2026-10-15 #268)이다.
 *
 * - **승급·승단**: 이긴 집 수 차이 15집마다 한 단계를 **고를 수 있다**([rankMeasurePromotionSteps] — 급 구간은 한 판에 최대 3·1단까지,
 *   단 구간은 한 단). 기력은 곧바로 바뀌지 않고 [RankMeasureState.promotionOffer]로 남아, 사용자가 「머무른다」나 「+N」을 고른다([choosePromotion]).
 *   15집 미만의 승리는 그대로다 — 연패만 끊는다.
 * - **강급·강단**: 어느 구간이든 **3연패**하면 한 단계 내린다([RankMeasureDemotionLosses] — 1단에서 내리면 1급). 내린 뒤에는 다시 0부터 센다.
 * - 20급 아래·9단 위로는 가지 않는다. 무승부(승자 모름)는 세지 않는다.
 *
 * ⚠️ 여기에 조건·폭·예외를 더하려면 **사용자에게 먼저 묻는다** — 이 규칙은 한 번 스레드가 임의로 바꿔 넣었다가(판 크기별 폭)
 * 사용자가 폰에서 보고서야 안 적이 있다(2026-10-07: *"승강급은 일관된 룰이 있어야 한다. 임의로 정했다면 꼭 말해 줘야 한다"*).
 * 스레드가 메운 빈 곳: 집 차이를 모르는 승리는 올리지 않는다(15집 이상인지 알 수 없다) · 9단에서 오를 만큼 이기면 「이미 가장 높다」고
 * 알린다(그럴 때마다) · 고르지 않은 승급이 남은 채 다음 판의 결과가 오면 머무른 것으로 친다(고르는 창이 고를 때까지 닫히지 않아 드물다 — #268).
 *
 * @param playedRank 방금 끝난 판의 상대 급수(그 판의 좌석에서 읽는다 — [RankMeasureState.rank]가 아니다). 지금 기력과 다르면
 *   연패도 기력도 건드리지 않는다.
 * @param margin 이긴 집 수 차이 — 고를 수 있는 폭을 정한다. 졌거나 집 차이가 없으면 `null`.
 * @param userWon 사용자가 이겼는가. 무승부이거나 승자를 모르면 `null` — 아무것도 바꾸지 않는다.
 * @param byResignation 상대가 기권해 이겼는가 — 그때 [margin]은 기권한 순간의 형세 점수차다([resignationMarginFor]).
 */
fun adjustRankAfterResult(
    state: RankMeasureState,
    playedRank: KgsRank,
    margin: Double?,
    userWon: Boolean?,
    byResignation: Boolean = false,
): RankMeasureAdjustment {
    if (userWon == null) return RankMeasureAdjustment(state)
    // 기력은 **그 기력으로 둔 판**만 옮긴다. 정상 흐름에서는 둘이 늘 같다(판을 열 때 좌석을 내 기력에 맞추고, 기력은 판을 반영하거나
    // 승급을 고를 때만 바뀐다) — 다르다면 뒤늦게 반영된 옛 판이다. 그것을 지금의 전적에 섞으면 20급을 이긴 판이 12급인 사람의 기력을 옮긴다
    // (2026-10-06 에뮬레이터 — 저장분을 손으로 고친 판에서 드러났다). 이긴 급수는 그래도 잰 급수라 최고 기력에는 든다.
    if (playedRank != state.rank) {
        return RankMeasureAdjustment(if (userWon) state.copy(peakRank = maxOfNullable(state.peakRank, playedRank)) else state)
    }
    val rank = state.rank
    // 고르지 않은 승급이 남아 있었다면 이 판의 결과가 그것을 대신한다 — 머무른 것으로 친다.
    val current = state.copy(promotionOffer = null)

    if (!userWon) {
        val losses = current.consecutiveLosses + 1
        if (losses < RankMeasureDemotionLosses) {
            return RankMeasureAdjustment(current.copy(consecutiveLosses = losses))
        }
        val target = rank.weakerBy(1)
        val settled = current.copy(rank = target, consecutiveLosses = 0)
        return RankMeasureAdjustment(settled, if (target < rank) RankMeasureChange.Demoted(from = rank, to = target) else RankMeasureChange.None)
    }

    // 이긴 급수는 잰 급수다 — 최고 기력에 든다. 15집 미만의 승리는 그대로다(연패만 끊는다).
    val afterWin = current.copy(consecutiveLosses = 0, peakRank = maxOfNullable(current.peakRank, rank))
    val steps = rankMeasurePromotionSteps(rank, margin)
    if (steps > 0 && margin != null) {
        return RankMeasureAdjustment(afterWin.copy(promotionOffer = RankPromotionOffer(steps = steps, margin = margin, byResignation = byResignation)))
    }
    val atTheTop = rank == KgsRank.Strongest && rankMeasureEarnedSteps(margin) > 0
    return RankMeasureAdjustment(afterWin, if (atTheTop) RankMeasureChange.AtTheTop else RankMeasureChange.None)
}

private fun maxOfNullable(current: KgsRank?, candidate: KgsRank): KgsRank =
    if (current == null || candidate > current) candidate else current

/**
 * **상대가 기권한 판의 집 수 차이** — 기권한 순간의 형세 점수차(그 판의 마지막 형세 기록)를 [winner] 기준으로 돌려준다.
 *
 * 기권으로 끝난 판에는 계가한 집 수 차이가 없다. 그대로 두면 AI의 기권 제안(백로그 #213)을 받아들인 사람은 오르지 못하고,
 * 거절하고 끝까지 둔 사람은 집 수 차이만큼 오른다 — 뜻 없는 판을 끝까지 두는 쪽이 이득이 된다. 그래서 기권한 순간의 형세를 집 수
 * 차이로 친다(스레드가 정했다 — 사용자에게 알렸다). 집 단위로 내린 값이고, 형세 기록이 없거나 그 형세가 이긴 쪽에게 한 집도 유리하지
 * 않으면 `null`(오르지 않는다).
 */
fun resignationMarginFor(replay: GameReplayData?, winner: StoneColor): Double? {
    val whiteLead = replay?.scoreSnapshots
        ?.lastOrNull { snapshot -> snapshot.source.isNetworkEstimate }
        ?.whiteScoreLead
        ?: return null
    // 형세는 어림값이라 소수는 뜻이 없다 — 집 단위로 내린다(팝업이 말하는 숫자와 승급 폭이 같은 값에서 나오게).
    return floor(if (winner == StoneColor.White) whiteLead else -whiteLead).takeIf { it > 0.0 }
}

/**
 * 끝나서 기록된 판([entry])을 기력에 반영하고 저장한다. 승급 대국이 아니거나 **이미 반영한 판**이면 아무 일도 하지 않고 `null`
 * ([RankMeasureState.lastCountedGameId]) — 여러 번 불러도 한 판은 한 번만 센다.
 *
 * @param replay 그 판의 다시보기 본문 — 상대가 기권한 판의 집 수 차이를 여기서 읽는다([resignationMarginFor]). 없으면 집 차이를 모르는 승리다(오르지 않는다).
 */
fun runRankMeasureAdjustment(
    entry: GameHistoryEntry,
    store: RankMeasureStorePort,
    replay: GameReplayData? = null,
): RankMeasureAdjustment? {
    val matchup = entry.playerSetup.rankMeasureMatchup() ?: return null
    val current = store.load()
    if (current.lastCountedGameId == entry.id) return null
    val userWon = entry.winner?.let { winner -> winner == matchup.userColor }
    val adjustment = adjustRankAfterResult(
        // 기록이 붙었다는 것은 그 판을 시작했다는 것이다 — 어떤 길로 왔든 여기서 최초 1회의 선택은 끝난다.
        state = current.started(),
        playedRank = matchup.opponentRank,
        margin = if (entry.isResign) resignationMarginFor(replay, matchup.userColor) else entry.margin,
        userWon = userWon,
        byResignation = entry.isResign,
    )
    val counted = adjustment.copy(state = adjustment.state.copy(lastCountedGameId = entry.id))
    store.save(counted.state)
    return counted
}
