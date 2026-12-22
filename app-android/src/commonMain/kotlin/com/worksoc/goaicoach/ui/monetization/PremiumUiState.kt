package com.worksoc.goaicoach.ui.monetization

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.worksoc.goaicoach.application.consumable.ConsumableCatalog
import com.worksoc.goaicoach.application.consumable.ConsumableSpendDecision
import com.worksoc.goaicoach.application.diagnostic.DiagnosticEventLogPort
import com.worksoc.goaicoach.application.premium.app.buildPremiumDeactivatedDiagnosticEvent
import com.worksoc.goaicoach.application.premium.app.runPremiumFeatureClaim
import com.worksoc.goaicoach.application.premium.app.saveMergingClaimedFeatures
import com.worksoc.goaicoach.application.premium.port.AdRewardFailureReason
import com.worksoc.goaicoach.application.premium.port.AdRewardOutcome
import com.worksoc.goaicoach.application.premium.port.PremiumPlanSelection
import com.worksoc.goaicoach.application.premium.port.PremiumProductInfo
import com.worksoc.goaicoach.application.premium.port.PremiumStateStorePort
import com.worksoc.goaicoach.application.premium.port.PurchaseFailureReason
import com.worksoc.goaicoach.application.premium.port.PurchaseOutcome
import com.worksoc.goaicoach.application.premium.state.FeatureAccess
import com.worksoc.goaicoach.application.premium.state.FeatureAccessPolicy
import com.worksoc.goaicoach.application.premium.state.FeatureId
import com.worksoc.goaicoach.application.premium.state.MatchInPlay
import com.worksoc.goaicoach.application.premium.state.PremiumSource
import com.worksoc.goaicoach.application.premium.state.PremiumState
import com.worksoc.goaicoach.application.premium.state.decideStaleSubscriptionDowngrade
import com.worksoc.goaicoach.application.premium.state.staleDowngradeMayApply
import com.worksoc.goaicoach.application.time.currentEpochMillis
import com.worksoc.goaicoach.platform.AppForegroundEvents
import com.worksoc.goaicoach.platform.AppMonetization
import com.worksoc.goaicoach.ui.designsystem.AppElevation
import com.worksoc.goaicoach.ui.designsystem.AppRadius
import com.worksoc.goaicoach.ui.designsystem.AppSpacing
import com.worksoc.goaicoach.ui.foundation.FeatureFlags
import com.worksoc.goaicoach.ui.foundation.LocalAppPlatform
import com.worksoc.goaicoach.ui.guide.GuideBlockingOverlays
import com.worksoc.goaicoach.ui.l10n.LocalUiStrings
import com.worksoc.goaicoach.ui.l10n.premiumStaleSubscriptionBodyFor
import com.worksoc.goaicoach.ui.l10n.premiumStaleSubscriptionTitleFor
import com.worksoc.goaicoach.ui.l10n.purchaseFailureMessageFor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 화면 트리 전역에서 읽는 프리미엄 상태. [LocalUiStrings]와 동일한 방식으로
 * `CompositionLocalProvider`를 통해 공급되며, 개별 화면/버튼은 이 값만 읽으면 된다.
 *
 * [isActive]는 [isPurchased](영구)이거나 만료 전 광고 시청 부여(부여 시점부터 1시간,
 * [activateAdGrant]) 상태일 때 true다 — 실제 게이팅 판정은 항상 이 값을 쓴다. 광고 시청
 * 활성화는 특정 대국(매치)에 묶이지 않는다 — 그 1시간 동안 대국을 몇 판을 새로 시작하든
 * 시간이 남아 있으면 계속 유효하다. [isPurchased]는 그중 "영구 구매" 소스인지만 별도로
 * 구분한다(설정 화면의 개발자 테스트 토글 표시용).
 *
 * [activateAdGrant]는 실제 AdMob 리워드 광고를 로드/노출하고, 시청 완료(보상 획득) 콜백
 * 안에서만 프리미엄을 활성화한다(PREMIUM_MODE.md Step 3) — 로드 실패/중도 이탈 시
 * 상태를 바꾸지 않고 [AdRewardOutcome.NotRewarded]를 반환하므로, 호출부([PremiumUpsellDialogHost])가
 * 그 경우 일반 모드 유지 안내를 띄운다. [purchasePremium]은 실제 Google Play Billing 구매
 * 플로우를 띄우고, 구매 완료(및 확인/acknowledge) 후에만 프리미엄을 영구 활성화한다
 * (PREMIUM_MODE.md Step 4) — 취소/실패 시 상태를 바꾸지 않고 [PurchaseOutcome.NotPurchased]를
 * 반환한다. [setPurchased]는 실제 결제 없이 영구 활성화 상태를 즉시 켜고 끄는 QA 전용 스텁으로
 * 남겨둔다 — 설정 화면의 "개발자 테스트" 토글(`BuildConfig.DEBUG` 게이팅)이 이 함수를 쓴다.
 *
 * [adGrantExpiresAtMillis]는 광고 시청 기반 활성화(AdGrant)일 때만 만료 시각(부여 시각 +
 * 1시간)을 담고, 영구 구매거나 비활성 상태면 `null`이다 — 화면에서 "남은 시간" 카운트다운을
 * 표시할지, 아니면(영구) 별도 표식을 쓸지 이 값의 null 여부만으로 분기할 수 있게 한다.
 * 실제 카운트다운(초 단위 재계산)은 이 값을 읽는 화면(예: [GameSetupLobby]) 쪽에서
 * 자체적으로 tick을 돌며 계산한다 — `GoCoachApp.kt`는 상태 훅 예산이 빠듯해 여기서는
 * 만료 시각만 그대로 넘겨준다.
 *
 * [resolve]는 기능별 게이팅 판정이다(`application/premium/state/FeatureAccessPolicy.kt`, 6계층에
 * 위임) — 화면은 더 이상 `isActive`/클레임 여부를 직접 조합해 판정하지 않고, 이 함수 하나가
 * 돌려주는 [FeatureAccess]([FeatureAccess.Allowed]/[FeatureAccess.Locked])만 보고 분기한다.
 * ⚠️ **[claim]을 지금 부르는 UI는 하나도 없다**(백로그 #66, 2026-09-03). 유일한 호출부였던
 * 인게임 무르기 "영구 활성화" 팝업을 제거했기 때문이다 — 무르기의 영구 해금은 이제 **3일차 출석
 * 보상**뿐이고, 그쪽은 이 함수가 아니라 `runAttendanceRewardGrant`를 지나 같은
 * `runPremiumFeatureClaim`에 닿는다. **원장([PremiumState.claimedFeatures])은 그대로 살아 있고**
 * 판정도 그것을 읽으므로, 클레임 축이 필요한 기능이 다시 생기면 이 자리를 쓰면 된다.
 *
 * [claim]은 클레임 가능한 기능([FeatureId], 지금은 무르기뿐)을 영구 클레임 원장에 추가한다 —
 * 초도 발행 "무르기 무료 클레임" 그랜드파더링(GOOGLE_PLAY_LAUNCH_PLAN.md 3장)용으로, 한 번
 * 클레임하면 이후 그 기능의 기본 정책이 바뀌어도 계속 무료다.
 */
internal data class PremiumUiState(
    val isActive: Boolean = false,
    /**
     * ⚠️ **이 값을 지금 읽는 화면은 없다**(백로그 #78) — 유일한 독자였던 개발자 영구 활성화
     * 토글을 없앴다. 남겨 둔 이유는 #26이 구독 전환 시 *"지금 유효한가"* 와 *"어느 소스인가"* 를
     * 갈라 볼 자리가 필요해서다. [isActive]가 게이팅의 정본이고 이쪽은 소스 구분일 뿐이다.
     */
    val isPurchased: Boolean = false,
    val adGrantExpiresAtMillis: Long? = null,
    val resolve: (FeatureId) -> FeatureAccess = { FeatureAccess.Locked(emptySet()) },
    val activateAdGrant: suspend () -> AdRewardOutcome = {
        AdRewardOutcome.NotRewarded(AdRewardFailureReason.Unavailable)
    },
    val purchasePremium: suspend (PremiumPlanSelection?) -> PurchaseOutcome = {
        PurchaseOutcome.NotPurchased(PurchaseFailureReason.Unavailable)
    },
    /** 사용자가 누른 「구매 복원」(App Store 결제 화면만 — #296). 시작 때의 조용한 복원은 [PremiumPurchaseRestoreEffect]가 따로 한다. */
    val restorePurchases: suspend () -> PurchaseOutcome = {
        PurchaseOutcome.NotPurchased(PurchaseFailureReason.Unavailable)
    },
    /**
     * **광고를 본 것으로 상정해** 프리미엄 1시간을 부여한다 — 개발자 테스트 2차 전용(백로그 #78).
     *
     * ⚠️ 이전에는 `setPurchased(Boolean)`이 **영구 활성화**(`PremiumSource.Purchase`)를 켜고 끄는
     * 스텁이었다. 그것을 없앤 이유는 #26이 프리미엄을 **월간 정기 구독**으로 옮기면서 판정
     * 기준이 *"영구히 샀는가"* 가 아니라 ***"지금 유효한가"*** 로 바뀌기 때문이다 — 사라질 상태를
     * 계속 테스트하게 두지 않는다(2026-09-03 사용자 결정).
     * · ⚠️ **`PremiumSource.Purchase` 상수 자체는 지우지도 개명하지도 않았다**(함정 1번) —
     *   #26이 그 이름을 유지한 채 의미만 "구독 유효"로 바꾸기로 확정했다. 없앤 것은 **토글**이다.
     *
     * ⚠️ **토글이 아니라 버튼인 이유**: 1시간 부여는 껐다 켜는 **상태**가 아니라 **사건**이다.
     * Switch로 두면 "끄기"가 무엇을 뜻하는지 정의되지 않는다(만료를 앞당기는 것인가, 소스를
     * 지우는 것인가). 남은 시간은 [adGrantExpiresAtMillis]가 말해 준다.
     */
    val simulateAdGrant: () -> Unit = {},
    /**
     * 저장소를 다시 읽어 화면이 든 사본을 맞춘다(백로그 #80).
     *
     * ⚠️ **화면 밖에서 프리미엄 저장소를 바꾸는 경로가 생길 때마다 필요하다.** 재고에 대해
     * `ConsumableUiState.refresh`가, 컬렉션에 대해 `BotCharacterUiState.refresh`가 하는 일과 같다 —
     * 개발자 2차의 "정식 출시 초기화 다시 실행"이 이 저장소를 통째로 지우므로, 이 통로가 없으면
     * 지워진 프리미엄이 화면에는 살아 있는 것으로 남는다(#65가 같은 함정을 밟았다).
     */
    val reload: () -> Unit = {},
    val claim: (FeatureId) -> Unit = {},
)

internal val LocalPremiumUiState = staticCompositionLocalOf { PremiumUiState() }

/**
 * [PremiumUiState]의 배선 본체. `GoCoachApp.kt`는 라인/상태 훅 예산이 빠듯해
 * ([PremiumPurchaseGlue.kt]와 같은 이유) 이 조립을 여기로 뺐다 — 호출부는 현재
 * [premiumState]와 "바뀌면 이렇게 반영해 달라"는 [onStateChanged]만 넘긴다.
 *
 * 상태를 저장할 때 호출부가 메모리에 들고 있던 [PremiumState.claimedFeatures]를 그대로
 * 이어붙이지 않고 저장소에 남아 있는 집합과 합친다([saveMergingClaimedFeatures]) — **출석 Claim이
 * 이 화면 밖에서 원장에 쓴 것**을 이 화면의 저장이 지워버리지 않게 하기 위함이다.
 * 같은 이유로 [PremiumUiState.claim]도 UI에 규칙을 두지 않고 application 계층의
 * [runPremiumFeatureClaim]에 위임한다 — 출석 지급이 지나는 함수와 동일한 경로다.
 *
 * ⚠️ 예전에는 여기 *"출석 **1일차** 보상처럼 Compose 트리 밖(**Application 코루틴**)에서 지급된"*
 * 이라고 적혀 있었는데 **둘 다 사실이 아니게 됐다**(2026-09-03 정정, 백로그 #67): 회차는
 * **3일차**로 옮겨졌고(#55), 지급은 Application 코루틴이 아니라 **`AttendanceRewardClaimDialog`의
 * Claim**이 한다(#14로 자동 지급이 없어졌다). **합치는 이유 자체는 그대로 유효하다** — 그 다이얼로그도
 * 이 화면의 `premiumState`와는 별개로 저장소에 직접 쓰기 때문이다(백로그 #65가 그 반대 방향을 뚫었다).
 */
internal fun buildPremiumUiState(
    premiumState: PremiumState,
    store: PremiumStateStorePort,
    monetization: AppMonetization,
    diagnosticEventLog: DiagnosticEventLogPort,
    characterPerkActive: Boolean,
    onStateChanged: (PremiumState) -> Unit,
): PremiumUiState = PremiumUiState(
    // 재구성 시점의 현재 시각으로 매번 평가한다(별도 tick 없이, 대국 중 재구성이 충분히 잦아 문제없음).
    isActive = premiumState.isActive(nowMillis = currentEpochMillis()),
    isPurchased = premiumState.source == PremiumSource.Purchase,
    adGrantExpiresAtMillis = premiumState.adGrantStartedAtMillis?.plus(PremiumState.AdGrantDurationMillis),
    // 구매 특전(#18)을 **여기 한 곳에서** 접는다. 인게임 게이팅이 전부 이 람다를 지나므로
    // (`PaidFeatureGate`의 형세 보기·추천 수), 호출부를 하나도 고치지 않고 "지금 상대가 내가 산
    // 캐릭터면 열린다"가 성립한다 — 8.3절 1번이 걱정하던 "호출부 전부가 바뀐다"를 피한 자리다.
    resolve = { featureId ->
        FeatureAccessPolicy.resolve(featureId, premiumState, currentEpochMillis(), characterPerkActive)
    },
    reload = { onStateChanged(store.load()) },
    simulateAdGrant = {
        // ⚠️ 광고를 띄우는 한 걸음만 건너뛰고 **보상 루틴은 그대로** 탄다 — 그래야 이 버튼이
        // 테스트하려던 것(보상 유입 + 1시간 활성화)을 실제로 테스트한다.
        simulatePremiumAdGrant(diagnosticEventLog, premiumState)?.let { next ->
            onStateChanged(store.saveMergingClaimedFeatures(next))
        }
    },
    purchasePremium = { plan ->
        val (outcome, nextState) = monetization.performPremiumPurchase(diagnosticEventLog, plan)
        nextState?.let { onStateChanged(store.saveMergingClaimedFeatures(it)) }
        outcome
    },
    restorePurchases = {
        val (outcome, nextState) = monetization.performPremiumPurchaseUserRestore(diagnosticEventLog, premiumState)
        nextState?.let { onStateChanged(store.saveMergingClaimedFeatures(it)) }
        outcome
    },
    activateAdGrant = {
        val (outcome, nextState) = monetization.performPremiumAdGrant(diagnosticEventLog, premiumState)
        nextState?.let { onStateChanged(store.saveMergingClaimedFeatures(it)) }
        outcome
    },
    claim = { featureId -> runPremiumFeatureClaim(featureId, store)?.let(onStateChanged) },
)

/**
 * "프리미엄 기능 켜기" 업셀 팝업. [FeatureFlags.isPurchaseEnabled]가 켜져 있으면 3지선다
 * (영구 활성화(결제)/광고 보고 1시간 켜기/아니요), 꺼져 있으면(2026-08-09 결정, 결제 없이 간결하게
 * 출시) 결제 버튼이 숨겨져 광고 보고 1시간 켜기/아니요 2지선다가 된다.
 * 홈 화면 대국 시작 시와 인게임 중 잠긴 프리미엄 버튼 탭 시, 두 지점에서 공통으로 재사용한다.
 *
 * [isAdGrantInProgress]/[isPurchaseInProgress] 중 하나라도 true인 동안(광고 로드~노출~시청
 * 완료 판정까지, 또는 구매 플로우 진행 중)은 세 버튼을 모두 비활성화하고 진행 중인 선택지
 * 자리에만 진행 표시를 보여준다 — 끝나기 전에 다른 선택지로 바꾸거나 중복 탭하는 것을 막는다.
 * 같은 이유로 뒤로가기/바깥 탭으로 닫는 것도 막는다 — 이 시점에 닫으면
 * [PremiumUpsellDialogHost]의 코루틴 스코프가 취소되어 이미 화면에 떠 있는 실제 광고/결제
 * 플로우(별도 Activity)의 결과를 영영 반영하지 못하게 된다.
 */
@Composable
internal fun PremiumUpsellDialog(
    onSelectPurchase: () -> Unit,
    onSelectAdGrant: () -> Unit,
    onDismiss: () -> Unit,
    isAdGrantInProgress: Boolean = false,
    isPurchaseInProgress: Boolean = false,
    errorMessage: String? = null,
    // '광고 스킵권'을 보유했을 때만 채워지는 네 번째 선택지 — 광고를 보지 않고 같은 1시간
    // 프리미엄을 켠다(킥오프 플랜 4.5절). 보유량이 0이면 null이라 버튼 자체가 뜨지 않는다.
    adSkipTicketCount: Int = 0,
    onSelectAdSkipTicket: (() -> Unit)? = null,
    // 구독 고지(가격·주기·자동갱신·해지 경로)를 그릴 재료(#159 · 연간 구독 패스). 결제 버튼이 숨겨져 있으면
    // 그리지 않으므로 기본값으로 둬도 된다.
    productInfo: PremiumProductInfoState = PremiumProductInfoState.Loading,
    onSelectPlan: (PremiumProductInfo) -> Unit = {},
    // App Store 「구매 복원」이 구독을 찾았을 때(iOS만 — 결제가 끝났을 때와 같게 닫고 다음으로 간다).
    onRestored: () -> Unit = {},
) {
    val strings = LocalUiStrings.current
    var isRestoring by remember { mutableStateOf(false) }
    val isAnyInProgress = isAdGrantInProgress || isPurchaseInProgress || isRestoring
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = !isAnyInProgress,
            dismissOnClickOutside = !isAnyInProgress,
        ),
    ) {
        Surface(
            shape = RoundedCornerShape(AppRadius.Corner16),
            tonalElevation = AppElevation.Level2,
        ) {
            // ⚠️ **본문을 스크롤 가능하게 둔다**(#159). 선택지가 최대 넷인 팝업에 구독 고지
            // 세 줄이 더해졌다 — 글꼴 배율 1.3에 긴 언어(영어)가 겹치면 작은 화면에서 아래
            // 버튼이 밀려 나간다. 고정 높이를 주는 대신 넘칠 때만 스크롤되게 한다(함정 9).
            Column(
                modifier = Modifier
                    .padding(AppSpacing.Space24)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = strings.premiumUpsellTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = strings.premiumUpsellMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = AppSpacing.Space8, bottom = AppSpacing.Space20),
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(bottom = AppSpacing.Space12),
                    )
                }
                if (onSelectAdSkipTicket != null && adSkipTicketCount > 0) {
                    Button(
                        onClick = onSelectAdSkipTicket,
                        enabled = !isAnyInProgress,
                        modifier = Modifier.fillMaxWidth().padding(bottom = AppSpacing.Space8),
                    ) {
                        Text(strings.premiumUpsellUseTicketLabel(adSkipTicketCount))
                    }
                }
                Button(
                    onClick = onSelectAdGrant,
                    enabled = !isAnyInProgress,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isAdGrantInProgress) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = LocalContentColor.current,
                        )
                    } else {
                        Text(strings.premiumUpsellAdGrantOption)
                    }
                }
                if (FeatureFlags.isPurchaseEnabled) {
                    PremiumPlanSelector(
                        productInfo = productInfo,
                        enabled = !isAnyInProgress,
                        onSelectPlan = onSelectPlan,
                        modifier = Modifier.padding(top = AppSpacing.Space16),
                    )
                    // ⚠️ **구글 정책이 요구하는 고지는 결제 버튼과 같은 자리에 있어야 한다.**
                    // 마이페이지 카드가 1.5줄이라 상세를 못 담는 대신, 결제가 실제로 시작되는
                    // 두 지점(여기와 `PremiumSubscribeDialog`)은 **같은 블록**을 그린다 —
                    // 두 곳에 각각 문장을 쓰면 언젠가 한쪽만 고쳐져 어긋난다.
                    PremiumSubscriptionNoticeBlock(
                        productInfo = productInfo,
                        modifier = Modifier.padding(top = AppSpacing.Space12, bottom = AppSpacing.Space8),
                        restoreEnabled = !isAdGrantInProgress && !isPurchaseInProgress,
                        onRestoreBusyChange = { isRestoring = it },
                        onRestored = onRestored,
                    )
                    OutlinedButton(
                        onClick = onSelectPurchase,
                        enabled = !isAnyInProgress,
                        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.Space8),
                    ) {
                        if (isPurchaseInProgress) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = LocalContentColor.current,
                            )
                        } else {
                            Text(strings.premiumUpsellPurchaseOption)
                        }
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !isAnyInProgress,
                    modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.Space4),
                ) {
                    Text(strings.no)
                }
            }
        }
    }
}

/**
 * [PremiumUpsellDialog]의 3가지 선택지가 실제로 무엇을 하는지(결제는 실제 Google Play Billing
 * 구매 플로우를 띄우고 완료 시에만 활성화, 광고 시청은 실제 AdMob 리워드 광고를 로드/노출하고
 * 시청 완료 시에만 활성화, 아니요는 그냥 닫기)를 한 곳에 모아, 호출부(`GameSetupLobby.kt`/
 * `PaidFeatureGate.kt`/`ReplayAnalysis.kt`/`BoardScanScreen.kt`)가 각자 복붙하지 않게 한다. 각 호출부는 `visible`
 * 표시 여부만 로컬 상태로 들고, 닫힘 처리만 [onDismiss]로 넘기면 된다. [onAnyChoice]는 홈
 * 화면처럼 선택과 무관하게 항상 다음 화면으로 진행해야 하는 경우에만 쓴다.
 */
@Composable
internal fun PremiumUpsellDialogHost(
    visible: Boolean,
    onDismiss: () -> Unit,
    onAnyChoice: () -> Unit = {},
) {
    if (!visible) return
    val premium = LocalPremiumUiState.current
    val consumables = LocalConsumableUiState.current
    val strings = LocalUiStrings.current
    val scope = rememberCoroutineScope()
    var isAdGrantInProgress by remember { mutableStateOf(false) }
    var isPurchaseInProgress by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // ⚠️ 결제 버튼이 숨겨져 있으면 **조회하지 않는다** — 고지를 그릴 일이 없는데 billing
    // 연결을 맺을 이유가 없다. `isPurchaseEnabled`는 빌드 상수라 이 분기로 컴포지션 구조가
    // 흔들리지 않는다.
    val planPicker = if (FeatureFlags.isPurchaseEnabled) {
        rememberPremiumPlanPickerState()
    } else {
        null
    }

    PremiumUpsellDialog(
        productInfo = planPicker?.productInfo ?: PremiumProductInfoState.Loading,
        onSelectPlan = { plan -> planPicker?.onSelectPlan?.invoke(plan) },
        onRestored = {
            onDismiss()
            onAnyChoice()
        },
        adSkipTicketCount = consumables.countOf(ConsumableCatalog.PremiumOnce),
        onSelectAdSkipTicket = {
            // 광고를 보지 않고 같은 1시간 프리미엄을 켠다 — 차감/활성화 판정은 6계층
            // (decideConsumableSpend)이 하고, 여기서는 결과에 따라 팝업만 닫는다.
            errorMessage = null
            if (consumables.spend(ConsumableCatalog.PremiumOnce) is ConsumableSpendDecision.Spent) {
                onDismiss()
                onAnyChoice()
            }
        },
        isAdGrantInProgress = isAdGrantInProgress,
        isPurchaseInProgress = isPurchaseInProgress,
        errorMessage = errorMessage,
        onSelectPurchase = {
            // 탭 즉시 활성화하지 않는다 — 실제 구매 플로우 완료(및 확인/acknowledge) 후에만
            // premium.purchasePremium()이 실제로 상태를 바꾼다(PREMIUM_MODE.md Step 4).
            // 취소/실패 시에는 일반 모드를 유지한 채 다이얼로그 안에 인라인으로 안내하고
            // 팝업은 닫지 않아, 바로 재시도하거나 다른 선택지를 고를 수 있게 한다 — 토스트는
            // 다이얼로그가 떠 있는 동안 가려지거나 놓치기 쉬워 인라인 메시지로 대체했다
            // (activateAdGrant와 동일한 패턴).
            errorMessage = null
            isPurchaseInProgress = true
            scope.launch {
                val outcome = premium.purchasePremium(planPicker?.selectedPlan?.toPlanSelection())
                isPurchaseInProgress = false
                when (outcome) {
                    PurchaseOutcome.Purchased -> {
                        onDismiss()
                        onAnyChoice()
                    }
                    // ⚠️ **취소에는 아무 말도 하지 않는다**(#178) — 스스로 그만둔 사람에게
                    //   오류 문구를 띄우던 것이 이 갈래의 이유다. 사유별 문구는 두 결제 지점이 공유한다.
                    is PurchaseOutcome.NotPurchased -> {
                        errorMessage = purchaseFailureMessageFor(outcome, strings)
                    }
                }
            }
        },
        onSelectAdGrant = {
            // 탭 즉시 활성화하지 않는다 — 광고 시청 완료(보상 획득) 콜백 안에서만
            // premium.activateAdGrant()가 실제로 상태를 바꾼다. 로드 실패/중도 이탈 시에는
            // 일반 모드를 유지한 채 다이얼로그 안에 인라인으로 안내하고 팝업은 닫지 않아,
            // 바로 재시도하거나 다른 선택지를 고를 수 있게 한다.
            errorMessage = null
            isAdGrantInProgress = true
            scope.launch {
                val outcome = premium.activateAdGrant()
                isAdGrantInProgress = false
                when (outcome) {
                    is AdRewardOutcome.RewardEarned -> {
                        onDismiss()
                        onAnyChoice()
                    }
                    is AdRewardOutcome.NotRewarded -> {
                        errorMessage = strings.premiumAdGrantFailedMessage
                    }
                }
            }
        },
        onDismiss = {
            onDismiss()
            onAnyChoice()
        },
    )
}

/**
 * 앱 시작 시 **그리고 포그라운드로 돌아올 때마다**, 이미 소유 중인 구매가 있는지 Play에 조회해 로컬 상태를 복원한다(재설치 등
 * 이유로 로컬 저장소가 비어 있는 경우 대비 — PREMIUM_MODE.md Step 4). `GoCoachApp.kt`가
 * 이 컴포저블을 호출하는 형태로 감싸는 이유는 [LaunchedEffect]를 이 파일에 남겨 `GoCoachApp.kt`의
 * 상태 훅 예산(47/47, 여유 없음)에 영향을 주지 않기 위함이다 — 위 [PremiumUpsellDialogHost]가
 * `isAdGrantInProgress`를 자체 `remember`로 소유하는 것과 같은 이유다. 소유 중인 구매가 없으면
 * (복원할 [PremiumState]가 없으면) [onRestored]는 호출되지 않는다 — 대부분의 사용자에게
 * 정상적인 기본 상태이고, 로컬에 이미 있던 영구 구매 상태를 이 조회 실패로 되돌리지도 않는다
 * (`runPremiumPurchaseApplication`의 보수적 설계).
 *
 * ## ⚠️ 왜 포그라운드 복귀마다 다시 묻는가 (백로그 #174, 2026-09-18)
 * #173 실기가 드러낸 것: **강등 계기가 「앱 완전 재시작」 하나뿐이었다.** 앱을 켠 채 만료 시각을
 * 넘겨도, 홈으로 나갔다 돌아와도 권한이 그대로 살아 있었다 — 이 효과가 `LaunchedEffect(Unit)`이라
 * **컴포지션당 한 번**만 물었기 때문이다. 그래서 **해지한 사용자가 앱을 계속 켜 두면 권한이 계속 살았다.**
 *
 * ⚠️ **조회가 잦아져도 위험하지 않은 이유는 #158의 관문이다** — 강등은 `isAuthoritativeNotOwned`
 * (Play가 **권위 있게 "미소유"** 라고 답한 경우) 하나로만 일어난다. 조회 실패는 몇 번이 쌓여도
 * 아무도 내리지 않는다. 그 관문이 없다면 이 변경은 **지하철에서 앱을 여는 유료 구독자를
 * 강등시키는** 변경이 됐을 것이다. ⚠️ **관문을 손대는 사람은 이 KDoc을 함께 볼 것.**
 *
 * ⚠️ **아직 안 덮는 경우가 하나 남는다** — 앱을 **한 번도 배경으로 보내지 않고** 계속 켜 둔 채
 * 만료를 넘기는 경우. 그것까지 덮으려면 주기 재평가가 필요한데 배터리·네트워크를 계속 쓴다.
 * #174가 그 선택지를 열어 뒀다.
 */
@Composable
internal fun PremiumPurchaseRestoreEffect(
    monetization: AppMonetization,
    diagnosticEventLog: DiagnosticEventLogPort,
    // ⚠️ **현재 상태를 넘겨야 강등이 된다**(#158) — 안 넘기면 기본값(`None`)이 들어가
    // "내릴 것이 없다"로 판정돼 **해지한 구독이 계속 살아 있는다.**
    currentState: PremiumState,
    // #209 — 지금 두고 있는 판. 72시간 강등은 이 판이 끝날 때까지 미룬다(아래 `heldForGeneration`).
    match: MatchInPlay,
    onRestored: (PremiumState) -> Unit,
) {
    if (!FeatureFlags.isPurchaseEnabled) return

    // ⚠️ **`LaunchedEffect(Unit)` 안에서 첫 컴포지션의 값을 붙잡지 않도록 감싼다**(함정 46).
    // 이 효과는 이제 앱이 사는 내내 돌아 있으므로, 감싸지 않으면 **처음 켤 때의 `PremiumState`로
    // 영원히 강등 판정을 한다** — 그 사이에 구독을 산 사람이 다음 복귀에서 도로 내려간다.
    // · `PremiumState`는 data class라 구조적 동등성이 곧 값 비교이고, [onRestored]는 람다라
    //   컴포지션마다 새 클로저다 — 함정 46이 경고한 `::함수참조` 형태가 아니므로 갱신이 걸러지지 않는다.
    val latestState by rememberUpdatedState(currentState)
    val latestOnRestored by rememberUpdatedState(onRestored)
    val latestMatch by rememberUpdatedState(match)
    // 팝업 상태를 이 파일이 든다 — `GoCoachApp.kt`는 상태 훅 여유가 0이다(위 KDoc과 같은 이유).
    var showStaleNotice by remember { mutableStateOf(false) }
    // #209(U-46, 사용자 2026-10-02) — 72시간 강등을 **대국 중에** 판정했으면 그 판의 세대를 붙잡고 미룬다. 판이 끝나(그리고 대국 화면을 떠나)거나
    // 다른 판을 시작하면 아래 `LaunchedEffect`가 다시 판정해 내린다. ⚠️ 셸이 아니라 여기 든다(셸의 상태 훅 예산 0 — 함정 3).
    // ⚠️ Play가 「미소유」라고 답한 즉시 강등(#158)은 이 유예를 지나지 않는다 — `performPremiumPurchaseRestore`가 곧바로 적용한다.
    var heldForGeneration by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(Unit) {
        suspend fun queryOnce() {
            val (_, nextState) = monetization.performPremiumPurchaseRestore(diagnosticEventLog, latestState)
            if (nextState != null) {
                heldForGeneration = null
                latestOnRestored(nextState)
                return
            }
            // ⚠️ **조회로는 아무것도 못 정했을 때에만 신선도를 본다**(백로그 #174).
            // Play가 답을 줬다면 그 답이 정본이다 — 앱의 시계가 Play를 이기는 일은 없어야 한다.
            val downgraded = decideStaleSubscriptionDowngrade(latestState, currentEpochMillis())
            when {
                // 그 사이 확인이 됐다(또는 내릴 것이 없다) — 붙잡은 것도 놓는다.
                downgraded == null -> heldForGeneration = null
                staleDowngradeMayApply(heldForGeneration, latestMatch) -> {
                    heldForGeneration = null
                    showStaleNotice = true
                    latestOnRestored(downgraded)
                }
                // 대국 중 — 그 판은 끝까지 프리미엄(#209). 처음 붙잡을 때의 판만 기억한다.
                heldForGeneration == null -> heldForGeneration = latestMatch.generation
            }
        }
        // ⚠️ **콜드 스타트는 이 직접 호출이 맡는다.** `AppForegroundEvents`는 `replay = 0`이라
        // 구독자가 붙기 전에 emit된 값은 **아무 데도 가지 않는다** — 콜드 스타트의 foreground
        // 이벤트는 이 컴포지션이 붙기 전에 이미 지나갔다. 같은 이유로 **중복 조회도 생기지 않는다.**
        queryOnce()
        AppForegroundEvents.events.collect { queryOnce() }
    }

    // #209 — 붙잡아 둔 강등을 그 판이 끝났거나 다른 판이 시작되면 적용한다. 그때 다시 판정한다 — 그 사이 Play가 확인해 줬으면 내리지 않는다.
    LaunchedEffect(heldForGeneration, match) {
        val held = heldForGeneration ?: return@LaunchedEffect
        if (!staleDowngradeMayApply(held, match)) return@LaunchedEffect
        heldForGeneration = null
        decideStaleSubscriptionDowngrade(latestState, currentEpochMillis())?.let { downgraded ->
            showStaleNotice = true
            latestOnRestored(downgraded)
        }
    }

    if (showStaleNotice) {
        StaleSubscriptionNoticeDialog(onDismiss = { showStaleNotice = false })
    }
}

/**
 * **사흘 넘게 구독을 확인하지 못해 프리미엄을 내렸다**고 알린다(백로그 #174, 2026-09-18 사용자 설계).
 *
 * ⚠️ **팝업과 강등은 같은 순간이다**(사용자 확정 2번) — 경고만 하고 다음 기회에 내리지 않는다.
 * 그래서 문구는 *"꺼집니다"* 가 아니라 이미 일어난 일을 말한다.
 *
 * ⚠️ **`TrackWhileShown`을 반드시 부른다**(함정 40) — 이것을 빠뜨리면 첫돌이 안내가 이 팝업 **뒤에서**
 * 자동 재생되고, 사용자가 못 본 채로 "봤다"고 기록돼 그 단계가 **영구히 침묵한다.**
 */
@Composable
private fun StaleSubscriptionNoticeDialog(onDismiss: () -> Unit) {
    val strings = LocalUiStrings.current
    GuideBlockingOverlays.TrackWhileShown()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(premiumStaleSubscriptionTitleFor(strings.language)) },
        // ⚠️ 고정 높이를 쓰지 않는다(함정 9) — 네 언어 중 가장 긴 문단이 글꼴 배율 1.3에서
        // 두 줄이 더 늘어난다.
        text = { Text(premiumStaleSubscriptionBodyFor(strings.language, LocalAppPlatform.current.store)) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.close) }
        },
    )
}

/**
 * 프리미엄이 비활성이 되는 순간 형세 보기/추천 수의 "켜짐" 상태값 자체를 끈다 — 버튼만 잠기고
 * 기능은 이전 값대로 계속 동작하는 것을 막기 위함이다. 진단 로그 내용 자체는 순수 함수
 * ([buildPremiumDeactivatedDiagnosticEvent])가 판정한다.
 *
 * `GoCoachApp.kt`가 아니라 여기 사는 이유는 [buildPremiumUiState]·[PremiumPurchaseRestoreEffect]와
 * 같다 — 그 파일의 라인/상태 훅 예산이 빠듯하다.
 *
 * **키를 `isActive` 하나로 두지 않는 이유** (원래 `fix/premium-expiry-toggle-off` 브랜치의 진단):
 * 1. `isActive`는 컴포저블이 재구성될 때만 새로 평가되는데, 대국이 끝났거나 로비에 머무는 동안은
 *    만료 시각이 지나도 재구성을 유발하는 게 없어 감지가 임의로 늦어진다 — 그래서 만료 시각까지
 *    정확히 [delay]로 기다려 재구성 여부와 무관하게 정시에 감지한다.
 * 2. 만료 후 앱을 재시작해 저장된 대국을 복원하면 두 토글이 true로 되돌아올 수 있는데, 그 시점에
 *    `isActive`는 이미 false→false라 값이 안 바뀌어 재실행되지 않는 구멍이 있었다 — 두 토글값도
 *    키에 묶어 복원 순간에도 즉시 재교정한다.
 *
 * ⚠️ **[consumables]로 1회권을 반드시 걸러야 한다.** 위 2번 때문에 이 효과는 토글이 켜지는 순간에도
 * 돌고, 1회권 사용자는 정의상 프리미엄이 비활성이다 — 거르지 않으면 티켓을 차감하고 켠 표시를
 * 곧바로 되끄게 된다(재고만 닳고 아무것도 안 보임). 1회권으로 켠 표시를 끄는 책임은 이 효과가
 * 아니라 [OneShotAnalysisAutoClear](다음 수가 놓이면 해제)에 있다.
 */
@Composable
internal fun PremiumExpiryAutoDisableEffect(
    premiumState: PremiumState,
    isTopMovesEnabled: Boolean,
    isEvalEnabled: Boolean,
    consumables: ConsumableUiState,
    diagnosticEventLog: DiagnosticEventLogPort,
    characterPerkActive: Boolean,
    hideTopMoves: () -> Unit,
    hideEval: () -> Unit,
) {
    LaunchedEffect(premiumState, isTopMovesEnabled, isEvalEnabled, characterPerkActive) {
        // 구매 특전으로 켜져 있는 동안은 끄지 않는다(#18). 특전은 프리미엄과 별개 축이라
        // `premiumState.isActive`가 거짓이어도 성립하는데, 그걸 모르면 산 캐릭터와 두는 내내
        // 토글이 저 혼자 꺼진다. 상대가 바뀌어 특전이 사라지면 이 이펙트의 키가 바뀌면서
        // 다시 돌고, 그때 비로소 꺼진다 — 그것이 이 항목이 원하는 동작이다.
        if (characterPerkActive) return@LaunchedEffect
        val remainingMillis = premiumState.adGrantStartedAtMillis
            ?.takeIf { premiumState.source == PremiumSource.AdGrant }
            ?.plus(PremiumState.AdGrantDurationMillis)
            ?.minus(currentEpochMillis())
        if (remainingMillis != null && remainingMillis > 0) delay(remainingMillis)
        if (premiumState.isActive(currentEpochMillis())) return@LaunchedEffect

        var disabledAny = false
        if (isEvalEnabled && !consumables.isOneShotActive(FeatureId.Eval)) {
            hideEval()
            disabledAny = true
        }
        if (isTopMovesEnabled && !consumables.isOneShotActive(FeatureId.TopMoves)) {
            hideTopMoves()
            disabledAny = true
        }
        // 실제로 무언가를 껐을 때만 남긴다 — 위 2번 때문에 이 효과는 토글이 바뀔 때마다 도는데,
        // 만료된 상태로 계속 머무는 사용자에게 같은 로그를 반복해서 쌓지 않기 위함이다.
        if (disabledAny) {
            buildPremiumDeactivatedDiagnosticEvent(premiumState, currentEpochMillis())
                ?.let(diagnosticEventLog::append)
        }
    }
}
