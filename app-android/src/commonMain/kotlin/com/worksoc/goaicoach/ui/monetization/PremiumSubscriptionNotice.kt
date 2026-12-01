package com.worksoc.goaicoach.ui.monetization

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.worksoc.goaicoach.application.premium.port.BillingPeriod
import com.worksoc.goaicoach.application.premium.port.PremiumProductInfo
import com.worksoc.goaicoach.application.premium.port.PurchaseFailureReason
import com.worksoc.goaicoach.application.premium.port.PurchaseOutcome
import com.worksoc.goaicoach.application.premium.port.annualSavingsPercentFor
import com.worksoc.goaicoach.application.premium.port.defaultSelectedPlan
import com.worksoc.goaicoach.application.premium.port.orderSubscriptionPlans
import com.worksoc.goaicoach.platform.AppStoreKind
import com.worksoc.goaicoach.ui.designsystem.AppBorderWidth
import com.worksoc.goaicoach.ui.designsystem.AppElevation
import com.worksoc.goaicoach.ui.designsystem.AppRadius
import com.worksoc.goaicoach.ui.designsystem.AppSpacing
import com.worksoc.goaicoach.ui.designsystem.AppTextLink
import com.worksoc.goaicoach.ui.designsystem.AppTextSize
import com.worksoc.goaicoach.ui.designsystem.PremiumCardShape
import com.worksoc.goaicoach.ui.designsystem.PremiumGold
import com.worksoc.goaicoach.ui.designsystem.PremiumGoldDeep
import com.worksoc.goaicoach.ui.designsystem.PremiumGoldGradient
import com.worksoc.goaicoach.ui.designsystem.PremiumGoldLight
import com.worksoc.goaicoach.ui.designsystem.boostedFortunePalette
import com.worksoc.goaicoach.ui.foundation.FeatureFlags
import com.worksoc.goaicoach.ui.foundation.LocalAppPlatform
import com.worksoc.goaicoach.ui.foundation.PRIVACY_POLICY_URL
import com.worksoc.goaicoach.ui.l10n.LocalUiStrings
import com.worksoc.goaicoach.ui.l10n.UiLanguage
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionActiveLabelFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionActiveTaglineFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionAdFreeFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionAutoRenewNoticeFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionBenefitFeatureNamesFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionBenefitFeaturesFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionBenefitRosterFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionBenefitsTitleFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionCancelNoticeFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionInactiveLabelFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionInactiveTaglineFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionManageActionFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionNothingToRestoreMessageFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionPlanTitleFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionPriceLineFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionPriceLoadingFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionPriceUnavailableFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionRestoreActionFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionRestoreUnavailableMessageFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionRestoredMessageFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionSavingsBadgeFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionSubscribeActionFor
import com.worksoc.goaicoach.ui.l10n.premiumSubscriptionTermsOfUseFor
import com.worksoc.goaicoach.ui.l10n.purchaseFailureMessageFor
import kotlinx.coroutines.launch

/**
 * 구독 고지(가격·주기·자동갱신·해지 경로)를 **한 벌만 만들어 두 곳이 쓰게 하는** 파일(백로그 #159).
 *
 * ## 왜 한 벌인가
 * 고지가 필요한 자리가 둘이다 — **마이페이지의 구독 카드**(본거지)와 **대국 흐름의 업셀 팝업**(창구).
 * 두 곳에 각각 문장을 쓰면 언젠가 한쪽만 고쳐져 어긋나는데, **어긋난 고지는 고지가 아니라 위반**이다.
 * 그래서 [PremiumSubscriptionNoticeBlock] 하나를 두 곳이 그린다.
 *
 * ## ⚠️ 카드의 `구독하기`가 결제 시트로 **바로 가지 않는** 이유
 * 마이페이지 카드는 1.5줄이라 가격·주기가 들어갈 자리가 없다. 그런데 구글 정책은
 * **결제를 시작하는 그 자리에** 고지를 요구한다. 그래서 카드는 *결제 지점이 아니라 입구*가 되고,
 * 실제 결제는 고지를 갖춘 [PremiumSubscribeDialog]에서만 시작된다.
 * ⚠️ **카드에서 `purchasePremium()`을 직접 부르지 말 것** — 그 순간 고지 없는 결제 지점이 된다.
 *
 * ## ⚠️ `GoCoachApp.kt`에 상태를 두지 않는다
 * 그 파일은 상태 훅 예산이 42/42로 **여유가 없다**(`LayeringContractTest`). 상품 조회 상태는
 * [rememberPremiumProductInfo]가 자기 자리에서 든다 — `PremiumUpsellDialogHost`가
 * `isAdGrantInProgress`를 자체 `remember`로 소유하는 것과 같은 이유다.
 */
internal sealed interface PremiumProductInfoState {
    /** 아직 Play/App Store에 물어보는 중. 가격 자리에 *"불러오는 중"* 을 적는다. */
    data object Loading : PremiumProductInfoState

    data class Loaded(
        val plans: List<PremiumProductInfo>,
        val selectedPlan: PremiumProductInfo = plans.first(),
    ) : PremiumProductInfoState {
        /** 현재 선택된 요금제 — [PremiumSubscriptionNoticeBlock]이 이 값으로 가격·주기를 고지한다. */
        val info: PremiumProductInfo get() = selectedPlan
    }

    /**
     * 못 읽었다. ⚠️ **"상품이 없다"가 아니다** — 네트워크·스토어 연결 문제도 여기로 온다.
     * 그래서 구독 버튼을 **잠그지 않는다**(실제 금액은 결제 시트가 반드시 보여준다).
     */
    data object Unavailable : PremiumProductInfoState
}

internal data class PremiumPlanPickerState(
    val productInfo: PremiumProductInfoState,
    val selectedPlan: PremiumProductInfo?,
    val onSelectPlan: (PremiumProductInfo) -> Unit,
)

/**
 * 구독 요금제 목록(월간·연간)을 스토어에서 한 번 읽고 선택 상태를 관리한다.
 *
 * ⚠️ **고지가 실제로 필요한 순간에만 부를 것**(다이얼로그가 떠 있을 때). 화면을 여는 것만으로
 * billing 연결을 맺으면 마이페이지를 열 때마다 값을 치른다 — 카드는 가격을 적지 않으므로
 * 조회할 이유가 없다.
 */
@Composable
internal fun rememberPremiumPlanPickerState(): PremiumPlanPickerState {
    val monetization = rememberAppMonetization()
    var isLoading by remember { mutableStateOf(true) }
    var plans by remember { mutableStateOf<List<PremiumProductInfo>>(emptyList()) }
    var selectedPlan by remember { mutableStateOf<PremiumProductInfo?>(null) }

    LaunchedEffect(Unit) {
        val loaded = orderSubscriptionPlans(monetization.queryPremiumPlans())
        plans = loaded
        selectedPlan = defaultSelectedPlan(loaded)
        isLoading = false
    }

    val activePlan = selectedPlan ?: plans.firstOrNull()
    val state = when {
        isLoading -> PremiumProductInfoState.Loading
        activePlan != null -> PremiumProductInfoState.Loaded(plans = plans, selectedPlan = activePlan)
        else -> PremiumProductInfoState.Unavailable
    }
    return PremiumPlanPickerState(
        productInfo = state,
        selectedPlan = activePlan,
        onSelectPlan = { chosen -> selectedPlan = chosen },
    )
}

@Composable
internal fun rememberPremiumProductInfo(): PremiumProductInfoState =
    rememberPremiumPlanPickerState().productInfo

/**
 * 월간·연간 두 요금제가 **함께** 열려 있을 때만 보여 주는 요금제 선택기.
 *
 * 연간 요금제가 아직 스토어에 열리지 않아 1개만 내려온 동안은 아무것도 그리지 않아 기존 단일
 * 요금제 UI와 완전히 동일하게 동작한다. 할인율 배지는 스토어 실가격에서 런타임으로 계산된 값이
 * 유효할 때만 연간 카드에 표시한다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PremiumPlanSelector(
    productInfo: PremiumProductInfoState,
    enabled: Boolean,
    onSelectPlan: (PremiumProductInfo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val loaded = productInfo as? PremiumProductInfoState.Loaded ?: return
    if (loaded.plans.size < 2) return
    val strings = LocalUiStrings.current
    val palette = boostedFortunePalette()
    val savingsPercent = annualSavingsPercentFor(loaded.plans)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Space8),
    ) {
        loaded.plans.forEach { plan ->
            val isSelected = plan == loaded.selectedPlan
            val cardShape = RoundedCornerShape(AppRadius.Corner12)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(
                        if (isSelected) PremiumGoldLight.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
                        cardShape,
                    )
                    .border(
                        width = if (isSelected) AppBorderWidth.Strong else AppBorderWidth.Hairline,
                        color = if (isSelected) PremiumGold else MaterialTheme.colorScheme.outlineVariant,
                        shape = cardShape,
                    )
                    .selectable(
                        selected = isSelected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { onSelectPlan(plan) },
                    )
                    .padding(horizontal = AppSpacing.Space12, vertical = AppSpacing.Space10),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space10),
            ) {
                RadioButton(
                    selected = isSelected,
                    onClick = null,
                    enabled = enabled,
                    colors = RadioButtonDefaults.colors(
                        selectedColor = palette.accentText,
                        unselectedColor = MaterialTheme.colorScheme.outline,
                    ),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.Space2),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space6),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.Space4),
                    ) {
                        Text(
                            text = premiumSubscriptionPlanTitleFor(strings.language, plan.period),
                            fontWeight = FontWeight.Bold,
                            fontSize = AppTextSize.Text14,
                            color = if (isSelected) palette.accentText else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        if (plan.period == BillingPeriod.Yearly && savingsPercent != null) {
                            val badgeShape = RoundedCornerShape(AppRadius.Corner24)
                            Text(
                                text = premiumSubscriptionSavingsBadgeFor(strings.language, savingsPercent),
                                fontSize = AppTextSize.Text12,
                                fontWeight = FontWeight.Bold,
                                color = palette.accentText,
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .background(palette.badgeBg, badgeShape)
                                    .border(AppBorderWidth.Hairline, palette.badgeBorder, badgeShape)
                                    .padding(horizontal = AppSpacing.Space8, vertical = AppSpacing.Space2),
                            )
                        }
                    }
                    Text(
                        text = premiumSubscriptionPriceLineFor(
                            language = strings.language,
                            formattedPrice = plan.formattedPrice,
                            period = plan.period,
                        ),
                        fontSize = AppTextSize.Text13,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) palette.accentText else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * **구글 정책이 요구하는 네 가지**를 그린다 — 가격 · 결제 주기 · 자동 갱신 · 해지 경로.
 *
 * ⚠️ 네 가지 중 하나를 빼려면 정책부터 확인할 것. 특히 **가격과 주기는 한 줄로 함께** 간다
 * (`premiumSubscriptionPriceLineFor`) — 금액만 적고 주기를 빼면 위반이다.
 *
 * ⚠️ **고정 높이를 쓰지 않는다**(함정 9). 네 언어 중 영어가 가장 길고, 글꼴 배율 1.3에서
 * 세 줄이 네 줄이 된다 — 줄이 늘어도 잘리지 않아야 한다.
 */
@Composable
internal fun PremiumSubscriptionNoticeBlock(
    productInfo: PremiumProductInfoState,
    modifier: Modifier = Modifier,
    // App Store의 「구매 복원」(iOS만 그린다) — 결제가 도는 동안은 잠그고([restoreEnabled]), 복원하는 동안은 창이 결제 단추 ·
    // 닫기를 잠그며([onRestoreBusyChange]), 복원되면 결제가 끝났을 때처럼 창을 닫는다([onRestored]).
    restoreEnabled: Boolean = true,
    onRestoreBusyChange: (Boolean) -> Unit = {},
    onRestored: () -> Unit = {},
) {
    val strings = LocalUiStrings.current
    val platform = LocalAppPlatform.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Space4),
    ) {
        Text(
            text = when (productInfo) {
                PremiumProductInfoState.Loading -> premiumSubscriptionPriceLoadingFor(strings.language)
                PremiumProductInfoState.Unavailable ->
                    premiumSubscriptionPriceUnavailableFor(strings.language)
                is PremiumProductInfoState.Loaded -> premiumSubscriptionPriceLineFor(
                    language = strings.language,
                    formattedPrice = productInfo.info.formattedPrice,
                    period = productInfo.info.period,
                )
            },
            fontWeight = FontWeight.Bold,
            color = PremiumGoldDeep,
        )
        Text(
            text = premiumSubscriptionAutoRenewNoticeFor(strings.language),
            fontSize = AppTextSize.Text13,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // ⚠️ **문자열을 이어 붙이지 않고 `Text`를 하나 더 둔다** — 마이페이지의 소실 고지가
        // 같은 이유로 문장을 끊었다(붙이면 한국어·영어는 공백 하나, 일본어·중국어는 공백 없이
        // 이어야 하는 함정이 생긴다).
        Text(
            text = premiumSubscriptionCancelNoticeFor(strings.language, platform.store),
            fontSize = AppTextSize.Text13,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // App Store 심사가 결제 화면에 요구하는 줄(#296) — 두 결제 지점이 이 블록을 함께 쓰므로 여기 한 곳에 둔다. 안드로이드는 그리지 않는다.
        if (platform.store == AppStoreKind.AppleAppStore) {
            AppStorePurchaseLinks(restoreEnabled, onRestoreBusyChange, onRestored)
        }
    }
}

/** Apple 표준 이용약관(EULA) — 앱이 따로 약관을 두지 않아 App Store가 정한 것을 가리킨다(#296 — 스레드가 정함). */
private const val AppleStandardEulaUrl = "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/"

/**
 * App Store 결제 화면의 「구매 복원」 · 이용약관 · 개인정보처리방침(#296).
 * 복원은 **누를 때만** App Store와 맞춘다(Apple 계정 암호를 물을 수 있어서 — 시작 때의 조용한 확인은 [PremiumPurchaseRestoreEffect]가 한다).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppStorePurchaseLinks(
    restoreEnabled: Boolean,
    onRestoreBusyChange: (Boolean) -> Unit,
    onRestored: () -> Unit,
) {
    val strings = LocalUiStrings.current
    val premium = LocalPremiumUiState.current
    val platform = LocalAppPlatform.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var restoring by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space12)) {
        PurchaseLinkText(premiumSubscriptionRestoreActionFor(strings.language), enabled = !restoring && restoreEnabled) {
            restoring = true
            onRestoreBusyChange(true)
            scope.launch {
                val outcome = premium.restorePurchases()
                restoring = false
                onRestoreBusyChange(false)
                platform.notice.show(restoreMessageFor(outcome, strings.language), long = true)
                if (outcome == PurchaseOutcome.Purchased) onRestored()
            }
        }
        PurchaseLinkText(premiumSubscriptionTermsOfUseFor(strings.language)) { uriHandler.openUri(AppleStandardEulaUrl) }
        PurchaseLinkText(strings.settingsPrivacyPolicyLabel) { uriHandler.openUri(PRIVACY_POLICY_URL) }
    }
}

private fun restoreMessageFor(outcome: PurchaseOutcome, language: UiLanguage): String = when {
    outcome == PurchaseOutcome.Purchased -> premiumSubscriptionRestoredMessageFor(language)
    (outcome as? PurchaseOutcome.NotPurchased)?.reason == PurchaseFailureReason.NotFound -> premiumSubscriptionNothingToRestoreMessageFor(language)
    else -> premiumSubscriptionRestoreUnavailableMessageFor(language)
}

// 앱의 밑줄 링크 한 규칙(`AppTextLink`)에 맞췄다 — 세로 패딩 4dp(약 32dp) 대신 48dp(QA-18, 2026-11-23). 결함 수정이 아니라 규칙 맞춤이다.
@Composable
private fun PurchaseLinkText(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    AppTextLink(text = text, onClick = onClick, enabled = enabled)
}

/**
 * 마이페이지 최상단의 **1.5줄 구독 카드**(2026-09-18 사용자 확정).
 *
 * ## 왜 마이페이지가 본거지인가
 * **구독자에게는 업셀 팝업이 뜨지 않는다** — 그래서 해지 경로를 팝업에만 두면 정작 해지할
 * 사람이 못 본다. 여기가 구독의 본거지이고, 기능 게이팅 지점의 팝업은 창구다.
 *
 * ## ⚠️ 왜 최상단인가
 * 이 화면이 나열하는 것들(출석 도장판·1회권) 중 **유일하게 매달 돈이 나가는 항목**이고,
 * 해지 경로는 **찾기 어려우면 그 자체가 정책 문제**가 된다.
 * ⚠️ 그럼에도 **판매처가 되지 않게** 1.5줄로 묶었다 — 이 화면의 성격은 *"내가 모은 것"* 이다.
 *
 * ## ⚠️ 구독 중이면 플래그와 무관하게 보인다
 * 미구독 카드는 [FeatureFlags.isPurchaseEnabled]가 꺼져 있으면 팔 것이 없으니 숨기지만,
 * **이미 구독 중인 사람은 언제나 해지 경로에 닿아야 한다.** 플래그를 껐다 켜는 사이에
 * 구독자가 갇히지 않게 하는 것이 이 분기다.
 */
@Composable
internal fun PremiumSubscriptionCard(modifier: Modifier = Modifier) {
    val premium = LocalPremiumUiState.current
    val monetization = rememberAppMonetization()
    val strings = LocalUiStrings.current
    var showSubscribeDialog by remember { mutableStateOf(false) }

    // `isPurchased`가 곧 "구독이 살아 있다"이다(#157·#158이 `PremiumSource.Purchase`의 뜻을
    // "영구 구매"에서 "구독 유효"로 옮겼다) — 광고 1시간(AdGrant)은 구독이 아니므로 여기 안 온다.
    val subscribed = premium.isPurchased
    if (!subscribed && !FeatureFlags.isPurchaseEnabled) return

    PremiumSubscriptionCardFrame(
        modifier = modifier,
        // 구독 중 카드는 카드 전체가 눌리지 않는다 — 해지는 실수로 눌릴 자리가 아니다.
        onCardClick = if (subscribed) null else ({ showSubscribeDialog = true }),
        label = if (subscribed) {
            premiumSubscriptionActiveLabelFor(strings.language)
        } else {
            premiumSubscriptionInactiveLabelFor(strings.language)
        },
        tagline = if (subscribed) {
            premiumSubscriptionActiveTaglineFor(strings.language)
        } else {
            premiumSubscriptionInactiveTaglineFor(strings.language)
        },
        // 광고 없음은 구독하기 전에 보여 줄 장점이다(#288) — 구독 중 카드에는 두지 않는다.
        highlight = if (subscribed) null else premiumSubscriptionAdFreeFor(strings.language),
    ) {
        if (subscribed) {
            TextButton(
                onClick = { monetization.openSubscriptionManagement() },
                // 기본 여백(가로 24dp)이 좁은 폭에서 라벨 몫을 가져간다 — 해지 경로 문구를
                // 줄이지 않기 위해 여백 쪽을 줄인다.
                contentPadding = PaddingValues(horizontal = AppSpacing.Space8, vertical = AppSpacing.Space4),
            ) {
                Text(
                    text = premiumSubscriptionManageActionFor(strings.language),
                    color = PremiumGoldDeep,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = AppTextSize.Text13,
                )
            }
        } else {
            Button(
                onClick = { showSubscribeDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = PremiumGold),
                // 해지 버튼과 같은 이유로 기본 여백을 줄인다 — 영어 `Subscribe`는 한국어
                // `구독하기`보다 픽셀 폭이 넓어, 기본 여백이면 왼쪽 문구 몫을 그만큼 빼앗는다.
                contentPadding = PaddingValues(horizontal = AppSpacing.Space14, vertical = AppSpacing.Space6),
            ) {
                Text(
                    text = premiumSubscriptionSubscribeActionFor(strings.language),
                    fontSize = AppTextSize.Text13,
                )
            }
        }
    }

    if (showSubscribeDialog) {
        PremiumSubscribeDialog(onDismiss = { showSubscribeDialog = false })
    }
}

/**
 * 카드의 껍데기 — `GameSetupLobby`의 프리미엄 카드와 **같은 금색 처리**를 쓴다
 * (배경 18% + 그라디언트 테두리 1.5dp). 톤이 갈리지 않도록 `PremiumTheme.kt`만 참조한다.
 *
 * ⚠️ **`maxLines = 1`은 카드 키를 지키기 위한 것이다** — 네 언어 중 영어 부제가 가장 길어
 * 그대로 두면 좁은 폭에서 두 줄로 접힌다. 문구를 늘릴 때 이 제약을 볼 것.
 * [highlight](#288 — 미구독 카드의 「광고 없이 이용」)는 부제에 덧붙이지 않고 **제 줄**을 갖는다 — 덧붙이면 그 말부터 잘린다. 그 한 줄만큼 카드가 자란다.
 */
@Composable
private fun PremiumSubscriptionCardFrame(
    label: String,
    tagline: String,
    onCardClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    highlight: String? = null,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(PremiumGoldLight.copy(alpha = 0.18f), PremiumCardShape)
            .border(AppBorderWidth.Emphasis, PremiumGoldGradient, PremiumCardShape)
            .then(if (onCardClick != null) Modifier.clickable(onClick = onCardClick) else Modifier)
            .padding(start = AppSpacing.Space18, end = AppSpacing.Space10, top = AppSpacing.Space8, bottom = AppSpacing.Space8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 👑은 로비의 구독자 표식과 같은 글리프다(`PremiumTheme.kt`의 금색 규칙 참고).
        Text(text = "👑", fontSize = AppTextSize.Text20)
        Spacer(modifier = Modifier.width(AppSpacing.Space10))
        Column(modifier = Modifier.weight(1f)) {
            // ⚠️ **라벨은 잘리는 대신 접힌다**(함정 9). 2026-09-18 실기에서 배율 1.3의
            // *"프리미엄 구독 이용 중"* 이 말줄임으로 사라졌다 — 상태를 말하는 문구가 잘리면
            // 카드가 무엇을 말하는지 자체가 안 읽힌다. 문구를 짧게 고쳐 배율 1.0에서는 한 줄로
            // 들어가고(그래야 1.5줄이다), 큰 배율에서는 **카드가 자라는 쪽**을 택했다.
            Text(
                text = label,
                fontWeight = FontWeight.ExtraBold,
                fontSize = AppTextSize.Text15,
                color = PremiumGoldDeep,
                maxLines = 2,
            )
            Text(
                text = tagline,
                fontSize = AppTextSize.Text12,
                color = MaterialTheme.colorScheme.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            highlight?.let { text ->
                Text(
                    text = "✓ $text",
                    fontSize = AppTextSize.Text12,
                    fontWeight = FontWeight.Bold,
                    color = PremiumGoldDeep,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(AppSpacing.Space8))
        trailing()
    }
}

/** 고지 블록 아래에 버튼 줄을 두는 공통 틀 — 다이얼로그 본문이 쓰는 최소 조각. */
@Composable
internal fun PremiumSubscriptionNoticeSection(
    productInfo: PremiumProductInfoState,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Space12)) {
        PremiumSubscriptionNoticeBlock(productInfo)
        content()
    }
}

/**
 * 구독 특전 목록(2026-09-20 사용자 요청) — [PremiumSubscriptionNoticeBlock](고지) **앞에** 둬서
 * "무엇을 얻는가"를 먼저 말하고 "얼마에·어떻게"를 그다음에 말한다. 이전에는 이 다이얼로그가
 * 고지 네 줄뿐이라 "너무 단조롭다"는 지적을 받았다.
 *
 * ⚠️ **특전 ⓐ(캐릭터 로스터)만 구독 전용이다** — 특전 ⓑ(인게임 기능)는 광고 1시간도 동일하게
 * 준다([[premium-character-unlock-policy]] 메모리). 그래도 거짓 고지가 아닌 이유는 문구가
 * *"구독해야만 얻는다"* 가 아니라 *"구독하면 이렇게 된다"* 만 말하기 때문이다 — 광고를 매시간
 * 다시 안 봐도 된다는 것 자체가 구독의 값어치다.
 */
@Composable
private fun PremiumBenefitsList(language: UiLanguage) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Space8)) {
        Text(
            text = premiumSubscriptionBenefitsTitleFor(language),
            fontWeight = FontWeight.Bold,
            color = PremiumGoldDeep,
        )
        PremiumBenefitRow(premiumSubscriptionBenefitRosterFor(language))
        // 광고 없음(#288) — 미구독 카드의 둘째 줄과 같은 말.
        PremiumBenefitRow(premiumSubscriptionAdFreeFor(language))
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Space2)) {
            PremiumBenefitRow(premiumSubscriptionBenefitFeaturesFor(language))
            Text(
                text = "(${premiumSubscriptionBenefitFeatureNamesFor(language)})",
                fontSize = AppTextSize.Text13,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = AppSpacing.Space20),
            )
        }
    }
}

@Composable
private fun PremiumBenefitRow(text: String) {
    Row {
        Text(text = "•", modifier = Modifier.padding(end = AppSpacing.Space6))
        Text(text = text)
    }
}

/**
 * **고지를 갖춘 결제 지점**(백로그 #159). 마이페이지 카드의 `구독하기`가 여는 유일한 문이다.
 *
 * ## ⚠️ 이 한 단계를 없애지 말 것
 * 카드에서 곧바로 `purchasePremium()`을 부르면 **가격·주기·자동갱신을 보지 않은 채 결제가
 * 시작된다** — 구글 정책이 막는 바로 그 형태다. 카드가 1.5줄이기로 한 이상 고지는 여기 산다.
 *
 * ## 실패를 토스트로 알리지 않는 이유
 * 업셀 팝업과 같은 판단이다 — 다이얼로그가 떠 있는 동안 토스트는 가려지거나 놓치기 쉬워,
 * 인라인으로 적고 팝업을 **닫지 않아** 바로 재시도할 수 있게 한다.
 *
 * ⚠️ 진행 중에는 뒤로가기·바깥 탭으로 닫는 것도 막는다 — 여기서 닫으면 이 컴포저블의 코루틴
 * 스코프가 취소되어, 이미 화면에 떠 있는 **Play 결제 시트(별도 Activity)의 결과를 영영 반영하지
 * 못한다**(`PremiumUpsellDialogHost`가 같은 이유로 같은 것을 한다).
 */
@Composable
internal fun PremiumSubscribeDialog(onDismiss: () -> Unit) {
    val premium = LocalPremiumUiState.current
    val strings = LocalUiStrings.current
    val scope = rememberCoroutineScope()
    val planPicker = rememberPremiumPlanPickerState()
    var isPurchaseInProgress by remember { mutableStateOf(false) }
    var isRestoring by remember { mutableStateOf(false) }
    val isBusy = isPurchaseInProgress || isRestoring
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !isBusy,
            dismissOnClickOutside = !isBusy,
        ),
    ) {
        Surface(shape = RoundedCornerShape(AppRadius.Corner16), tonalElevation = AppElevation.Level2) {
            // 넘칠 때만 스크롤된다(업셀 창과 같은 처방 — 함정 9) — iOS는 고지 아래에 구매 복원 · 약관 줄이 하나 더 붙는다.
            Column(
                modifier = Modifier
                    .padding(AppSpacing.Space24)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Space12),
            ) {
                Text(
                    text = premiumSubscriptionInactiveLabelFor(strings.language),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                PremiumBenefitsList(strings.language)
                PremiumPlanSelector(
                    productInfo = planPicker.productInfo,
                    enabled = !isBusy,
                    onSelectPlan = planPicker.onSelectPlan,
                )
                PremiumSubscriptionNoticeBlock(
                    productInfo = planPicker.productInfo,
                    restoreEnabled = !isPurchaseInProgress,
                    onRestoreBusyChange = { isRestoring = it },
                    onRestored = onDismiss,
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Button(
                    onClick = {
                        errorMessage = null
                        isPurchaseInProgress = true
                        scope.launch {
                            val outcome = premium.purchasePremium(planPicker.selectedPlan?.toPlanSelection())
                            isPurchaseInProgress = false
                            when (outcome) {
                                PurchaseOutcome.Purchased -> onDismiss()
                                // ⚠️ 위 업셀 팝업과 **같은 규칙**을 쓴다(#178) — 한쪽만 고치면
                                //   같은 사유에 다른 말을 하는 앱이 된다.
                                is PurchaseOutcome.NotPurchased ->
                                    errorMessage = purchaseFailureMessageFor(outcome, strings)
                            }
                        }
                    },
                    // ⚠️ **조회 실패로 버튼을 잠그지 않는다** — 가격을 못 읽은 것과 팔 수 없는 것은
                    // 다르고, 실제 금액은 Play 결제 시트가 반드시 보여준다.
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = PremiumGold),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isPurchaseInProgress) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = LocalContentColor.current,
                        )
                    } else {
                        Text(premiumSubscriptionSubscribeActionFor(strings.language))
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(strings.cancel)
                }
            }
        }
    }
}
