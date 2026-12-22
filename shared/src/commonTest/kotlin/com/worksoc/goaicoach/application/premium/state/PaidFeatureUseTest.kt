package com.worksoc.goaicoach.application.premium.state

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 유료 기능 요청이 무엇이 되는가(백로그 #313) — 화면에 있던 관문의 동작을 그대로 고정한다. */
class PaidFeatureUseTest {
    private val evalButton = PaidFeatureRequest.ThisMove(FeatureId.Eval)
    private val off = PaidFeatureButton(enabled = true, isOn = false)
    private val on = PaidFeatureButton(enabled = true, isOn = true)
    private val disabled = PaidFeatureButton(enabled = false, isOn = false)

    private fun locked(
        isOneShotActive: Boolean = false,
        isPaidForThisMove: Boolean = false,
        freeUsesLeft: Int = 0,
        hasTicket: Boolean = false,
    ) = PaidFeatureStatus(
        access = FeatureAccess.Locked(setOf(UnlockOption.AdGrant, UnlockOption.Purchase)),
        isOneShotActive = isOneShotActive,
        isPaidForThisMove = isPaidForThisMove,
        freeUsesLeft = freeUsesLeft,
        hasTicket = hasTicket,
    )

    private fun allowed(via: AllowedVia, freeUsesLeft: Int = 3, hasTicket: Boolean = true) =
        locked(freeUsesLeft = freeUsesLeft, hasTicket = hasTicket).copy(access = FeatureAccess.Allowed(via))

    /** 구독 · 광고 1시간 · 캐릭터 특전 · 출석 보상 — 어느 길로 열렸든 무료 횟수도 표도 닳지 않는다. */
    @Test
    fun whatIsAlreadyOpenSpendsNothing() {
        AllowedVia.entries.forEach { via ->
            assertEquals(PaidFeatureUse.AlreadyAllowed, decidePaidFeatureUse(evalButton, allowed(via), off), "$via")
            assertEquals(PaidFeatureUse.AlreadyAllowed, decidePaidFeatureUse(PaidFeatureRequest.UndoOnce, allowed(via), off), "$via")
        }
    }

    /** 무료 사용 → 1회권 → 구매 안내(사용자 2026-10-08) — 뒤집히면 표가 있는 사람은 무료분을 영영 못 쓴다. */
    @Test
    fun aLockedButtonSpendsTheFreeUsesThenATicketThenOffers() {
        assertEquals(PaidFeatureUse.SpendFreeUse(leftAfter = 2), decidePaidFeatureUse(evalButton, locked(freeUsesLeft = 3, hasTicket = true), off))
        assertEquals(PaidFeatureUse.SpendFreeUse(leftAfter = 0), decidePaidFeatureUse(evalButton, locked(freeUsesLeft = 1), off))
        assertEquals(PaidFeatureUse.SpendTicket, decidePaidFeatureUse(evalButton, locked(hasTicket = true), off))
        assertEquals(PaidFeatureUse.OfferUpsell, decidePaidFeatureUse(evalButton, locked(), off))
    }

    /** 한 수 안에서 켜기 → 끄기 → 켜기 — 값은 처음 한 번뿐이다(#44). */
    @Test
    fun turningItOffAndOnAgainOnTheSameMoveIsFree() {
        val showing = locked(isOneShotActive = true, isPaidForThisMove = true, hasTicket = true)
        assertEquals(PaidFeatureUse.TurnOff, decidePaidFeatureUse(evalButton, showing, on))
        assertEquals(PaidFeatureUse.ShowAgain, decidePaidFeatureUse(evalButton, showing.copy(isOneShotActive = false), off))
    }

    /** 1회성 표시가 만료되고 토글만 켜져 남았을 때도 끄는 탭은 표를 먹지 않는다(2026-08-30). */
    @Test
    fun turningOffNeverCostsAnything() {
        assertEquals(PaidFeatureUse.TurnOff, decidePaidFeatureUse(evalButton, locked(freeUsesLeft = 3, hasTicket = true), on))
        assertEquals(PaidFeatureUse.TurnOff, decidePaidFeatureUse(PaidFeatureRequest.EveryMove(FeatureId.Eval, turningOn = false), locked(), button = null))
    }

    /** 무르기(#242)는 표시가 아니라 동작이다 — 「이 수에 값을 냈다」는 기록과 1회권을 보지 않는다. */
    @Test
    fun undoHasNoTicketAndNoSecondFreeTap() {
        val undo = PaidFeatureRequest.UndoOnce
        assertEquals(PaidFeatureUse.SpendFreeUse(leftAfter = 1), decidePaidFeatureUse(undo, locked(freeUsesLeft = 2), off))
        assertEquals(PaidFeatureUse.OfferUpsell, decidePaidFeatureUse(undo, locked(isOneShotActive = true, isPaidForThisMove = true, hasTicket = true), off))
    }

    /** 「매 수마다」는 열려 있을 때만 켜진다 — 무료 사용과 1회권이 남아 있어도 쓰지 않는다. */
    @Test
    fun theEveryMoveSwitchNeverSpendsAFreeUseOrATicket() {
        listOf(FeatureId.Eval, FeatureId.TopMoves, FeatureId.MoveReview).forEach { featureId ->
            val turnOn = PaidFeatureRequest.EveryMove(featureId, turningOn = true)
            assertEquals(PaidFeatureUse.OfferUpsell, decidePaidFeatureUse(turnOn, locked(freeUsesLeft = 3, hasTicket = true), button = null))
            assertEquals(PaidFeatureUse.AlreadyAllowed, decidePaidFeatureUse(turnOn, allowed(AllowedVia.Purchase), button = null))
        }
    }

    /** 꺼진 단추(승급 대국 · 엔진이 바쁨 · 무를 수가 없음)로 온 요청은 받지 않는다 — 구독자의 것도, 무료 횟수가 남은 사람의 것도. */
    @Test
    fun aDisabledButtonIsRefusedBeforeAnythingIsSpent() {
        listOf(evalButton, PaidFeatureRequest.ThisMove(FeatureId.TopMoves), PaidFeatureRequest.UndoOnce).forEach { request ->
            listOf(locked(freeUsesLeft = 3, hasTicket = true), allowed(AllowedVia.Purchase)).forEach { status ->
                assertEquals(PaidFeatureUse.Refused, decidePaidFeatureUse(request, status, disabled))
                assertEquals(PaidFeatureUse.Refused, decidePaidFeatureUse(request, status, button = null))
            }
        }
    }

    /** 잠금 테두리 — 이번 탭이 정말 값을 받을 때만. */
    @Test
    fun thePaymentBorderShowsOnlyWhenTheTapCosts() {
        assertTrue(locked().isPaymentNeeded)
        assertTrue(locked(hasTicket = true).isPaymentNeeded)
        assertFalse(locked(freeUsesLeft = 1).isPaymentNeeded)
        assertFalse(locked(isPaidForThisMove = true).isPaymentNeeded)
        assertFalse(locked(isOneShotActive = true).isPaymentNeeded)
        assertFalse(allowed(AllowedVia.AdGrant, freeUsesLeft = 0).isPaymentNeeded)
    }

    @Test
    fun theDisplaysOpenByAccessByAPaidMoveOrByTheEndOfTheGame() {
        val nothing = PaidDisplays(eval = false, topMoves = false, moveReview = false)
        assertEquals(nothing, paidDisplaysFor(isGameEnded = false) { locked(freeUsesLeft = 3, hasTicket = true) })
        assertEquals(
            nothing.copy(eval = true),
            paidDisplaysFor(isGameEnded = false) { featureId -> locked(isOneShotActive = featureId == FeatureId.Eval) },
        )
        // 껐으면 값을 냈더라도 보이지 않는다.
        assertEquals(nothing, paidDisplaysFor(isGameEnded = false) { locked(isPaidForThisMove = true) })
        assertEquals(PaidDisplays(eval = true, topMoves = true, moveReview = true), paidDisplaysFor(isGameEnded = false) { allowed(AllowedVia.Purchase) })
        // 끝난 판의 영역은 누구에게나 — 착수 평가는 그 예외가 없고 1회권도 없다.
        assertEquals(PaidDisplays(eval = true, topMoves = true, moveReview = false), paidDisplaysFor(isGameEnded = true) { locked(isOneShotActive = true) })
    }
}
