package com.worksoc.goaicoach.application

import com.worksoc.goaicoach.application.premium.port.BillingPeriod
import com.worksoc.goaicoach.application.premium.port.PremiumProductInfo
import com.worksoc.goaicoach.application.premium.port.annualSavingsPercentFor
import com.worksoc.goaicoach.application.premium.port.billingPeriodFromIso8601
import com.worksoc.goaicoach.application.premium.port.calculateAnnualSavingsPercent
import com.worksoc.goaicoach.application.premium.port.defaultSelectedPlan
import com.worksoc.goaicoach.application.premium.port.orderSubscriptionPlans
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 결제 주기 파싱 및 연간 할인율 계산 계약(백로그 #159 · 연간 구독 패스).
 *
 * `ProductDetails`는 Play SDK 타입이라 단위 테스트에서 만들 수 없어, `billingOfferToken`과 같은
 * 이유로 **고르는 규칙과 할인율 계산만 떼어 내** 여기서 고정한다.
 */
class PremiumProductInfoTest {

    @Test
    fun playsIso8601BillingPeriodsMapToTheLabelsWeCanSay() {
        assertEquals(BillingPeriod.Monthly, billingPeriodFromIso8601("P1M"))
        assertEquals(BillingPeriod.Yearly, billingPeriodFromIso8601("P1Y"))
        assertEquals(BillingPeriod.Yearly, billingPeriodFromIso8601("P12M"))
        assertEquals(BillingPeriod.Weekly, billingPeriodFromIso8601("P1W"))
        assertEquals(BillingPeriod.Quarterly, billingPeriodFromIso8601("P3M"))
        assertEquals(BillingPeriod.SemiAnnual, billingPeriodFromIso8601("P6M"))
    }

    /**
     * ⚠️ **모르는 주기를 "매월"로 접지 않는다.**
     *
     * 이것이 이 함수의 존재 이유다 — 개월 수로 환산하는 일반 파서를 쓰면 `P45D` 같은 값이
     * 조용히 월로 반올림되고, 앱은 **거짓 고지**를 하게 된다. 구독 고지에서 주기는
     * 가격만큼이나 정책이 요구하는 항목이라(`UiStringsPremiumSubscription.kt`),
     * 모르면 주기를 주장하지 않는 표현으로 물러나야 한다.
     */
    @Test
    fun anUnrecognisedPeriodStaysUnknownInsteadOfCollapsingToMonthly() {
        listOf("P45D", "P2M", "P10D", "", "말도 안 되는 값").forEach { raw ->
            assertEquals(BillingPeriod.Unknown, billingPeriodFromIso8601(raw), "raw=$raw")
        }
        assertEquals(BillingPeriod.Unknown, billingPeriodFromIso8601(null))
    }

    /** Play가 소문자·공백을 섞어 보내도 같은 답이어야 한다. */
    @Test
    fun theParserIsInsensitiveToCaseAndSurroundingSpace() {
        assertEquals(BillingPeriod.Monthly, billingPeriodFromIso8601(" p1m "))
    }

    /** 지역·통화가 달라도 스토어 정가(마이크로 단위)에서 반올림 할인율(%)이 정확히 계산돼야 한다. */
    @Test
    fun annualSavingsPercentMatchesStorePricesAcrossCurrencies() {
        // KRW: ₩3,900 × 12 = ₩46,800 vs ₩29,000 → 38.03% → 38%
        assertEquals(38, calculateAnnualSavingsPercent(3_900_000_000L, 29_000_000_000L))
        // USD: $2.99 × 12 = $35.88 vs $21.99 → 38.71% → 39%
        assertEquals(39, calculateAnnualSavingsPercent(2_990_000L, 21_990_000L))
        // JPY: ¥400 × 12 = ¥4,800 vs ¥2,900 → 39.58% → 40%
        assertEquals(40, calculateAnnualSavingsPercent(400_000_000L, 2_900_000_000L))
    }

    /** 연간이 월간×12보다 싸지 않거나 0/음수면 할인 배지를 띄우지 않도록 null을 돌려야 한다. */
    @Test
    fun nonPositiveOrNonDiscountedAnnualPricesHideTheSavingsBadge() {
        assertNull(calculateAnnualSavingsPercent(3_900_000_000L, 46_800_000_000L))
        assertNull(calculateAnnualSavingsPercent(3_900_000_000L, 50_000_000_000L))
        assertNull(calculateAnnualSavingsPercent(0L, 29_000_000_000L))
        assertNull(calculateAnnualSavingsPercent(3_900_000_000L, 0L))
        assertNull(calculateAnnualSavingsPercent(-1L, 29_000_000_000L))
    }

    /** 월간·연간 두 요금제가 함께 내려올 때만 할인율을 계산하고, 연간 우선으로 정렬·선택한다. */
    @Test
    fun planOrderingAndSavingsExtractionPreferYearlyWhenBothExist() {
        val monthly = PremiumProductInfo(
            formattedPrice = "₩3,900",
            period = BillingPeriod.Monthly,
            priceAmountMicros = 3_900_000_000L,
            basePlanId = "monthly",
        )
        val yearly = PremiumProductInfo(
            formattedPrice = "₩29,000",
            period = BillingPeriod.Yearly,
            priceAmountMicros = 29_000_000_000L,
            basePlanId = "yearly",
        )

        val ordered = orderSubscriptionPlans(listOf(monthly, yearly))
        assertEquals(listOf(yearly, monthly), ordered)
        assertEquals(yearly, defaultSelectedPlan(ordered))
        assertEquals(38, annualSavingsPercentFor(ordered))

        // 연간 요금제가 아직 없으면 단일 월간만 남고 할인율은 null.
        assertNull(annualSavingsPercentFor(listOf(monthly)))
        assertEquals(monthly, defaultSelectedPlan(listOf(monthly)))
    }
}
