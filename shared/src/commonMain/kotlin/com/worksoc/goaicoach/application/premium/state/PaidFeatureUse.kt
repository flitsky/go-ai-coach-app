package com.worksoc.goaicoach.application.premium.state

/**
 * 6계층 — 유료 기능을 쓰려는 **요청 하나**(백로그 #313). 같은 기능이라도 **어디서 눌렀는가**에 따라 값을 치르는 길이 다르다.
 */
sealed interface PaidFeatureRequest {
    val featureId: FeatureId

    /**
     * 대국 화면의 「형세 보기」·「추천 수」 단추 — **이번 한 수 동안의** 표시를 켜고 끈다. 구독자에게도 단추는 1회성이다
     * (2026-08-29 사용자 확정). 켜는지 끄는지는 단추의 지금 모습([PaidFeatureButton.isOn])이 정한다.
     */
    data class ThisMove(override val featureId: FeatureId) : PaidFeatureRequest

    /**
     * 「무르기」 단추 — 켜 두는 표시가 아니라 **한 번의 동작**이다. 그래서 「이 수에 값을 냈다」([OneShotLedger])에 적지 않는다:
     * 적으면 다음 탭이 "끄는 탭"으로 읽혀 값 없이 통과한다(#242). 1회권도 없다.
     */
    data object UndoOnce : PaidFeatureRequest {
        override val featureId: FeatureId get() = FeatureId.Undo
    }

    /**
     * 대국 메뉴·설정의 「매 수마다」 스위치 — 수가 진행돼도 계속 갱신되는 표시라 **1회권도 무료 사용도 쓰지 않는다**.
     * 구독·광고 1시간(캐릭터 특전)으로 열려 있지 않으면 구매 안내뿐이다.
     */
    data class EveryMove(override val featureId: FeatureId, val turningOn: Boolean) : PaidFeatureRequest
}

/** 대국 화면 단추의 지금 모습 — 눌리는가, 켜져 있는가. */
data class PaidFeatureButton(val enabled: Boolean, val isOn: Boolean)

/** 한 기능에 대해 이 순간 사용자가 가진 것 전부. */
data class PaidFeatureStatus(
    val access: FeatureAccess,
    /** 이번 수에 값을 내고 켠 표시가 지금 떠 있다. */
    val isOneShotActive: Boolean,
    /** 이번 수에 이미 값을 냈다 — 껐더라도 참이다(#44). */
    val isPaidForThisMove: Boolean,
    /** 이 판의 무료 사용이 몇 번 남았는가(#228). */
    val freeUsesLeft: Int,
    /** 1회권이 있는가. */
    val hasTicket: Boolean,
) {
    val isAllowed: Boolean get() = access is FeatureAccess.Allowed

    /**
     * 단추를 누르면 값(1회권 · 광고 · 구독)이 드는가 — **잠금 테두리**가 이 답을 쓴다. 이미 값을 낸 표시를 껐다 켜는 탭과 무료 사용이
     * 남은 탭은 값이 없으니 테두리를 두르지 않는다(두르면 "누르면 또 나간다"고 잘못 알린다).
     */
    val isPaymentNeeded: Boolean get() = !isAllowed && !isOneShotActive && !isPaidForThisMove && freeUsesLeft == 0
}

/** [decidePaidFeatureUse]의 답 — 이 요청은 무엇이 되는가. */
sealed interface PaidFeatureUse {
    /** 받지 않는다 — 단추가 꺼져 있다(승급 대국 · 엔진이 바쁨 · 무를 수가 없음). 값도 나가지 않는다. */
    data object Refused : PaidFeatureUse

    /** 끈다 — 늘 무료다. 끄는 데 또 한 장을 받으면 "1회"가 반 번이 된다. */
    data object TurnOff : PaidFeatureUse

    /** 같은 수에서 껐다가 다시 켠다 — 값은 이미 치렀다(#44). */
    data object ShowAgain : PaidFeatureUse

    /** 열려 있다(구독 · 광고 1시간 · 캐릭터 특전 · 출석 보상) — 값 없이 쓴다. */
    data object AlreadyAllowed : PaidFeatureUse

    /** 이 판의 무료 사용 한 번을 쓴다. [leftAfter]는 쓰고 난 뒤 남는 횟수. */
    data class SpendFreeUse(val leftAfter: Int) : PaidFeatureUse

    /** 1회권 한 장을 쓴다. */
    data object SpendTicket : PaidFeatureUse

    /** 구매 안내를 띄운다. 이번 탭은 거기서 멈춘다. */
    data object OfferUpsell : PaidFeatureUse
}

/**
 * 유료 기능 요청이 무엇이 되는지 정하는 **단 한 곳**(백로그 #313) — 예전에는 대국 화면의 단추와 메뉴의 스위치가 제각기 정했다.
 *
 * 차례는 **열려 있음 → 이 판의 무료 사용 → 1회권 → 구매 안내**다(#228 · #242, 사용자 2026-10-08 · 10-09). 순서가 뒤집히면 표가 있는
 * 사람은 무료분을 영영 못 쓰고 표부터 닳는다. 여기서는 **정하기만 한다** — 실제로 쓰고 알리는 일은 부르는 쪽(`PaidFeatureGate`)이 한다.
 *
 * [button]은 대국 화면 단추의 지금 모습이다(「매 수마다」는 보지 않는다). `null`이면 모르는 것이라 받지 않는다.
 */
fun decidePaidFeatureUse(
    request: PaidFeatureRequest,
    status: PaidFeatureStatus,
    button: PaidFeatureButton?,
): PaidFeatureUse = when (request) {
    is PaidFeatureRequest.EveryMove -> when {
        !request.turningOn -> PaidFeatureUse.TurnOff
        status.isAllowed -> PaidFeatureUse.AlreadyAllowed
        else -> PaidFeatureUse.OfferUpsell
    }

    PaidFeatureRequest.UndoOnce ->
        if (button?.enabled != true) PaidFeatureUse.Refused else useOrOffer(status, hasTicket = false)

    is PaidFeatureRequest.ThisMove -> when {
        button?.enabled != true -> PaidFeatureUse.Refused
        status.isOneShotActive -> PaidFeatureUse.TurnOff
        // ⚠️ 끄는 탭은 관문 자체를 건너뛴다(2026-08-30) — 1회성 표시가 만료되고 토글만 켜져 남은 상태에서 표를 먹던 결함이 있었다.
        button.isOn -> PaidFeatureUse.TurnOff
        status.isPaidForThisMove -> PaidFeatureUse.ShowAgain
        else -> useOrOffer(status, hasTicket = status.hasTicket)
    }
}

private fun useOrOffer(status: PaidFeatureStatus, hasTicket: Boolean): PaidFeatureUse = when {
    status.isAllowed -> PaidFeatureUse.AlreadyAllowed
    status.freeUsesLeft > 0 -> PaidFeatureUse.SpendFreeUse(leftAfter = status.freeUsesLeft - 1)
    hasTicket -> PaidFeatureUse.SpendTicket
    else -> PaidFeatureUse.OfferUpsell
}

/**
 * 유료 표시 셋을 **지금 화면에 내보내도 되는가**(백로그 #313) — 화면에 넘기기 전에 이 답으로 거른다. 잠긴 값은 화면 상태에 아예 없다.
 */
data class PaidDisplays(
    /** 영역 표시와 「형세 보기」 단추의 점수. */
    val eval: Boolean,
    val topMoves: Boolean,
    /** 둔 돌의 품질 색(착수 평가). */
    val moveReview: Boolean,
)

/**
 * 형세·추천 수는 **세 길**로 보인다: 열려 있음 / 이번 수에 값을 내고 켬 / 끝난 판(종국의 영역은 누구에게나 보인다).
 * 착수 평가는 1회권도 끝난 판 예외도 없다 — 열려 있을 때만이다.
 */
fun paidDisplaysFor(isGameEnded: Boolean, statusOf: (FeatureId) -> PaidFeatureStatus): PaidDisplays {
    fun mayShow(featureId: FeatureId): Boolean =
        statusOf(featureId).let { status -> status.isAllowed || status.isOneShotActive } || isGameEnded
    return PaidDisplays(
        eval = mayShow(FeatureId.Eval),
        topMoves = mayShow(FeatureId.TopMoves),
        moveReview = statusOf(FeatureId.MoveReview).isAllowed,
    )
}
