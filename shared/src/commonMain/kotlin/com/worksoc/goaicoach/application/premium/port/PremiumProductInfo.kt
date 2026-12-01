package com.worksoc.goaicoach.application.premium.port

import kotlin.math.roundToInt

/**
 * Play/App Store가 말해 주는 **구독 상품의 고지 재료**(백로그 #159).
 *
 * ⚠️ **가격을 문구에 박지 않기 위해 존재한다.** `UiStrings`가 *"Play가 지역/통화별로 다른 값을
 * 보여주는데 앱이 하나를 적어 두면 어긋난다"* 며 금액을 문구에 쓰는 것을 금지해 뒀다(#18).
 * 그래서 구글 정책이 요구하는 **가격·결제 주기** 고지는 런타임 조회로만 채울 수 있다.
 *
 * ⚠️ **만료일은 여기 없다.** Play Billing 클라이언트의 `Purchase`가 주는 것은
 * `purchaseTime`·`purchaseToken`·`isAutoRenewing`·`purchaseState`뿐이고 `expiryTimeMillis`는
 * **Play Developer API(서버)에만** 있다 — 그 사실이 #158이 자체 만료 시계를 접은 직접 이유이고,
 * 다시 여는 것이 #174의 U-44다. 이 타입에 만료일을 **지어내 넣지 말 것.**
 *
 * @param formattedPrice 스토어가 그 사용자의 지역·통화로 이미 포맷한 금액 문자열(`"₩3,900"` 등).
 *   앱이 숫자를 다시 만지지 않는다 — 통화 기호 위치와 자릿수 구분은 나라마다 다르다.
 * @param period 결제 주기. Play는 ISO-8601 기간 문자열로 주므로 [billingPeriodFromIso8601]이 옮긴다.
 * @param priceAmountMicros 스토어가 준 정가(마이크로 단위, 1원 = `1_000_000L`). 월간·연간 두 요금제가
 *   함께 있을 때 **할인율(%)만** 계산하는 재료다 — 앱이 금액 문자열을 새로 만들지 않는다.
 * @param basePlanId 안드로이드 Play 구독 기본 요금제 ID(`"monthly"` · `"yearly"` 등).
 *   `offerToken`은 조회마다 바뀔 수 있어, 실제 결제 시점에 같은 요금제를 안정적으로 고르기 위해 둔다.
 * @param productId iOS App Store 상품 ID(`"premium_basic_monthly"` · `"premium_basic_yearly"` 등).
 */
data class PremiumProductInfo(
    val formattedPrice: String,
    val period: BillingPeriod,
    val priceAmountMicros: Long? = null,
    val basePlanId: String? = null,
    val productId: String? = null,
) {
    /** 사용자가 고른 요금제를 결제 호출에 넘길 식별자로 옮긴다. */
    fun toPlanSelection(): PremiumPlanSelection = PremiumPlanSelection(
        period = period,
        basePlanId = basePlanId,
        productId = productId,
    )
}

/**
 * 사용자가 결제 직전에 고른 **구독 요금제 식별자**.
 *
 * 안드로이드는 [basePlanId](우선) → [period](폴백)로 최신 `ProductDetails`에서 새 `offerToken`을 고르고,
 * iOS는 [productId]로 해당 App Store 상품의 구매 시트를 띄운다.
 */
data class PremiumPlanSelection(
    val period: BillingPeriod,
    val basePlanId: String? = null,
    val productId: String? = null,
)

/**
 * 구독 결제 주기 — 문구가 *"매월"* 이라고 말할 수 있으려면 **Play가 답한 것**이어야 한다.
 *
 * ⚠️ **"어차피 월 구독이니 매월로 박자"를 하지 않는 이유**: 콘솔에서 기본 요금제의 주기를 바꾸거나
 * 연간 요금제를 더하는 날, 앱만 *"매월"* 이라고 말하는 **거짓 고지**가 남는다. 그것이 정확히
 * 구글 정책이 막으려는 것이다.
 */
enum class BillingPeriod {
    Weekly,
    Monthly,
    Quarterly,
    SemiAnnual,
    Yearly,

    /**
     * 우리가 옮길 줄 모르는 주기. ⚠️ **"매월"로 접지 말 것** — 모르면 모른다고 말하고,
     * 문구는 주기를 주장하지 않는 쪽("정기 결제")으로 물러난다.
     */
    Unknown,
}

/**
 * Play의 `ProductDetails.PricingPhase.billingPeriod`(ISO-8601 기간)를 [BillingPeriod]로 옮긴다.
 *
 * ⚠️ **일반 ISO-8601 파서를 쓰지 않는다.** Play 콘솔이 만들 수 있는 주기는 정해진 몇 가지뿐이라
 * 표 하나가 더 정확하고, 무엇보다 **모르는 값을 [BillingPeriod.Unknown]으로 남기는 것이
 * 이 함수의 요점**이다 — 억지로 개월 수로 환산하면 `P45D` 같은 값이 조용히 "매월"이 된다.
 */
fun billingPeriodFromIso8601(raw: String?): BillingPeriod =
    when (raw?.trim()?.uppercase()) {
        "P1W", "P7D" -> BillingPeriod.Weekly
        "P1M" -> BillingPeriod.Monthly
        "P3M" -> BillingPeriod.Quarterly
        "P6M" -> BillingPeriod.SemiAnnual
        "P1Y", "P12M" -> BillingPeriod.Yearly
        else -> BillingPeriod.Unknown
    }

/**
 * 월간 정가 × 12 대비 연간 정가의 **절약률(%)**을 반올림 정수로 계산한다.
 *
 * ⚠️ 통화 기호나 환산 금액 문자열을 만들지 않는다 — **백분율 정수**만 돌려주므로 178개국 모든 통화에서
 * 스토어 실가격과 정확히 일치한다. 연간이 월간×12보다 싸지 않거나 1% 미만이면 `null`을 돌려
 * 거짓 할인 배지가 절대 뜨지 않게 한다.
 */
fun calculateAnnualSavingsPercent(
    monthlyPriceMicros: Long,
    yearlyPriceMicros: Long,
): Int? {
    if (monthlyPriceMicros <= 0L || yearlyPriceMicros <= 0L) return null
    val annualized = monthlyPriceMicros.toDouble() * 12.0
    if (yearlyPriceMicros.toDouble() >= annualized) return null
    val percent = (((annualized - yearlyPriceMicros.toDouble()) / annualized) * 100.0).roundToInt()
    return percent.takeIf { it in 1..99 }
}

/**
 * 스토어가 내려 준 요금제 목록에 월간·연간이 **모두** 있고 가격이 유효할 때만 연간 할인율(%)을 계산한다.
 * 연간 요금제가 아직 스토어에 열리지 않았거나 둘 중 하나가 빠져 있으면 `null`이다.
 */
fun annualSavingsPercentFor(plans: List<PremiumProductInfo>): Int? {
    val monthly = plans.firstOrNull { it.period == BillingPeriod.Monthly }?.priceAmountMicros ?: return null
    val yearly = plans.firstOrNull { it.period == BillingPeriod.Yearly }?.priceAmountMicros ?: return null
    return calculateAnnualSavingsPercent(monthly, yearly)
}

/**
 * 요금제 선택 UI에 보여 줄 순서로 정리한다 — **연간 우선**, 다음 월간, 그 외 주기 순.
 * 같은 주기가 중복되면 먼저 온 항목만 남겨 중복 카드가 생기지 않게 한다.
 */
fun orderSubscriptionPlans(plans: List<PremiumProductInfo>): List<PremiumProductInfo> =
    plans
        .distinctBy { it.period }
        .sortedBy { periodDisplayOrder(it.period) }

/** 요금제 선택 UI의 기본 선택 항목 — 연간이 있으면 연간, 아니면 첫 항목. */
fun defaultSelectedPlan(plans: List<PremiumProductInfo>): PremiumProductInfo? =
    plans.firstOrNull { it.period == BillingPeriod.Yearly } ?: plans.firstOrNull()

private fun periodDisplayOrder(period: BillingPeriod): Int = when (period) {
    BillingPeriod.Yearly -> 0
    BillingPeriod.Monthly -> 1
    BillingPeriod.SemiAnnual -> 2
    BillingPeriod.Quarterly -> 3
    BillingPeriod.Weekly -> 4
    BillingPeriod.Unknown -> 5
}
