package com.worksoc.goaicoach.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.worksoc.goaicoach.application.gamehistory.GameHistoryEntry
import com.worksoc.goaicoach.application.gamehistory.ReferenceGameHistoryId
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.ui.designsystem.AppBorderWidth
import com.worksoc.goaicoach.ui.designsystem.AppRadius
import com.worksoc.goaicoach.ui.designsystem.AppSpacing
import com.worksoc.goaicoach.ui.designsystem.StonePalette
import com.worksoc.goaicoach.ui.l10n.UiStrings
import com.worksoc.goaicoach.ui.l10n.boardSizeNotation
import com.worksoc.goaicoach.ui.l10n.gameHistoryReferenceLabelFor
import com.worksoc.goaicoach.ui.l10n.seatLabelsWithRanksFor

/**
 * 대국 기록 요약 — **목록 행과 다시보기 머리말이 같은 것을 그린다**(백로그 #156). 두 벌로 적으면 한쪽만 고쳐지는 사고가 난다.
 *
 * **두 줄이다**(2026-12-19 사용자 결정, 한국어 문구 감사 ② ⓐ 「칸으로 묶기」 — 실제 화면 위 합성 셋을 보고 골랐다):
 * - 첫 줄 — `[10.13] [19×19] [호선] [흑 21.5집승]` : 날짜 · 판 크기 · 호선/접바둑 · 결과를 **테두리 칸**에 하나씩.
 * - 둘째 줄 — `사람 ● : ○ AI 14급` : 흑 자리 · 흑돌 : 백돌 · 백 자리.
 *
 * ⚠️ **이 배치가 2026-09-06의 구분자 「 · 」(#108)를 갈아 끼웠다** — 다섯 항목이 서로 다른 축이라는 것을 점보다 칸이 더
 * 분명히 보인다(사용자: *"가운데 점보다 더 명확한 구분"*). 대진은 칸 넷과 성격이 달라(누가 누구와 두었나) 둘째 줄로 내렸다.
 * ⚠️ **결과는 사람 기준(승/패)이 아니라 진영 기준(백 불계승)이다**(#151, 2026-09-18 사용자) — 사람:사람 · AI:AI 대국도
 * 기록되므로 "승/패"가 누구의 승패인지 말할 수 없는 줄이 생긴다. 시각은 적지 않는다(#151).
 * ⚠️ **참고 기보는 날짜 칸에 날짜 대신 「참고 기보」를 진하게 + 강조색으로 적는다**(2026-09-20 사용자) — 언제 두었는지는 의미가
 * 없고, "실기록이 아니라 예시"가 한눈에 보여야 한다.
 * ⚠️ **돌은 이모지(⚫⚪)가 아니라 직접 그린다** — 다크 모드에서 ⚫ 이모지는 배경에 묻힌다(2026-12-18 합성 화면에서 제안 → 사용자가 ⓐ로
 * 확인). 윤곽은 onSurface의 반투명이라(머리말에서 글자가 secondary여도 같다) 밝은 바탕의 흰 돌과 어두운 바탕의 검은 돌이 둘 다 보인다.
 * ⚠️ **흑:백 차례** — 바둑은 흑이 먼저 두므로 늘 흑 자리를 앞에 쓴다(뒤집으면 같은 판이 다른 판처럼 읽힌다). 두 자리는
 * [seatLabelsWithRanksFor]가 `흑 to 백`으로 준다.
 *
 * [compact]는 다시보기 머리말 — 판이 높이에 맞춰 그려지는 화면이라 칸 글자는 한 단계(14→12sp), 대진 줄은 두 단계(16→12sp) 작게,
 * 색을 secondary로 두고,
 * 칸 넷과 대진을 한 흐름으로 잇는다(아래 주석). 칸이 한 줄에 안 들어가면(영어 「… by resignation」 등) 칸째 다음 줄로
 * 넘어간다 — 칸 안의 글자는 꺾이지 않는다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GameHistorySummary(
    entry: GameHistoryEntry,
    strings: UiStrings,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val typography = MaterialTheme.typography
    val chipStyle = if (compact) typography.bodySmall else typography.bodyMedium
    val matchupStyle = if (compact) typography.bodySmall else typography.bodyLarge
    val textColor = if (compact) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
    val isReference = entry.id == ReferenceGameHistoryId
    val chips = listOf(
        if (isReference) gameHistoryReferenceLabelFor(strings.language) else formatHistoryMonthDay(entry.playedAtMillis, strings.language),
        boardSizeNotation(entry.boardSize),
        handicapPhrase(strings, entry.handicapCount),
        strings.gameHistoryOutcomeLabel(entry.winner, entry.isResign, entry.margin),
    )
    val chipViews: @Composable () -> Unit = {
        chips.forEachIndexed { index, text ->
            val emphasized = isReference && index == 0
            SummaryChip(
                text = text,
                style = chipStyle,
                color = if (emphasized) MaterialTheme.colorScheme.primary else textColor,
                bold = emphasized,
                compact = compact,
            )
        }
    }
    val (black, white) = seatLabelsWithRanksFor(strings, entry.playerSetup)
    val matchupView: @Composable () -> Unit = {
        val stoneSize = if (compact) SummaryStoneCompactSize else SummaryStoneSize
        // ⚠️ 여기서 낭독을 묶지(mergeDescendants) 않는다 — 묶으면 목록 행의 누르는 자리(clickable이 묶는다)에서 이 줄만 떨어져
        // 누를 수 없는 따로의 낭독 자리가 된다. 묶는 것은 부모의 일이다(목록 행: clickable · 머리말: 아래 FlowRow).
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space4),
        ) {
            Text(text = black, style = matchupStyle, color = textColor, maxLines = 1)
            SummaryStone(StonePalette.Black, stoneSize, strings.colorLabel(StoneColor.Black))
            Text(text = ":", style = matchupStyle, color = textColor)
            SummaryStone(StonePalette.White, stoneSize, strings.colorLabel(StoneColor.White))
            Text(text = white, style = matchupStyle, color = textColor, maxLines = 1)
        }
    }
    if (compact) {
        // 머리말은 칸 넷과 대진을 **한 흐름**으로 잇는다 — 오른쪽 빠른 버튼 때문에 폭이 좁아(360dp 폰에서 약 196dp) 칸 줄과
        // 대진 줄을 따로 두면 칸이 두 줄로 꺾여 머리말이 세 줄이 되고, 판이 그만큼 작아진다(#275 — 머리말 한 줄 = 판 한 줄).
        // 흐름으로 이으면 예전 「 · 」 한 줄 요약이 꺾이던 두 줄과 같은 높이에 든다(2026-12-19 에뮬레이터).
        FlowRow(
            // 머리말에는 누르는 부모가 없다 — 예전 한 줄 글처럼 낭독 한 자리로 묶는다.
            modifier = modifier.semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space4),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Space4),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            chipViews()
            matchupView()
        }
    } else {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(AppSpacing.Space6)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space6),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Space4),
            ) {
                chipViews()
            }
            matchupView()
        }
    }
}

/** 칸 하나 — 글자는 꺾지 않는다(넘치면 [FlowRow]가 칸째 다음 줄로 보낸다). */
@Composable
private fun SummaryChip(text: String, style: TextStyle, color: Color, bold: Boolean, compact: Boolean) {
    Text(
        text = text,
        style = style,
        color = color,
        fontWeight = if (bold) FontWeight.Bold else null,
        maxLines = 1,
        softWrap = false,
        // 아주 좁은 화면에서 칸 하나가 줄 폭보다 길면 잘린 글자 대신 「…」로 보인다.
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .border(AppBorderWidth.Hairline, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(AppRadius.Corner8))
            // 좌우 6dp — 8dp였을 때 360dp 폰에서 「참고 기보 · 13×13 · 접바둑(2) · 백 0.5집승」의 넷째 칸이 다음 줄로 꺾였다(2026-12-19 에뮬레이터).
            .padding(
                horizontal = if (compact) AppSpacing.Space4 else AppSpacing.Space6,
                vertical = if (compact) 1.dp else AppSpacing.Space2,
            ),
    )
}

/** 그린 돌 — 화면 낭독기는 「흑」 · 「백」으로 읽는다. */
@Composable
private fun SummaryStone(fill: Color, size: Dp, description: String) {
    Box(
        modifier = Modifier
            .size(size)
            .background(fill, CircleShape)
            .border(AppBorderWidth.Hairline, MaterialTheme.colorScheme.onSurface.copy(alpha = SummaryStoneOutlineAlpha), CircleShape)
            .semantics { contentDescription = description },
    )
}

/** 대진 줄의 돌 지름 — 둘째 줄 글자(bodyLarge 16sp)의 몸통 높이에 맞춘다. 스레드가 정했다. */
private val SummaryStoneSize = 14.dp

/** 다시보기 머리말(bodySmall 12sp)의 돌 지름. */
private val SummaryStoneCompactSize = 11.dp

/**
 * 돌 윤곽의 진하기 — 0.45였을 때 밝은 바탕(종이색)의 흰 돌 윤곽이 대비 약 2.5:1로 흐렸다(검토, 2026-12-19). 0.6이면 밝은 모드 약 4:1 ·
 * 어두운 모드의 검은 돌 약 5:1. 스레드가 정했다.
 */
private const val SummaryStoneOutlineAlpha = 0.6f

/** 「접바둑(5)」 · 「호선」 — [UiStrings.gameModeLabel]과 달리 「대국 방식:」 접두어 없는 짧은 조각. */
private fun handicapPhrase(strings: UiStrings, handicapCount: Int): String =
    if (handicapCount == 0) {
        strings.handicapEvenGameLabel
    } else {
        "${strings.handicap}($handicapCount)"
    }
