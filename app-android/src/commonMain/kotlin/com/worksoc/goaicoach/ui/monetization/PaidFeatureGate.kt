package com.worksoc.goaicoach.ui.monetization

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.worksoc.goaicoach.application.consumable.ConsumableSpendDecision
import com.worksoc.goaicoach.application.premium.state.FeatureId
import com.worksoc.goaicoach.application.premium.state.PaidDisplays
import com.worksoc.goaicoach.application.premium.state.PaidFeatureButton
import com.worksoc.goaicoach.application.premium.state.PaidFeatureRequest
import com.worksoc.goaicoach.application.premium.state.PaidFeatureStatus
import com.worksoc.goaicoach.application.premium.state.PaidFeatureUse
import com.worksoc.goaicoach.application.premium.state.decidePaidFeatureUse
import com.worksoc.goaicoach.application.premium.state.paidDisplaysFor
import com.worksoc.goaicoach.presentation.GameActionButtonRole
import com.worksoc.goaicoach.presentation.GameActionButtonState
import com.worksoc.goaicoach.presentation.GameScreenState
import com.worksoc.goaicoach.ui.foundation.LocalAppPlatform
import com.worksoc.goaicoach.ui.l10n.LocalUiStrings
import com.worksoc.goaicoach.ui.l10n.UiStrings
import com.worksoc.goaicoach.ui.l10n.freeAnalysisUsedToastFor

/**
 * **대국의 유료 기능이 지나는 단 하나의 문**(백로그 #313) — 형세 · 추천 수 · 무르기 · 「매 수마다」 스위치.
 *
 * 무엇이 되는지는 6계층의 [decidePaidFeatureUse]가 정하고, 여기서는 **그 결정을 실행한다**: 무료 횟수·1회권을 쓰고, 「이 수에 값을
 * 냈다」를 적고, 한 줄로 알리고, 구매 안내를 연다. 화면은 이벤트만 보낸다 — 화면을 새로 짜거나 바꿔도 여기를 비켜 갈 길이 없다
 * (`GameUiEventHandlers.runPaidFeature`).
 *
 * ⚠️ **한 번 만들어 계속 쓰고, 볼 값은 [update]로 갈아 끼운다.** 셸의 `::dispatch`는 지역 함수 참조라 늘 `==`이고, 자식 화면이
 * 옛 참조를 붙들 수 있다(함정 67 · 108의 모양) — 그때도 이 객체는 하나라 최신 값을 본다.
 *
 * 다시보기(`ReplayAnalysis`)와 사진 분석(`BoardScan`)은 자기 화면에서 제 원장으로 값을 받는다 — 이 문의 손님이 아니다.
 */
internal class PaidFeatureGate {
    /** 이 문이 보는 지금의 값. */
    class Inputs(
        val premium: PremiumUiState,
        val consumables: ConsumableUiState,
        val moveCount: Int,
        val matchGeneration: Long,
        val actionButtons: List<GameActionButtonState>,
        val strings: UiStrings,
        val showNotice: (message: String, long: Boolean) -> Unit,
    )

    /** 화면이 서기 전에는 `null`이다 — 그동안 온 요청은 받지 않는다(확인할 수 없으면 열지 않는다). */
    private var inputs: Inputs? = null

    // 「매 수마다 보려면 메뉴에서」 안내는 **대국 한 판에 한 번**만 붙는다 — 이미 알린 판의 대국 세대.
    private var hintedGeneration: Long? = null

    var isUpsellVisible by mutableStateOf(false)
        private set

    fun update(next: Inputs) {
        inputs = next
    }

    fun dismissUpsell() {
        isUpsellVisible = false
    }

    fun run(request: PaidFeatureRequest, action: () -> Unit) {
        val now = inputs ?: return
        val featureId = request.featureId
        val consumables = now.consumables
        // 단추로 켠 표시만 「이 수에 값을 냈다」를 적는다 — 무르기는 한 번의 동작이고, 「매 수마다」는 1회성이 아니다.
        val isForThisMove = request is PaidFeatureRequest.ThisMove
        fun showForThisMove() {
            if (isForThisMove) consumables.markOneShot(featureId, now.moveCount)
            action()
        }

        when (val use = decidePaidFeatureUse(request, paidFeatureStatusOf(featureId, now.premium, consumables, now.moveCount), now.buttonFor(featureId))) {
            PaidFeatureUse.Refused -> Unit
            PaidFeatureUse.TurnOff -> {
                if (isForThisMove && consumables.isOneShotActive(featureId)) consumables.clearOneShot(featureId)
                action()
            }
            PaidFeatureUse.ShowAgain -> showForThisMove()
            // 구독자에게도 단추는 1회성이다(2026-08-29 사용자 확정) — 차감이 없을 뿐 동작은 같다. 잔량이 없으니 안내만 남는다.
            PaidFeatureUse.AlreadyAllowed -> {
                showForThisMove()
                if (isForThisMove) now.noticeWithHint(spent = null)
            }
            // ⚠️ 남은 횟수는 쓰기 **전에** 정해져 있다([PaidFeatureUse.SpendFreeUse.leftAfter]) — 쓴 뒤에 읽으면 한 번 적게 말한다.
            is PaidFeatureUse.SpendFreeUse -> if (consumables.useFree(featureId)) {
                showForThisMove()
                val spent = freeAnalysisUsedToastFor(now.strings.language, use.leftAfter)
                if (isForThisMove) now.noticeWithHint(spent) else now.showNotice(spent, false)
            }
            PaidFeatureUse.SpendTicket -> spendTicket(now, featureId, ::showForThisMove)
            PaidFeatureUse.OfferUpsell -> isUpsellVisible = true
        }
    }

    /**
     * 확인 팝업 없이 바로 쓴다(2026-08-29 사용자 재확정) — 오탭 여지가 낮고 비용도 작아 빠른 진행을 택했다. "말없이 쓰지 않는다"는
     * 취지는 쓴 직후 잔량을 알리는 것으로 지킨다.
     */
    private fun spendTicket(now: Inputs, featureId: FeatureId, show: () -> Unit) {
        val ticket = now.consumables.ticketFor(featureId) ?: return
        // ⚠️ 잔량은 판정 결과의 `remaining`(차감 후)을 쓴다 — `consumables`는 이번 재구성 시점의 값이라 `countOf`는 차감 **전** 재고다.
        when (val decision = now.consumables.spend(ticket)) {
            is ConsumableSpendDecision.OutOfStock -> Unit
            is ConsumableSpendDecision.Spent -> {
                show()
                now.noticeWithHint(now.strings.consumableSpentToast(ticket, decision.remaining))
            }
            // 그 사이 프리미엄이 켜져 재고를 안 건드린 경우 — 잔량 문구는 두지 않는다.
            is ConsumableSpendDecision.AllowedWithoutSpending -> {
                show()
                now.noticeWithHint(spent = null)
            }
        }
    }

    /** 잔량과 안내를 **한 토스트로 합친다** — 따로 띄우면 안드로이드가 줄을 세워 첫 사용 때 연달아 두 번 뜬다(2026-08-29 실기 확인). */
    private fun Inputs.noticeWithHint(spent: String?) {
        val hint = strings.everyMoveHint.takeIf { hintedGeneration != matchGeneration }
        hintedGeneration = matchGeneration
        val text = listOfNotNull(spent, hint).joinToString("\n")
        if (text.isNotEmpty()) showNotice(text, hint != null)
    }

    private fun Inputs.buttonFor(featureId: FeatureId): PaidFeatureButton? {
        val role = when (featureId) {
            FeatureId.Eval -> GameActionButtonRole.Eval
            FeatureId.TopMoves -> GameActionButtonRole.TopMoves
            FeatureId.Undo -> GameActionButtonRole.Undo
            FeatureId.MoveReview, FeatureId.BoardScan -> return null
        }
        return actionButtons.firstOrNull { it.role == role }?.let { PaidFeatureButton(enabled = it.enabled, isOn = it.isFilled) }
    }
}

/** 지금의 권한을 답으로 굳힌 사본 — 나중에 물어도 같은 답을 한다. */
internal fun PremiumUiState.withAccessAsDrawn(): PremiumUiState {
    val drawn = FeatureId.entries.associateWith(resolve)
    return copy(resolve = drawn::getValue)
}

/** 이 순간 사용자가 [featureId]에 대해 가진 것 — 문([PaidFeatureGate])과 단추의 잠금 테두리·표시 거르기가 **같은 값**을 본다. */
internal fun paidFeatureStatusOf(
    featureId: FeatureId,
    premium: PremiumUiState,
    consumables: ConsumableUiState,
    moveCount: Int,
): PaidFeatureStatus = PaidFeatureStatus(
    access = premium.resolve(featureId),
    isOneShotActive = consumables.isOneShotActive(featureId),
    isPaidForThisMove = consumables.isPaidForMove(featureId, moveCount),
    freeUsesLeft = consumables.freeUsesRemaining(featureId),
    hasTicket = consumables.ticketFor(featureId) != null,
)

/** 화면 상태에 실어도 되는 유료 표시 — `GoCoachScreenStateAssembler`가 이 답으로 거른다. */
internal fun paidDisplaysOf(
    premium: PremiumUiState,
    consumables: ConsumableUiState,
    moveCount: Int,
    isGameEnded: Boolean,
): PaidDisplays = paidDisplaysFor(isGameEnded) { featureId -> paidFeatureStatusOf(featureId, premium, consumables, moveCount) }

@Composable
internal fun rememberPaidFeatureGate(): PaidFeatureGate = remember { PaidFeatureGate() }

/**
 * [gate]에 지금 값을 채우고 구매 안내 창을 그린다. ⚠️ **프리미엄·1회권 provider 안에 두어야 한다** — 밖이면 기본값(전부 잠김)이 잡힌다.
 * 화면들보다 바깥에 한 번만 둔다: 대국 화면의 단추, ☰ 메뉴와 설정의 스위치가 같은 창을 쓴다.
 */
@Composable
internal fun PaidFeatureGateHost(gate: PaidFeatureGate, screenState: GameScreenState, matchGeneration: Long) {
    // ⚠️ 권한은 **그릴 때의 답**으로 굳혀 넘긴다 — `resolve`는 부를 때마다 시계를 본다. 광고 1시간이 내 차례 도중에 끝나면 단추는 열린
    // 모습 그대로인데(다시 그려질 계기가 없다), 누르는 순간 다시 물으면 그 단추가 무료 횟수나 1회권을 먹는다.
    val premium = LocalPremiumUiState.current.withAccessAsDrawn()
    val consumables = LocalConsumableUiState.current
    val strings = LocalUiStrings.current
    val notice = LocalAppPlatform.current.notice
    SideEffect {
        gate.update(
            PaidFeatureGate.Inputs(
                premium = premium,
                consumables = consumables,
                moveCount = screenState.gameState.moves.size,
                matchGeneration = matchGeneration,
                actionButtons = screenState.actionButtons,
                strings = strings,
                showNotice = { message, long -> notice.show(message, long) },
            ),
        )
    }
    PremiumUpsellDialogHost(visible = gate.isUpsellVisible, onDismiss = gate::dismissUpsell)
}
