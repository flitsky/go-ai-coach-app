package com.worksoc.goaicoach.application.rankmeasure

import com.worksoc.goaicoach.application.gamehistory.GameHistoryEntry
import com.worksoc.goaicoach.application.gamehistory.GameReplayData
import com.worksoc.goaicoach.application.preferences.UserPreferencesSnapshot
import com.worksoc.goaicoach.application.savedgame.SavedGameSnapshot
import com.worksoc.goaicoach.application.score.FinalScoreJudgement
import com.worksoc.goaicoach.application.session.GameSessionSettingsState
import com.worksoc.goaicoach.match.AutoPlayDelaySetting
import com.worksoc.goaicoach.match.HumanGameType
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.match.SeatController
import com.worksoc.goaicoach.match.SidePlayerSetup
import com.worksoc.goaicoach.match.asRegularGame
import com.worksoc.goaicoach.match.isRankMeasure
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.policy.KgsRank
import com.worksoc.goaicoach.shared.policy.PlayLevelGroup
import com.worksoc.goaicoach.shared.policy.PlayLevelSetting
import com.worksoc.goaicoach.shared.policy.SearchTimeSettings
import com.worksoc.goaicoach.shared.policy.toPlayLevelSetting
import com.worksoc.goaicoach.shared.scoring.ScoreSnapshot
import com.worksoc.goaicoach.shared.scoring.ScoreSnapshotSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 승급 대국(백로그 #219) — 자기 기력과 같은 급수의 AI와 두고, 결과가 기력을 옮긴다.
 *
 * 여기서 고정하는 것은 **사용자가 정한 규칙**이다(2026-10-07 → 2026-10-15 백로그 #268):
 * - 이긴 집 수 차이 15집마다 한 단계를 **고른다** — 15집 미만이면 그대로. 급 구간은 한 판에 최대 3급 · 1단까지, 단 구간은 한 단.
 *   기력은 고를 때 바뀐다(「현재 급수에 머무른다」 / 「+N급 승급한다」).
 * - 어느 구간이든 3연패하면 한 단계 내린다.
 * 그리고 급수대별 판 크기 · 최초 1회의 기력 선택(2026-10-06).
 */
class RankMeasureTest {
    /**
     * 한 판씩 반영한다 — 이겼으면 집 수 차이, 졌으면 `null`. 고를 승급이 생기면 [choose]가 고른다(기본: 가장 크게).
     * 돌려주는 상태는 **고른 뒤**의 것이다.
     */
    private fun afterResults(
        vararg wonBy: Double?,
        start: RankMeasureState = RankMeasureState(rank = KgsRank.kyu(10), hasStarted = true),
        choose: (RankPromotionOffer) -> Int = { offer -> offer.steps },
    ): List<RankMeasureAdjustment> {
        var state = start
        return wonBy.map { margin ->
            // 방금 둔 판의 급수는 직전까지의 기력이다 — 새 대국을 시작할 때 좌석에 옮겨 적기 때문이다.
            val adjustment = adjustRankAfterResult(state, playedRank = state.rank, margin = margin ?: 12.5, userWon = margin != null)
            state = adjustment.state.promotionOffer?.let { offer -> adjustment.state.choosePromotion(choose(offer)) } ?: adjustment.state
            adjustment.copy(state = state)
        }
    }

    private fun won(state: RankMeasureState, margin: Double?, byResignation: Boolean = false): RankMeasureAdjustment =
        adjustRankAfterResult(state, playedRank = state.rank, margin = margin, userWon = true, byResignation = byResignation)

    private val loss: Double? = null

    private fun kyu(number: Int) = RankMeasureState(rank = KgsRank.kyu(number), hasStarted = true)

    private fun dan(number: Int) = RankMeasureState(rank = KgsRank.dan(number), hasStarted = true)

    private fun List<RankMeasureAdjustment>.ranks(): List<KgsRank> = map { it.state.rank }

    /**
     * 고를 수 있는 폭은 이긴 집 수 차이를 **15로 나눈 몫**이다(사용자 2026-10-15, #268) — 급 구간은 한 판에 최대 3이고 1단에서 멈춘다,
     * 단 구간은 한 단이고 9단에서 멈춘다. 15집 미만은 0(그대로). 집 차이를 모르는 승리도 0이다(15집 이상인지 알 수 없다).
     */
    @Test
    fun theStepsOnOfferAreTheMarginDividedByFifteen() {
        assertEquals(15.0, RankMeasureMarginPerStep)
        assertEquals(3, RankMeasureMaxPromotionSteps)
        assertEquals(1, RankMeasureMaxDanPromotionSteps)
        assertEquals(
            listOf(0, 0, 1, 1, 2, 2, 3, 3, 3),
            listOf(0.5, 14.5, 15.0, 29.5, 30.0, 44.5, 45.0, 59.5, 90.0).map { margin -> rankMeasurePromotionSteps(KgsRank.kyu(15), margin) },
        )
        assertEquals(0, rankMeasurePromotionSteps(KgsRank.kyu(15), null))
        // 1단에서 멈춘다 — 2급은 45집을 이겨도 +2(1단)까지, 1급은 +1(1단).
        assertEquals(2, rankMeasurePromotionSteps(KgsRank.kyu(2), 45.0))
        assertEquals(1, rankMeasurePromotionSteps(KgsRank.kyu(1), 90.0))
        // 단 구간은 한 단, 9단은 오를 곳이 없다.
        assertEquals(listOf(0, 1, 1), listOf(14.5, 15.0, 90.0).map { margin -> rankMeasurePromotionSteps(KgsRank.dan(3), margin) })
        assertEquals(0, rankMeasurePromotionSteps(KgsRank.dan(9), 90.0))
    }

    /**
     * **크게 이겨도 기력은 곧바로 오르지 않는다** — 고를 수 있게 남기고(저장된다), 사용자가 「머무른다」 / 「+1급」 … 「+3급」 중에서 고른다
     * (사용자 2026-10-15: *"동일 급수 수준에서도 한번의 실수로 수십집 차이가 날 수 있으니까"*). 알리는 팝업 대신 고르는 창이다.
     */
    @Test
    fun aBigWinWaitsForTheUsersChoice() {
        val won = won(kyu(15), 61.0)

        assertEquals(KgsRank.kyu(15), won.state.rank, "기력은 고를 때 바뀐다")
        assertEquals(RankPromotionOffer(steps = 3, margin = 61.0), won.state.promotionOffer)
        assertEquals(RankMeasureChange.None, won.change)
        assertEquals(KgsRank.kyu(15), won.state.peakRank, "이긴 급수는 고르기 전에도 기록이다")

        assertEquals(listOf(KgsRank.kyu(15), KgsRank.kyu(14), KgsRank.kyu(13), KgsRank.kyu(12)), (0..3).map { won.state.choosePromotion(it).rank })
        (0..3).forEach { steps -> assertNull(won.state.choosePromotion(steps).promotionOffer, "고르면 남겨 둔 것이 사라진다") }
        assertEquals(KgsRank.kyu(12), won.state.choosePromotion(9).rank, "고를 수 있는 폭을 넘으면 그 폭으로 당긴다")
        assertEquals(KgsRank.kyu(13), won.state.choosePromotion(2).peakRank)
        assertEquals(KgsRank.kyu(15), won.state.choosePromotion(0).peakRank, "머무르면 최고 기력도 그대로다")
        assertEquals(kyu(15), kyu(15).choosePromotion(2), "고를 것이 없으면 그대로다")
    }

    /** **15집 미만의 승리는 그대로**다 — 고를 것도 없고, 연패만 끊는다. 급·단 같다. */
    @Test
    fun aWinUnderFifteenPointsKeepsTheRank() {
        val kyuWin = won(kyu(10).copy(consecutiveLosses = 2), 14.5)
        assertEquals(KgsRank.kyu(10), kyuWin.state.rank)
        assertNull(kyuWin.state.promotionOffer)
        assertEquals(0, kyuWin.state.consecutiveLosses)
        assertEquals(RankMeasureChange.None, kyuWin.change)

        assertNull(won(dan(3), 14.5).state.promotionOffer)
        assertEquals(listOf(KgsRank.kyu(10), KgsRank.kyu(9), KgsRank.kyu(9)), afterResults(3.5, 25.0, 0.5).ranks())
    }

    /** 판 크기는 폭을 바꾸지 않는다 — 어느 판이든 같은 식이다(예전의 판 크기별 폭은 스레드가 넣었던 것이고 사용자가 거뒀다). */
    @Test
    fun theRuleDoesNotAskWhichBoardWasPlayed() {
        assertEquals(RankPromotionOffer(steps = 1, margin = 16.5), won(kyu(15), 16.5).state.promotionOffer)
    }

    /**
     * 급 구간의 승급은 **1단에서 멈춘다**(사용자 2026-10-07) — 2급에서 61집 차로 이겨도 고를 수 있는 것은 +2(1단)까지다.
     * 고르는 창은 왜 적은지 한 줄을 덧붙인다 — 1단에서 멈춘 것 / 한 판의 최대.
     */
    @Test
    fun aBigWinInTheKyuRangeStopsAtOneDan() {
        val result = won(kyu(2), 61.0)

        assertEquals(2, result.state.promotionOffer?.steps)
        assertEquals(KgsRank.dan(1), result.state.choosePromotion(2).rank)
        assertEquals(KgsRank.dan(1), afterResults(15.0, start = kyu(1)).single().state.rank)

        assertEquals(RankPromotionCap.OneDan, rankPromotionCapFor(KgsRank.kyu(2), 61.0))
        // 3급 60집 승은 두 끝(한 판 3급 · 1단)이 같은 자리다 — 1단에서 멈춘다는 까닭이 이긴다(더 정확하다).
        assertEquals(RankPromotionCap.OneDan, rankPromotionCapFor(KgsRank.kyu(3), 60.0))
        assertEquals(RankPromotionCap.None, rankPromotionCapFor(KgsRank.kyu(3), 45.0), "몫만큼 다 고를 수 있으면 덧붙일 까닭이 없다")
        assertEquals(RankPromotionCap.PerGame, rankPromotionCapFor(KgsRank.kyu(15), 61.0))
        assertEquals(RankPromotionCap.None, rankPromotionCapFor(KgsRank.kyu(15), 45.0))
        assertEquals(RankPromotionCap.None, rankPromotionCapFor(KgsRank.kyu(2), 30.0))
        assertEquals(RankPromotionCap.None, rankPromotionCapFor(KgsRank.dan(2), 90.0), "단 구간의 한 단은 규칙 문구가 말한다")
    }

    /**
     * **단 구간도 15집 이상 차이로 이기면 한 단을 고른다**(사용자 2026-10-15, #268 — #259의 「10집 이상이면 바로 한 단」을 갈아 끼웠다).
     * 크게 이겨도 한 단이다. 집 차이를 모르는 승리는 올리지 않는다.
     */
    @Test
    fun aDanWinOfFifteenPointsOrMoreOffersOneDan() {
        val big = won(dan(1), 80.0)
        assertEquals(RankPromotionOffer(steps = 1, margin = 80.0), big.state.promotionOffer)
        assertEquals(KgsRank.dan(1), big.state.rank)
        assertEquals(KgsRank.dan(2), big.state.choosePromotion(1).rank)

        assertEquals(listOf(KgsRank.dan(3), KgsRank.dan(4)), afterResults(14.5, 15.0, start = dan(3)).ranks())

        val unknownMargin = won(dan(3), null, byResignation = true)
        assertEquals(KgsRank.dan(3), unknownMargin.state.rank)
        assertNull(unknownMargin.state.promotionOffer)
        assertEquals(RankMeasureChange.None, unknownMargin.change)
    }

    /** 단 구간의 작은 승리도 연패는 끊는다 — 패·패·(5집 승)·패는 3연패가 아니다. */
    @Test
    fun aSmallDanWinStillBreaksTheLosingStreak() {
        val results = afterResults(loss, loss, 5.0, loss, start = dan(4))

        assertEquals(KgsRank.dan(4), results.last().state.rank)
        assertEquals(1, results.last().state.consecutiveLosses)
    }

    /**
     * **강급·강단은 3연패**다(사용자 2026-10-15, #268 — *"강급에 벌벌 떨지 않게"*, 2026-10-07의 2연패를 갈아 끼웠다). 급이든 단이든
     * 3연패하면 한 단계 내리고 연패 수를 다시 0부터 센다. 1단에서 내리면 1급이다. 두 판 진 것으로는 내리지 않는다.
     */
    @Test
    fun threeLossesInARowDemoteOneStepInBothRanges() {
        assertEquals(3, RankMeasureDemotionLosses)
        val kyu = afterResults(loss, loss, loss, loss, loss, loss)
        assertEquals(
            listOf(KgsRank.kyu(10), KgsRank.kyu(10), KgsRank.kyu(11), KgsRank.kyu(11), KgsRank.kyu(11), KgsRank.kyu(12)),
            kyu.ranks(),
        )
        assertEquals(RankMeasureChange.None, kyu[1].change, "두 판 진 것으로는 내리지 않는다")
        assertEquals(RankMeasureChange.Demoted(from = KgsRank.kyu(10), to = KgsRank.kyu(11)), kyu[2].change)
        assertEquals(0, kyu[2].state.consecutiveLosses)

        val oneDan = afterResults(loss, loss, loss, start = dan(1))
        assertEquals(KgsRank.dan(1), oneDan[1].state.rank)
        assertEquals(KgsRank.kyu(1), oneDan.last().state.rank)
        assertEquals(RankMeasureChange.Demoted(from = KgsRank.dan(1), to = KgsRank.kyu(1)), oneDan.last().change)
    }

    /** 한 판 이기면 연패가 끊긴다 — 패·패·승·패·패는 3연패가 아니다(15집 미만의 승리도 끊는다). */
    @Test
    fun aWinBreaksTheLosingStreak() {
        val results = afterResults(loss, loss, 3.5, loss, loss)

        assertEquals(KgsRank.kyu(10), results.last().state.rank)
        assertEquals(2, results.last().state.consecutiveLosses)
    }

    /**
     * 고르지 않은 승급이 남은 채 **다음 판의 결과**가 오면 머무른 것으로 친다(스레드가 정했다 — 고르는 창이 고를 때까지 닫히지 않아 드물다).
     * 다음 판이 이긴 판이면 그 판의 폭으로 새로 묻는다.
     */
    @Test
    fun anUnansweredOfferIsReplacedByTheNextResult() {
        val pending = won(kyu(10), 45.0).state

        val thenLost = adjustRankAfterResult(pending, playedRank = KgsRank.kyu(10), margin = null, userWon = false).state
        assertNull(thenLost.promotionOffer)
        assertEquals(KgsRank.kyu(10), thenLost.rank)
        assertEquals(1, thenLost.consecutiveLosses)

        assertEquals(RankPromotionOffer(steps = 1, margin = 20.0), won(pending, 20.0).state.promotionOffer)
        assertEquals(pending, adjustRankAfterResult(pending, playedRank = KgsRank.kyu(10), margin = null, userWon = null).state, "무승부는 아무것도 바꾸지 않는다")
    }

    /** 끝을 넘지 않는다 — 20급에서 3연패해도 20급, 9단에서 오를 만큼(15집 이상) 이기면 「이미 가장 높다」. */
    @Test
    fun theLadderStopsAtBothEnds() {
        val bottom = afterResults(loss, loss, loss, start = RankMeasureState(hasStarted = true)).last()
        assertEquals(KgsRank.kyu(20), bottom.state.rank)
        assertEquals(RankMeasureChange.None, bottom.change)

        val top = won(dan(9), 20.0)
        assertEquals(KgsRank.dan(9), top.state.rank)
        assertNull(top.state.promotionOffer)
        assertEquals(RankMeasureChange.AtTheTop, top.change)
        assertEquals(RankMeasureChange.None, won(dan(9), 14.5).change, "a small win at the top says nothing")
    }

    /**
     * 「최고 기력」은 **이긴 적이 있거나 승급으로 닿은** 가장 높은 급수다. 스스로 고른 시작 급수는 한 판 이기기 전에는 기록이 아니고
     * (고른 것이지 잰 것이 아니다), 내려가도 최고 기력은 남는다. 머무르기를 고르면 오르지 않은 것이다.
     */
    @Test
    fun thePeakRankIsWhatWasBeatenOrReachedAndSurvivesADemotion() {
        val chosenFiveKyu = kyu(5)
        assertNull(afterResults(loss, start = chosenFiveKyu).last().state.peakRank, "a self-chosen rank is not a record until it is won at")
        assertEquals(KgsRank.kyu(5), afterResults(3.5, start = chosenFiveKyu).last().state.peakRank, "a small win does not move the rank but is a record")
        assertEquals(KgsRank.kyu(4), afterResults(16.5, start = chosenFiveKyu).last().state.peakRank)
        assertEquals(KgsRank.kyu(5), afterResults(16.5, start = chosenFiveKyu, choose = { 0 }).last().state.peakRank)

        val climbedThenFell = afterResults(16.5, loss, loss, loss, start = chosenFiveKyu).last().state
        assertEquals(KgsRank.kyu(5), climbedThenFell.rank)
        assertEquals(KgsRank.kyu(4), climbedThenFell.peakRank)
    }

    /**
     * 기력은 **그 기력으로 둔 판**만 옮긴다. 다른 급수로 둔 판(뒤늦게 반영된 옛 판)은 연패·전적에도 기력에도 넣지 않는다 —
     * 넣으면 20급을 이긴 판이 12급인 사람의 기력을 옮긴다(2026-10-06 에뮬레이터). 이긴 급수는 그래도 잰 급수다 — 최고 기력에는 든다.
     */
    @Test
    fun aGamePlayedAtAnotherRankMovesNothingButCanSetThePeak() {
        val twelveKyu = kyu(12)

        val lateWin = adjustRankAfterResult(twelveKyu, playedRank = KgsRank.kyu(20), margin = 61.0, userWon = true)

        assertEquals(RankMeasureChange.None, lateWin.change)
        assertEquals(twelveKyu.copy(peakRank = KgsRank.kyu(20)), lateWin.state)

        val oneLossShortOfDemotion = kyu(12).copy(consecutiveLosses = 2, peakRank = KgsRank.kyu(11))
        val lateLoss = adjustRankAfterResult(oneLossShortOfDemotion, playedRank = KgsRank.kyu(5), margin = null, userWon = false)
        assertEquals(RankMeasureAdjustment(oneLossShortOfDemotion), lateLoss)
    }

    /** 무승부(승자 모름)는 아무것도 바꾸지 않는다. */
    @Test
    fun aGameWithoutAWinnerChangesNothing() {
        val counting = kyu(10).copy(consecutiveLosses = 1)

        assertEquals(counting, adjustRankAfterResult(counting, KgsRank.kyu(10), margin = null, userWon = null).state)
    }

    /**
     * 기력이 오를수록 큰 판으로 좁힌다 — 20~11급은 전부, 10~1급은 13·19줄, 단은 19줄만.
     * 쓸 수 없는 판을 고르고 있었으면 쓸 수 있는 가장 작은 판으로 옮긴다.
     */
    @Test
    fun strongerRanksAreMeasuredOnLargerBoards() {
        val all = listOf(BoardSize.Nine, BoardSize.Thirteen, BoardSize.Nineteen)
        assertEquals(all, rankMeasureBoardSizesFor(KgsRank.kyu(20)))
        assertEquals(all, rankMeasureBoardSizesFor(KgsRank.kyu(11)))
        assertEquals(listOf(BoardSize.Thirteen, BoardSize.Nineteen), rankMeasureBoardSizesFor(KgsRank.kyu(10)))
        assertEquals(listOf(BoardSize.Thirteen, BoardSize.Nineteen), rankMeasureBoardSizesFor(KgsRank.kyu(1)))
        assertEquals(listOf(BoardSize.Nineteen), rankMeasureBoardSizesFor(KgsRank.dan(1)))
        assertEquals(listOf(BoardSize.Nineteen), rankMeasureBoardSizesFor(KgsRank.dan(9)))

        assertEquals(BoardSize.Nine, rankMeasureBoardSizeFor(KgsRank.kyu(12), preferred = BoardSize.Nine))
        assertEquals(BoardSize.Thirteen, rankMeasureBoardSizeFor(KgsRank.kyu(9), preferred = BoardSize.Nine))
        assertEquals(BoardSize.Nineteen, rankMeasureBoardSizeFor(KgsRank.dan(2), preferred = BoardSize.Thirteen))
        assertEquals(BoardSize.Nineteen, rankMeasureBoardSizeFor(KgsRank.kyu(5), preferred = BoardSize.Nineteen))
    }

    /**
     * 기록이 없으면 20급이다. **최초 1회**에 한해 20급~1급에서 스스로 고를 수 있고, 측정을 시작하면 잠긴다 —
     * 그 뒤로는 이기고 지는 것만이 기력을 옮긴다. 단은 고를 수 없다(이겨서 오른다).
     */
    @Test
    fun theStartingRankCanBeChosenOnlyBeforeTheFirstGame() {
        val fresh = RankMeasureState()
        assertEquals(KgsRank.kyu(20), fresh.rank)
        assertTrue(fresh.canChooseStartingRank)
        assertNull(fresh.peakRank)

        assertEquals(KgsRank.kyu(7), fresh.chooseStartingRank(KgsRank.kyu(7)).rank)
        assertEquals(KgsRank.kyu(1), fresh.chooseStartingRank(KgsRank.dan(3)).rank, "a dan rank is earned, not chosen")

        val measuring = fresh.chooseStartingRank(KgsRank.kyu(7)).started()
        assertFalse(measuring.canChooseStartingRank)
        assertEquals(measuring, measuring.chooseStartingRank(KgsRank.kyu(2)))
    }

    /**
     * 승급 대국은 **사람 좌석이 그렇게 표시된** 판이다 — 급수만 직접 정한 AI와 두는 판(나중의 인공지능 캐릭터, #220)이나
     * AI끼리·캐릭터 상대는 아니다.
     */
    @Test
    fun onlyASeatMarkedAsRankMeasureMakesARankMeasureGame() {
        val asBlack = rankMeasurePlayerSetup(StoneColor.Black, KgsRank.kyu(5))
        val asWhite = rankMeasurePlayerSetup(StoneColor.White, KgsRank.dan(2))

        assertEquals(RankMeasureMatchup(StoneColor.Black, KgsRank.kyu(5)), asBlack.rankMeasureMatchup())
        assertEquals(RankMeasureMatchup(StoneColor.White, KgsRank.dan(2)), asWhite.rankMeasureMatchup())
        assertTrue(asBlack.isRankMeasure())
        assertEquals(SeatController.Ai, asWhite.black.controller)

        val manualRank = PlayerSetup(black = SidePlayerSetup(SeatController.Human), white = custom(KgsRank.kyu(5)))
        assertNull(manualRank.rankMeasureMatchup(), "a hand-picked rank without the marker is not a measurement game")
        assertFalse(manualRank.isRankMeasure())
        assertNull(PlayerSetup(black = custom(KgsRank.kyu(5)), white = custom(KgsRank.kyu(3))).rankMeasureMatchup())
        assertNull(PlayerSetup().rankMeasureMatchup())
        val markedButAgainstACharacter = PlayerSetup(
            black = SidePlayerSetup(SeatController.Human, humanGameType = HumanGameType.RankMeasure),
            white = SidePlayerSetup(SeatController.Ai, playLevel = PlayLevelSetting(PlayLevelGroup.FastBeginner, level = 3)),
        )
        assertNull(markedButAgainstACharacter.rankMeasureMatchup())
    }

    /** 새 대국을 시작할 때 상대를 내 기력으로 맞춘다 — 승급 대국이 아니면 좌석 그대로다. */
    @Test
    fun theNextGameIsAgainstTheCurrentRank() {
        val setup = rankMeasurePlayerSetup(StoneColor.White, KgsRank.kyu(10))

        assertEquals(rankMeasurePlayerSetup(StoneColor.White, KgsRank.kyu(9)), setup.withRankForNextMeasureGame(RankMeasureState(rank = KgsRank.kyu(9))))
        assertEquals(setup, setup.withRankForNextMeasureGame(RankMeasureState(rank = KgsRank.kyu(10))))
        val regular = PlayerSetup()
        assertEquals(regular, regular.withRankForNextMeasureGame(RankMeasureState(rank = KgsRank.kyu(9))))
    }

    /**
     * 끝난 승급 대국을 되살릴 때는 그 판의 좌석·판 크기·호선을 설정에 다시 올린다 — 일반 설정에는 저장돼 있지 않아서,
     * 그대로 두면 되살아난 판이 캐릭터와 둔 일반 대국으로 보이고 「재대국」도 일반 대국으로 시작한다.
     * 일반 대국의 끝난 판, 아직 두고 있는 승급 대국은 건드리지 않는다(뒤쪽은 이어하기가 제 길로 되살린다).
     */
    @Test
    fun restoringAnEndedRankMeasureGameBringsItsSeatsAndBoardBack() {
        val regular = GameSessionSettingsState(
            boardSize = BoardSize.Nineteen,
            playerSetup = PlayerSetup(),
            autoPlayDelaySetting = AutoPlayDelaySetting.Default,
            searchTimeSettings = SearchTimeSettings(),
            topMovesEnabled = true,
            handicapCount = 4,
            komi = 0.5,
        )
        val seats = rankMeasurePlayerSetup(StoneColor.White, KgsRank.kyu(12))
        fun snapshot(playerSetup: PlayerSetup, ended: Boolean) = SavedGameSnapshot(
            gameState = GameState.empty(boardSize = BoardSize.Thirteen),
            playerSetup = playerSetup,
            playLevel = PlayLevelSetting(),
            topMovesEnabled = false,
            savedAtMillis = 1L,
            finalScoreJudgement = if (ended) Judgement else null,
        )

        val restored = regular.withEndedRankMeasureGame(snapshot(seats, ended = true))

        assertEquals(seats, restored.playerSetup)
        assertEquals(BoardSize.Thirteen, restored.boardSize)
        assertEquals(0, restored.handicapCount)
        assertEquals(GameState.empty(boardSize = BoardSize.Thirteen).komi, restored.komi)
        assertTrue(restored.topMovesEnabled, "nothing else changes")
        assertEquals(regular, regular.withEndedRankMeasureGame(snapshot(PlayerSetup(), ended = true)), "a regular game keeps the live settings")
        val continued = seats.asRegularGame()
        assertEquals(
            regular.copy(playerSetup = continued), regular.withEndedRankMeasureGame(snapshot(continued, ended = true)),
            "a rank match record continued as a regular game (#320) brings only its seats back",
        )
        // 진행 중인 판을 되살리는 길(이어하기 · 다시보기) — 승급 대국은 그 판으로, 일반 대국은 승급 대국의 판이 남아 있어도 일반 설정으로.
        val stored = UserPreferencesSnapshot(boardSize = BoardSize.Nineteen, handicapCount = 4, komi = 0.5)
        val rankBoard = regular.copy(boardSize = BoardSize.Thirteen, handicapCount = 0, komi = GameState.empty(boardSize = BoardSize.Thirteen).komi)
        assertEquals(rankBoard, regular.withBoardOfRestoredGame(snapshot(seats, ended = false), stored))
        assertEquals(regular, rankBoard.withBoardOfRestoredGame(snapshot(continued, ended = false), stored))
        assertEquals(regular, regular.withEndedRankMeasureGame(snapshot(seats, ended = false)), "a game still in progress is restored by the resume path")
    }

    /**
     * 기록된 판 하나를 한 번만 반영하고 저장한다 — **이긴 집 수 차이는 기록에서 읽는다**(35.5집 차 → +2까지 고를 수 있다, 저장된다).
     * 승급 대국이 아닌 판은 저장소를 건드리지 않는다.
     */
    @Test
    fun aRecordedGameIsCountedOnceAndSaved() {
        val store = InMemoryRankMeasureStore(RankMeasureState(rank = KgsRank.kyu(10), hasStarted = true))
        val wonByUser = entry(rankMeasurePlayerSetup(StoneColor.Black, KgsRank.kyu(10)), winner = StoneColor.Black, margin = 35.5)

        val adjustment = runRankMeasureAdjustment(wonByUser, store)

        assertEquals(RankMeasureChange.None, adjustment?.change)
        assertEquals(RankPromotionOffer(steps = 2, margin = 35.5), store.load().promotionOffer, "고르기 전에 앱이 꺼져도 다시 묻게 저장된다")
        assertEquals(KgsRank.kyu(10), store.load().rank)

        // 끝난 판의 화면은 여러 번 다시 그려지고 계가한 판은 앱을 껐다 켜도 복원된다 — 같은 판을 다시 넘겨도 또 세지 않는다.
        assertNull(runRankMeasureAdjustment(wonByUser, store))
        assertEquals(RankPromotionOffer(steps = 2, margin = 35.5), store.load().promotionOffer)

        assertNull(runRankMeasureAdjustment(entry(PlayerSetup(), winner = StoneColor.Black), store))
        assertEquals(1, store.saves, "a game against a character must not touch the rank")
    }

    /** 승자는 기록에서 읽는다 — 사용자가 백이어도, 기권으로 끝났어도. 기록이 붙은 판은 측정을 시작한 것이다. */
    @Test
    fun theWinnerComesFromTheRecordAndARecordedGameMeansMeasuringHasStarted() {
        val store = InMemoryRankMeasureStore(RankMeasureState(rank = KgsRank.kyu(10), consecutiveLosses = 2))
        val userIsWhite = rankMeasurePlayerSetup(StoneColor.White, KgsRank.kyu(10))

        val adjustment = runRankMeasureAdjustment(entry(userIsWhite, winner = StoneColor.Black), store)

        assertEquals(RankMeasureChange.Demoted(from = KgsRank.kyu(10), to = KgsRank.kyu(11)), adjustment?.change)
        assertTrue(store.load().hasStarted)
    }

    /**
     * 상대(AI)가 기권한 판에는 계가한 집 수 차이가 없다 — **기권한 순간의 형세 점수차**를 집 수 차이로 친다(backlog #213).
     * AI의 기권 제안을 받아들인 사람이, 거절하고 끝까지 둔 사람보다 덜 오르지 않게 하려는 것이다.
     */
    @Test
    fun aWinByTheOpponentsResignationCountsTheScoreLeadAtThatMoment() {
        val store = InMemoryRankMeasureStore(RankMeasureState(rank = KgsRank.kyu(15), hasStarted = true))
        val aiResigned = entry(rankMeasurePlayerSetup(StoneColor.Black, KgsRank.kyu(15)), winner = StoneColor.Black, isResign = true)
        val replay = GameReplayData(
            moves = listOf(Move.Resign(StoneColor.White)),
            scoreSnapshots = listOf(
                ScoreSnapshot(moveNumber = 40, whiteScoreLead = -12.0, source = ScoreSnapshotSource.HumanNetworkEstimate),
                ScoreSnapshot(moveNumber = 46, whiteScoreLead = -41.7, whiteWinRate = 0.0, source = ScoreSnapshotSource.HumanNetworkEstimate),
            ),
        )

        val adjustment = runRankMeasureAdjustment(aiResigned, store, replay)

        assertEquals(RankPromotionOffer(steps = 2, margin = 41.0, byResignation = true), store.load().promotionOffer)
        assertEquals(KgsRank.kyu(15), store.load().rank)
    }

    /**
     * 형세 기록이 없는 기권승은 **오르지 않는다**(#259 — 15집 이상인지 알 수 없다, 단 구간과 같은 판단). 이긴 판이라 연패는 끊고 최고 기력에 든다.
     * (2026-10-07 규칙에서는 1단계였다 — 「최소 1단계」가 빠지며 같이 바뀌었다.)
     */
    @Test
    fun aResignedWinWithoutAScoreRecordKeepsTheRank() {
        val store = InMemoryRankMeasureStore(RankMeasureState(rank = KgsRank.kyu(15), hasStarted = true, consecutiveLosses = 1))
        val aiResigned = entry(rankMeasurePlayerSetup(StoneColor.Black, KgsRank.kyu(15)), winner = StoneColor.Black, isResign = true)

        val adjustment = runRankMeasureAdjustment(aiResigned, store)

        assertEquals(RankMeasureChange.None, adjustment?.change)
        assertEquals(KgsRank.kyu(15), store.load().rank)
        assertNull(store.load().promotionOffer)
        assertEquals(0, store.load().consecutiveLosses)
        assertEquals(KgsRank.kyu(15), store.load().peakRank)
    }

    @Test
    fun theResignationMarginIsTheLastNetworkEstimateSeenFromTheWinner() {
        fun replay(vararg snapshots: ScoreSnapshot) = GameReplayData(moves = listOf(Move.Pass(StoneColor.Black)), scoreSnapshots = snapshots.toList())
        val whiteAheadBy30 = ScoreSnapshot(moveNumber = 50, whiteScoreLead = 30.0, source = ScoreSnapshotSource.EngineEstimate)

        assertEquals(30.0, resignationMarginFor(replay(whiteAheadBy30), winner = StoneColor.White))
        assertNull(resignationMarginFor(replay(whiteAheadBy30), winner = StoneColor.Black), "이긴 쪽이 형세로는 지고 있었다면 집 수 차이로 치지 않는다")
        assertNull(resignationMarginFor(replay(), winner = StoneColor.White))
        // 어림값의 소수는 버린다 — 44.6집은 44집(+2)이지 45집(+3)이 아니다. 한 집도 안 되면 집 수 차이로 치지 않는다.
        assertEquals(44.0, resignationMarginFor(replay(whiteAheadBy30.copy(whiteScoreLead = 44.6)), winner = StoneColor.White))
        assertNull(resignationMarginFor(replay(whiteAheadBy30.copy(whiteScoreLead = 0.4)), winner = StoneColor.White))
        assertNull(resignationMarginFor(null, winner = StoneColor.White))
        // 돌 수만 센 국소 계가는 형세가 아니다 — 그 앞의 신경망 평가를 읽는다.
        val localCount = ScoreSnapshot(moveNumber = 52, whiteScoreLead = 3.0, source = ScoreSnapshotSource.LocalAreaEstimate)
        assertEquals(30.0, resignationMarginFor(replay(whiteAheadBy30, localCount), winner = StoneColor.White))
    }

    private val Judgement = FinalScoreJudgement(
        winner = StoneColor.White,
        margin = 3.5,
        ruleset = Ruleset.Japanese,
        isEstimatedDisplay = false,
        removedBlack = 0,
        removedWhite = 0,
        blackArea = null,
        whiteAreaWithKomi = null,
        capturedByBlack = 0,
        capturedByWhite = 0,
        komi = 6.5,
    )

    private fun custom(rank: KgsRank) = SidePlayerSetup(controller = SeatController.Ai, playLevel = rank.toPlayLevelSetting())

    private fun entry(playerSetup: PlayerSetup, winner: StoneColor?, margin: Double? = null, isResign: Boolean = false) = GameHistoryEntry(
        id = "game",
        playedAtMillis = 1L,
        boardSize = 19,
        ruleset = Ruleset.Japanese,
        komi = 6.5,
        handicapCount = 0,
        playerSetup = playerSetup,
        moveCount = 120,
        humanColor = null,
        winner = winner,
        margin = margin,
        isResign = isResign,
    )

    private class InMemoryRankMeasureStore(private var state: RankMeasureState) : RankMeasureStorePort {
        var saves = 0

        override fun load(): RankMeasureState = state

        override fun save(state: RankMeasureState) {
            saves += 1
            this.state = state
        }
    }
}
