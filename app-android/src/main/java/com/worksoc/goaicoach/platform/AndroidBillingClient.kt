package com.worksoc.goaicoach.platform

import android.app.Activity
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.worksoc.goaicoach.application.premium.port.BillingPeriod
import com.worksoc.goaicoach.application.premium.port.PremiumPlanSelection
import com.worksoc.goaicoach.application.premium.port.PremiumProductInfo
import com.worksoc.goaicoach.application.premium.port.PurchaseFailureReason
import com.worksoc.goaicoach.application.premium.port.PurchaseOutcome
import com.worksoc.goaicoach.application.premium.port.PurchasePort
import com.worksoc.goaicoach.application.premium.port.billingPeriodFromIso8601
import com.worksoc.goaicoach.application.premium.port.orderSubscriptionPlans
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * 4계층(External Integration) Extended API 본체 — [PurchasePort]를 실제 Google Play Billing
 * SDK(9.1.0)에 연결하는 어댑터. `AndroidRewardedInterstitialAdClient`와 동일하게 매 호출마다
 * 새로 만들어 쓰는 얇은 래퍼다 — 구매 버튼 1개(명시적 구매) + 앱 시작 시 복원 조회 1번뿐인 이
 * 앱의 사용 패턴상, 연결을 계속 유지하는 대신 매번 연결→작업→종료를 짧게 반복하는 편이
 * `GoCoachApp.kt`에 별도 `remember`로 연결을 들고 있을 필요를 없애준다(상태 훅 예산이 이미
 * 47/47로 여유가 없다 — PREMIUM_MODE.md Step 4 참고). `enableAutoServiceReconnection()`은
 * 이런 단발성 연결에는 의미가 없어 의도적으로 쓰지 않는다.
 *
 * 비소모성(non-consumable/one-time) 상품이라 `consumeAsync`는 쓰지 않는다 — 구매 완료 후
 * [AcknowledgePurchaseParams]로 확인(acknowledge)만 하면 된다(3일 이내 확인하지 않으면 Play가
 * 자동 환불한다).
 */
internal class AndroidBillingClient(
    private val activity: Activity,
    private val productId: String,
    /**
     * `INAPP`(단발 구매) 또는 `SUBS`(구독). ⚠️ **생성자로 올려 둔 것이 요점이다**(#26 착수 순서).
     * 프리미엄은 월 구독으로 가고 봇 캐릭터(#18)는 단발 구매로 남는데 **둘이 이 클래스를 공유한다** —
     * 클래스 안에서 상수로 치환하면 캐릭터 구매가 조용히 깨지고, 그 플래그가 꺼져 있어
     * 테스트로도 드러나지 않는다.
     *
     * ⚠️ **기본값을 없앴다(2026-09-10, #26 ⓕ).** `INAPP` 기본값이 있던 동안 **프리미엄 호출부
     * 넷이 전부 그 기본값을 그냥 썼고**, 그래서 구독은 조회조차 되지 않았다 — 실패가 아니라
     * **조용한 미소유**로 끝나 사용자에게 아무 표시도 남지 않는 종류의 결함이다. 빠뜨릴 수
     * 없게 필수 인자로 둔다. 새 호출부는 자기가 파는 것이 무엇인지 **말해야 한다.**
     */
    private val productType: String,
) : PurchasePort {
    // launchBillingFlow의 결과는 동기 반환값이 아니라 PurchasesUpdatedListener 콜백으로 온다 —
    // 이 리스너는 BillingClient 생성 시 한 번만 등록되므로, 현재 진행 중인 구매 요청의
    // continuation을 여기 담아두고 콜백에서 그것만 재개한다.
    private var pendingPurchaseContinuation: CancellableContinuation<Pair<BillingResult, List<Purchase>?>>? = null

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        val continuation = pendingPurchaseContinuation
        pendingPurchaseContinuation = null
        if (continuation?.isActive == true) {
            continuation.resume(billingResult to purchases)
        }
    }

    override suspend fun purchasePremium(plan: PremiumPlanSelection?): PurchaseOutcome {
        val client = connectOnce() ?: return PurchaseOutcome.NotPurchased(PurchaseFailureReason.BillingUnavailable)
        return try {
            val productDetails = queryProductDetailsOnce(client)
                ?: return PurchaseOutcome.NotPurchased(PurchaseFailureReason.ProductUnavailable)
            // ⚠️ 오퍼 토큰을 꺼내는 자리가 상품 종류마다 **다르다** — 구독은
            // `subscriptionOfferDetails`에 있고 `oneTimePurchaseOfferDetails`는 항상 `null`이다.
            // `offerToken`은 조회마다 새로 발급될 수 있어, 사용자가 고른 `basePlanId`/`period`로
            // 방금 조회한 최신 목록에서 일치하는 토큰을 고른다.
            val offerToken = selectSubscriptionOfferToken(
                productType = productType,
                oneTimeOfferToken = productDetails.oneTimePurchaseOfferDetails?.offerToken,
                candidates = productDetails.toSubscriptionOfferCandidates(),
                plan = plan,
            ) ?: return PurchaseOutcome.NotPurchased(PurchaseFailureReason.ProductUnavailable)
            outcomeFromLaunchedFlow(client, productDetails, offerToken)
        } finally {
            client.endConnection()
        }
    }

    /**
     * ⚠️ **"미소유"와 "확인 못 함"을 갈라서 돌려준다**(#26 착수 순서 1번). 예전에는 조회 실패도
     * [PurchaseFailureReason.NotFound]로 접혀, 진단 로그가 *"소유한 구매 없음"* 이라고 **거짓을
     * 적었다.** 구독에서 강등을 켜면 그 거짓이 곧 유료 구독자의 접근권 박탈이 된다.
     */
    override suspend fun restorePurchases(): PurchaseOutcome {
        val client = connectOnce() ?: return PurchaseOutcome.NotPurchased(PurchaseFailureReason.BillingUnavailable)
        return try {
            when (val query = queryOwnershipOnce(client)) {
                is OwnershipQuery.Owned -> acknowledgeAndResolveOutcome(client, query.purchase)
                OwnershipQuery.NotOwned -> PurchaseOutcome.NotPurchased(PurchaseFailureReason.NotFound)
                is OwnershipQuery.Unknown ->
                    PurchaseOutcome.NotPurchased(PurchaseFailureReason.OwnershipUnknown, query.detail)
            }
        } finally {
            client.endConnection()
        }
    }

    /**
     * 고지에 쓸 가격·주기를 Play에서 읽는다(#159 · 연간 구독 패스) — **결제 플로우를 띄우지 않는다.**
     *
     * 월간·연간처럼 여러 기본 요금제가 열려 있으면 [queryPremiumPlans]가 모두 읽어 오고,
     * 단일 조회([queryPremiumProductInfo])는 그중 대표 항목(연간 우선, 없으면 월간)을 돌려준다.
     */
    override suspend fun queryPremiumProductInfo(): PremiumProductInfo? =
        queryPremiumPlans().firstOrNull()

    override suspend fun queryPremiumPlans(): List<PremiumProductInfo> {
        val client = connectOnce() ?: return emptyList()
        return try {
            val details = queryProductDetailsOnce(client) ?: return emptyList()
            val subscriptionPlans = extractSubscriptionPlans(
                productId = productId,
                candidates = details.toSubscriptionOfferCandidates(),
            )
            if (subscriptionPlans.isNotEmpty()) {
                subscriptionPlans
            } else {
                // 단발 상품(캐릭터)도 같은 어댑터를 쓴다 — 그쪽은 주기가 없다.
                details.oneTimePurchaseOfferDetails?.let { oneTime ->
                    listOf(
                        PremiumProductInfo(
                            formattedPrice = oneTime.formattedPrice,
                            period = BillingPeriod.Unknown,
                            priceAmountMicros = oneTime.priceAmountMicros,
                            productId = productId,
                        ),
                    )
                }.orEmpty()
            }
        } finally {
            client.endConnection()
        }
    }

    private fun ProductDetails.toSubscriptionOfferCandidates(): List<SubscriptionOfferCandidate> =
        subscriptionOfferDetails.orEmpty().mapNotNull { offer ->
            // 프로모션/무료체험 단계가 앞에 붙어도 정가·정규 주기는 마지막 recurring phase에 있다.
            val phase = offer.pricingPhases.pricingPhaseList.lastOrNull() ?: return@mapNotNull null
            SubscriptionOfferCandidate(
                basePlanId = offer.basePlanId,
                offerId = offer.offerId,
                offerToken = offer.offerToken,
                formattedPrice = phase.formattedPrice,
                priceAmountMicros = phase.priceAmountMicros,
                period = billingPeriodFromIso8601(phase.billingPeriod),
            )
        }

    private suspend fun connectOnce(): BillingClient? {
        val client = BillingClient.newBuilder(activity)
            .setListener(purchasesUpdatedListener)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build()
        val connected = suspendCancellableCoroutine { continuation ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    if (continuation.isActive) {
                        continuation.resume(billingResult.responseCode == BillingClient.BillingResponseCode.OK)
                    }
                }

                override fun onBillingServiceDisconnected() {
                    if (continuation.isActive) continuation.resume(false)
                }
            })
        }
        return client.takeIf { connected }
    }

    private suspend fun queryProductDetailsOnce(client: BillingClient): ProductDetails? =
        suspendCancellableCoroutine { continuation ->
            val params = QueryProductDetailsParams.newBuilder()
                .setProductList(
                    listOf(
                        QueryProductDetailsParams.Product.newBuilder()
                            .setProductId(productId)
                            .setProductType(productType)
                            .build(),
                    ),
                )
                .build()
            client.queryProductDetailsAsync(params) { billingResult, queryResult ->
                val details = if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    queryResult.productDetailsList.firstOrNull()
                } else {
                    null
                }
                if (continuation.isActive) continuation.resume(details)
            }
        }

    /**
     * 소유 조회의 **세 갈래**. ⚠️ [NotOwned]와 [Unknown]을 하나의 `null`로 합치지 말 것 —
     * 그 둘을 합쳐 뒀던 것이 #26이 지목한 결함이다.
     */
    private sealed interface OwnershipQuery {
        data class Owned(val purchase: Purchase) : OwnershipQuery
        data object NotOwned : OwnershipQuery
        data class Unknown(val detail: String?) : OwnershipQuery
    }

    private suspend fun queryOwnershipOnce(client: BillingClient): OwnershipQuery =
        suspendCancellableCoroutine { continuation ->
            val params = QueryPurchasesParams.newBuilder()
                .setProductType(productType)
                .build()
            client.queryPurchasesAsync(params) { billingResult, purchases ->
                val query = if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    // Play가 답했다 — 목록에 없으면 그것이 권위 있는 "미소유"다.
                    purchases.firstOrNull { purchase -> productId in purchase.products }
                        ?.let(OwnershipQuery::Owned)
                        ?: OwnershipQuery.NotOwned
                } else {
                    // 물어봤지만 답을 못 얻었다. **미소유가 아니다.**
                    OwnershipQuery.Unknown(billingResult.debugMessage)
                }
                if (continuation.isActive) continuation.resume(query)
            }
        }

    private suspend fun outcomeFromLaunchedFlow(
        client: BillingClient,
        productDetails: ProductDetails,
        offerToken: String,
    ): PurchaseOutcome {
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(productDetails)
                        .setOfferToken(offerToken)
                        .build(),
                ),
            )
            .build()

        val (billingResult, purchases) = suspendCancellableCoroutine { continuation ->
            pendingPurchaseContinuation = continuation
            val launchResult = client.launchBillingFlow(activity, flowParams)
            if (launchResult.responseCode != BillingClient.BillingResponseCode.OK) {
                pendingPurchaseContinuation = null
                if (continuation.isActive) continuation.resume(launchResult to null)
            }
        }

        if (billingResult.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            // 로컬 상태가 Play의 실제 소유 여부와 어긋나 있던 경우(예: 개발자 테스트 토글로
            // 초기화된 뒤 재구매를 시도) — 에러로 보여주지 않고 기존 소유권을 그대로 조회해
            // 정상 활성화로 처리한다.
            val owned = (queryOwnershipOnce(client) as? OwnershipQuery.Owned)?.purchase
            return if (owned != null) acknowledgeAndResolveOutcome(client, owned) else PurchaseOutcome.Purchased
        }

        val purchase = purchases?.firstOrNull { purchase -> productId in purchase.products }
        return when {
            billingResult.responseCode == BillingClient.BillingResponseCode.USER_CANCELED ->
                PurchaseOutcome.NotPurchased(PurchaseFailureReason.UserCancelled)
            billingResult.responseCode != BillingClient.BillingResponseCode.OK || purchase == null ->
                PurchaseOutcome.NotPurchased(PurchaseFailureReason.PurchaseError, billingResult.debugMessage)
            else -> acknowledgeAndResolveOutcome(client, purchase)
        }
    }

    private suspend fun acknowledgeAndResolveOutcome(client: BillingClient, purchase: Purchase): PurchaseOutcome {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) {
            return PurchaseOutcome.NotPurchased(PurchaseFailureReason.Pending)
        }
        if (purchase.isAcknowledged) return PurchaseOutcome.Purchased

        val ackResult = suspendCancellableCoroutine { continuation ->
            val params = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            client.acknowledgePurchase(params) { billingResult ->
                if (continuation.isActive) continuation.resume(billingResult)
            }
        }
        return if (ackResult.responseCode == BillingClient.BillingResponseCode.OK) {
            PurchaseOutcome.Purchased
        } else {
            PurchaseOutcome.NotPurchased(PurchaseFailureReason.PurchaseError, ackResult.debugMessage)
        }
    }
}

/**
 * 상품 종류에 맞는 오퍼 토큰을 고른다. **순수 함수라 테스트로 고정한다** —
 * `ProductDetails`는 Play SDK 타입이라 단위 테스트에서 만들 수 없어, 고르는 규칙만 떼어 냈다.
 *
 * ⚠️ **구독에서 `oneTimePurchaseOfferDetails`를 보면 언제나 `null`이다.** 그대로 두면 구독이
 * "상품 없음"으로 조용히 실패한다 — 콘솔이 막혀 실기로 못 밟아 보는 지금은 이 테스트가
 * 그 실패를 막는 유일한 장치다(#26).
 *
 * 구독 오퍼가 여러 개면 **첫 번째**를 쓴다. 이 앱의 구독은 월 1종 단일 오퍼이므로 충분하고,
 * 오퍼가 늘어나면 그때 고르는 규칙을 여기서 정하면 된다.
 */
internal fun billingOfferToken(
    productType: String,
    oneTimeOfferToken: String?,
    subscriptionOfferTokens: List<String>,
): String? =
    if (productType == BillingClient.ProductType.SUBS) {
        subscriptionOfferTokens.firstOrNull()
    } else {
        oneTimeOfferToken
    }

/**
 * Play `ProductDetails.SubscriptionOfferDetails`에서 테스트 가능한 순수 필드만 추린 후보.
 * `ProductDetails`를 단위 테스트에서 만들 수 없어 요금제 추출·토큰 선택 규칙을 순수 함수로 고정한다.
 */
internal data class SubscriptionOfferCandidate(
    val basePlanId: String?,
    val offerId: String?,
    val offerToken: String,
    val formattedPrice: String,
    val priceAmountMicros: Long,
    val period: BillingPeriod,
)

/**
 * 여러 구독 오퍼에서 기본 요금제(`offerId == null`)를 우선으로 주기당 하나씩 추려 정렬한다.
 */
internal fun extractSubscriptionPlans(
    productId: String,
    candidates: List<SubscriptionOfferCandidate>,
): List<PremiumProductInfo> {
    val preferredPerPeriod = candidates
        .groupBy { it.period }
        .values
        .map { group -> group.firstOrNull { it.offerId == null } ?: group.first() }
        .map { candidate ->
            PremiumProductInfo(
                formattedPrice = candidate.formattedPrice,
                period = candidate.period,
                priceAmountMicros = candidate.priceAmountMicros,
                basePlanId = candidate.basePlanId,
                productId = productId,
            )
        }
    return orderSubscriptionPlans(preferredPerPeriod)
}

/**
 * 사용자가 고른 요금제([plan])에 맞는 최신 `offerToken`을 고른다.
 *
 * - `plan == null`: 가격 조회 실패 등으로 요금제를 못 고른 상태 — 기존 [billingOfferToken] 규칙으로 폴백.
 * - `plan != null`: `basePlanId` 완전 일치(우선) → `period` 일치(폴백) 순으로 기본 요금제 오퍼를 찾는다.
 *   둘 다 없으면 다른 주기의 요금제로 몰래 결제하지 않도록 `null`([PurchaseFailureReason.ProductUnavailable])을 돌려준다.
 */
internal fun selectSubscriptionOfferToken(
    productType: String,
    oneTimeOfferToken: String?,
    candidates: List<SubscriptionOfferCandidate>,
    plan: PremiumPlanSelection?,
): String? {
    if (productType != BillingClient.ProductType.SUBS) {
        return billingOfferToken(productType, oneTimeOfferToken, emptyList())
    }
    if (plan == null) {
        return candidates.firstOrNull { it.offerId == null }?.offerToken
            ?: billingOfferToken(productType, oneTimeOfferToken, candidates.map { it.offerToken })
    }
    val byBasePlan = plan.basePlanId?.let { targetBasePlan ->
        val matches = candidates.filter { it.basePlanId == targetBasePlan }
        matches.firstOrNull { it.offerId == null } ?: matches.firstOrNull()
    }
    if (byBasePlan != null) return byBasePlan.offerToken
    val byPeriod = candidates.filter { it.period == plan.period }
    return (byPeriod.firstOrNull { it.offerId == null } ?: byPeriod.firstOrNull())?.offerToken
}
