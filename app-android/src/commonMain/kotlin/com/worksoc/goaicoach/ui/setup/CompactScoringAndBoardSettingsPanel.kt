package com.worksoc.goaicoach.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.KomiOptions
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.ui.designsystem.AppRadius
import com.worksoc.goaicoach.ui.designsystem.AppSpacing
import com.worksoc.goaicoach.ui.designsystem.AppTextSize
import com.worksoc.goaicoach.ui.l10n.LocalUiStrings
import com.worksoc.goaicoach.ui.l10n.boardSizeNotation

/**
 * 대국 설정 화면의 "콤팩트" 레이아웃 — 계가/덤/바둑판 크기/접바둑을 2x2 드롭다운 그리드로
 * 압축해 스크롤 없이 한 화면에 보이게 한다.
 *
 * ⚠️ **이제 이 패널이 유일한 선택지다.** [GameSetupLobby]와 대국 화면 메뉴(`GameMenuSection`)가
 * 이것만 그린다 — 분기하던 `GameSetupUxMode`는 #73이, 짝이던 심플 레이아웃(`ScoringAndBoardSettingsPanel`)은
 * #76이 지웠다(2026-09-05). 설정 화면의 사본은 #256(2026-10-13)에서 빠졌다.
 *
 * ## ⚠️ 판 크기·접바둑은 진행 중 대국에서 잠긴다(백로그 #75, 2026-09-05 사용자 결정)
 * 심플 레이아웃이 갖고 있던 게이팅을 이 패널에 **다시 만들었다**(#73·#76이 그 표현을 지웠고,
 * 그때 되살릴지가 미정이었다). 사용자 결정의 근거: *"굳이 대국 중에 다른 대국 설정이 필요한가,
 * 나중에 대국 시작할 때 하면 될 일"* — **로비가 그 자리이고, 그쪽은 잠그지 않는다.**
 *
 * ## ⚠️ 2026-09-10: **넷을 함께 잠근다**(계가·덤 포함)
 * 그전에는 판 크기·접바둑만 잠그고 *"판의 모양을 바꾸는 것과 셈법을 바꾸는 것은 뜻이 다르다"*
 * 는 이유로 계가·덤을 열어 뒀다. 사용자 실사용에서 **그 구분이 오히려 사고로 읽혔다** —
 * 넷이 같은 베이지 칸이라 흐린 글자만으로는 구분되지 않아 *"비활성처럼 보이는데 눌리고,
 * 심지어 값이 바뀐다"* 가 됐다(2026-09-10 사용자 제보).
 * · **덤을 바꾸면 이미 둔 판의 점수가 소급해 바뀐다** — 형세·승률·최종 판정이 한꺼번에
 *   달라진다. 계가 방식도 같은 계통이다. 진행 중 대국에서 **안전한 변경이 아니다.**
 * · 잘못 시작했다면 기권하고 다시 여는 비용이 낮다는 것이 사용자 판단이다.
 * · 그래서 규칙이 *"대국 중에는 대국 설정을 못 바꾼다"* 하나로 단순해졌다.
 *
 * ⚠️ **잠글지는 이 패널이 아니라 부르는 쪽이 정한다** — 로비는 늘 열고(넘기지 않는다), 대국 화면
 * 메뉴는 조건 없이 잠근다(`false`). 「둔 수가 있고 안 끝났으면 잠금」이라는 #75의 조건 판정은 그것을
 * 쓰던 설정 화면의 사본이 #256에서 빠지며 함께 지웠다. 대국 화면 밖에 이 패널을 다시 두어 잠금이
 * 필요해지면 그 판정을 다시 세울 것 — `isGameEnded` 하나로 판단하면 **대국을 한 번도 하지 않은
 * 사용자에게도 잠기고**, 이어할 저장 대국을 빼먹으면 **앱을 껐다 켜는 것만으로 풀린다.**
 */
@Composable
internal fun CompactScoringAndBoardSettingsPanel(
    ruleset: Ruleset,
    boardSize: BoardSize,
    handicapCount: Int,
    komi: Double,
    onRulesetChange: (Ruleset) -> Unit,
    onBoardSizeChange: (BoardSize) -> Unit,
    onHandicapCountChange: (Int) -> Unit,
    onKomiChange: (Double) -> Unit,
    /**
     * 대국 설정 네 칸(계가·덤·판 크기·접바둑)을 바꿀 수 있는가. 로비는 넘기지 않아 기본값 `true`(늘 대국
     * 시작 전이다), 대국 화면 메뉴는 조건 없이 `false`를 넘긴다(2026-09-10 사용자 결정).
     * ⚠️ 이름이 `...BoardShape`가 아닌 이유는 2026-09-10에 **계가·덤까지 범위가 넓어졌기** 때문이다.
     */
    canChangeMatchSetup: Boolean = true,
) {
    val strings = LocalUiStrings.current
    val handicapOptions = listOf(0) + (2..boardSize.maxHandicapCount).toList()

    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Space10)) {
        // 1행: 바둑판 크기 / 접바둑
        Row(
            // ⚠️ **`IntrinsicSize.Min`으로 묶는다**(백로그 #107). 아래 칸 글자가 두 줄로 접히면
            // 그 칸만 높아져 짝이 어긋난다 — 출석판이 같은 처방으로 고쳤다(#64 ⓐ, 함정 9번).
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space10),
        ) {
            CompactSettingDropdownCell(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                valueText = strings.compactBoardSizeLabel(boardSize),
                options = listOf(BoardSize.Nine, BoardSize.Thirteen, BoardSize.Nineteen),
                optionLabel = { size -> boardSizeNotation(size) },
                onSelected = onBoardSizeChange,
                enabled = canChangeMatchSetup,
            )
            CompactSettingDropdownCell(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                valueText = strings.compactHandicapLabel(handicapCount),
                options = handicapOptions,
                optionLabel = strings::compactHandicapValueLabel,
                onSelected = onHandicapCountChange,
                enabled = canChangeMatchSetup,
            )
        }
        // 2행: 계가 방식 / 덤
        Row(
            // ⚠️ **`IntrinsicSize.Min`으로 묶는다**(백로그 #107). 아래 칸 글자가 두 줄로 접히면
            // 그 칸만 높아져 짝이 어긋난다 — 출석판이 같은 처방으로 고쳤다(#64 ⓐ, 함정 9번).
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space10),
        ) {
            CompactSettingDropdownCell(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                valueText = strings.compactRulesetLabel(ruleset),
                options = Ruleset.entries,
                optionLabel = strings::compactRulesetValueLabel,
                onSelected = onRulesetChange,
                enabled = canChangeMatchSetup,
            )
            CompactSettingDropdownCell(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                valueText = strings.compactKomiLabel(komi),
                options = KomiOptions,
                optionLabel = strings::komiValueLabel,
                onSelected = onKomiChange,
                enabled = canChangeMatchSetup,
            )
        }
        // ⚠️ **잠근 이유를 반드시 말한다.** 눌러도 안 열리는 칸을 이유 없이 두면 고장으로 읽힌다 —
        // 사용자가 이 항목을 만든 계기도 *"바꿨는데 왜 그대로지"* 라는 어긋남이었다.
        if (!canChangeMatchSetup) {
            Text(
                text = strings.matchSetupLockedDuringGame,
                fontSize = AppTextSize.Text12,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

/**
 * 콤팩트 그리드 한 칸 — 버튼 텍스트 자체가 "라벨 (값)" 형태라 셀 위 별도 작은 라벨을
 * 두지 않는다(버튼 하나만 봐도 무엇을 어떤 값으로 설정했는지 알 수 있게). 탭하면
 * [DropdownMenu]로 다른 값을 고를 수 있다.
 */
@Composable
private fun <T> CompactSettingDropdownCell(
    valueText: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 행이 `IntrinsicSize.Min`이므로 배경도 그 높이를 채워야 짝이 나란히 보인다.
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(AppRadius.Corner12))
                // ⚠️ `clickable(enabled = false)`로 둔다 — 아예 빼면 **잠긴 칸이 부모의 클릭을
                // 대신 받는다.** 여기서는 부모가 스크롤이라 잠긴 칸을 눌렀을 때 엉뚱하게 반응한다.
                .clickable(enabled = enabled) { expanded = true }
                .padding(horizontal = AppSpacing.Space14, vertical = AppSpacing.Space12),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = valueText,
                fontSize = AppTextSize.Text16,
                fontWeight = FontWeight.Bold,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    // 잠긴 것이 **보여야** 한다 — 색만 흐리게 하고 값은 그대로 읽히게 둔다.
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DisabledAlpha)
                },
                // ⚠️ **1줄이면 값이 잘린다** — 옛 「크게」(1.3배, #106 — 2026-11-23 QA-05로 없앴다)에서
                // 실기로 `바둑판 (13…` 으로 잘렸다. 지금은 영어 · iOS 넓은 글꼴 · 360dp 몫으로 2줄을 남긴다.
                // 고정 높이를 주지 않으므로 접혀도 칸이 함께 자란다(함정 9번).
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "▾",
                fontSize = AppTextSize.Text12,
                color = if (enabled) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.secondary.copy(alpha = DisabledAlpha)
                },
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        expanded = false
                        onSelected(option)
                    },
                )
            }
        }
    }
}

/** 잠긴 칸의 불투명도. 값은 계속 읽혀야 하므로 완전히 흐리게 하지 않는다. */
private const val DisabledAlpha = 0.38f
