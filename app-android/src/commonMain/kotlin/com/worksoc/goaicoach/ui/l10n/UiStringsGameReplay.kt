package com.worksoc.goaicoach.ui.l10n

import com.worksoc.goaicoach.application.gamehistory.BranchedGameBlock
import com.worksoc.goaicoach.application.gamehistory.ScoreSwingMaxCount
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 대국 다시보기 화면의 문구(백로그 #156).
 *
 * ⚠️ **[UiStrings]의 `val` 필드로 넣지 않고 여기 표로 둔다.** 그 데이터 클래스는 이미 400줄이 넘는
 * 생성자를 네 파일이 나눠 채우고 있어, 한 기능이 여섯 개를 더하면 네 파일이 함께 커진다 —
 * `UiStringsBoardControls.kt`·`UiStringsStudyVideos.kt`가 먼저 간 길이다.
 *
 * ⚠️ **그 대신 리플렉션 그물 밖이다**(함정 10). `UiStringsTest`는 [UiStrings]의 `String` 필드만
 * 훑으므로 여기 표는 **손으로 짠 그물**(`UiStringsGameReplayTest`)이 지킨다 — 지우지 말 것.
 */
private val Titles: Map<UiLanguage, String> = mapOf(
    UiLanguage.Korean to "대국 다시보기",
    UiLanguage.English to "Game replay",
    UiLanguage.Japanese to "対局リプレイ",
    UiLanguage.ChineseSimplified to "对局回放",
)

/** 목록 행의 "다시보기" 꼬리표 — 리플레이 본문이 저장된 기록에만 붙는다. */
private val RowBadges: Map<UiLanguage, String> = mapOf(
    UiLanguage.Korean to "다시보기",
    UiLanguage.English to "Replay",
    UiLanguage.Japanese to "リプレイ",
    UiLanguage.ChineseSimplified to "回放",
)

/**
 * 번들 참고 기보 행(2026-09-20 사용자 요청) — 대국 기록 목록 맨 위에 항상 고정 노출되는
 * 예시 판의 요약 첫 칸(날짜 칸)에 날짜 대신 쓰는 라벨. `ReferenceGameHistoryId` 판별과 진하게 + 강조색은
 * `GameHistorySummary.kt`의 `GameHistorySummary`가 한다.
 */
private val ReferenceGameLabels: Map<UiLanguage, String> = mapOf(
    UiLanguage.Korean to "참고 기보",
    UiLanguage.English to "Reference game",
    UiLanguage.Japanese to "参考棋譜",
    UiLanguage.ChineseSimplified to "参考棋谱",
)

/**
 * 대국 기록 행의 한 줄 평 자리(요약 두 줄 아래, 2026-09-20 사용자 요청) — 한 줄 평이 아직 없는 기록에서, 그 자리가
 * 눌러서 입력할 수 있는 자리임을 알리는 안내문. 참고 기보(고정값이라 늘 채워져 있다)에는
 * 쓰이지 않는다.
 */
private val NotePlaceholders: Map<UiLanguage, String> = mapOf(
    UiLanguage.Korean to "눌러서 한 줄 평을 남겨 보세요",
    UiLanguage.English to "Tap to add a one-line note",
    UiLanguage.Japanese to "タップして一言メモを入力",
    UiLanguage.ChineseSimplified to "点击输入一句话评价",
)

/** 한 줄 평 입력 다이얼로그의 제목. */
private val NoteDialogTitles: Map<UiLanguage, String> = mapOf(
    UiLanguage.Korean to "한 줄 평",
    UiLanguage.English to "One-line note",
    UiLanguage.Japanese to "一言メモ",
    UiLanguage.ChineseSimplified to "一句话评价",
)

/**
 * 리플레이 본문이 없는 옛 기록을 눌렀을 때.
 *
 * ⚠️ **"준비 중"이라고 말하지 않는다** — 기다려도 생기지 않는다. 2026-09-18 이전 기록에는
 * 수순이 **저장된 적이 없어서**(#151) 영영 못 연다. 기조: 저절로 풀리지 않는 것은 그렇게 말한다.
 */
private val Unavailable: Map<UiLanguage, String> = mapOf(
    UiLanguage.Korean to "이 대국에는 수순 기록이 남아 있지 않아 다시볼 수 없습니다.",
    UiLanguage.English to "This game has no stored move record, so it cannot be replayed.",
    UiLanguage.Japanese to "この対局には手順の記録が残っていないため、リプレイできません。",
    UiLanguage.ChineseSimplified to "该对局没有保存手顺记录，无法回放。",
)

/**
 * 수순 표시 체크박스의 라벨(백로그 #156, 2026-09-19 사용자 — 타이틀 줄 오른쪽 끝 체크박스).
 *
 * ⚠️ **[UiStrings.moveNumbers]("수순 번호")와 다른 문구다** — 그건 대국 중 설정 메뉴의 스위치
 * 라벨이고, 여기는 체크박스 옆 짧은 라벨이다. 같은 개념이라고 하나로 합치면 다음 사람이
 * 설정 메뉴 쪽 문구를 조사 없이 여기서도 바꾸게 된다.
 */
private val ShowMoveNumbersLabels: Map<UiLanguage, String> = mapOf(
    UiLanguage.Korean to "수순 표시",
    UiLanguage.English to "Move #",
    UiLanguage.Japanese to "手数表示",
    UiLanguage.ChineseSimplified to "显示手数",
)

private val StartPosition: Map<UiLanguage, String> = mapOf(
    UiLanguage.Korean to "시작 국면",
    UiLanguage.English to "Start",
    UiLanguage.Japanese to "開始局面",
    UiLanguage.ChineseSimplified to "开局",
)

private val ScoreSectionTitles: Map<UiLanguage, String> = mapOf(
    UiLanguage.Korean to "형세 지표",
    UiLanguage.English to "Score trend",
    UiLanguage.Japanese to "形勢グラフ",
    UiLanguage.ChineseSimplified to "形势走势",
)

/**
 * 형세가 한 번도 기록되지 않은 판.
 *
 * ⚠️ **빈 그래프를 0으로 그리지 않기 위한 문구다**(#156 착수 전 경고). 0.0은 "호각"이라는
 * 뜻이 있어서, 재지 않은 구간을 0으로 채우면 그래프가 적극적으로 거짓말을 한다.
 */
private val NoScoreData: Map<UiLanguage, String> = mapOf(
    UiLanguage.Korean to "이 대국에는 형세 기록이 없습니다.",
    UiLanguage.English to "No score estimates were recorded in this game.",
    UiLanguage.Japanese to "この対局には形勢の記録がありません。",
    UiLanguage.ChineseSimplified to "该对局没有形势记录。",
)

/**
 * 변곡점을 **잴 수 없는** 판 — 연속한 두 수가 모두 신경망 평가인 곳이 하나도 없다([canMeasureScoreSwings]).
 *
 * ⚠️ 이때는 "변곡점이 없었다"가 아니라 **"잴 자료가 없었다"** 고 말해야 한다.
 * ⚠️ **"없어"가 아니라 "부족해"다**(2026-10-01 사용자, 백로그 #207) — 엔진이 준비되지 않은 판도 로컬 영역 계산은
 * 쌓여서 바로 위 형세 그래프는 그려진다. "기록이 없다"고 하면 눈앞의 그래프와 어긋난다.
 */
private val NoScoreDataForSwings: Map<UiLanguage, String> = mapOf(
    UiLanguage.Korean to "이 대국에는 형세 기록이 부족해 변곡점을 표시할 수 없습니다.",
    UiLanguage.English to "This game doesn't have enough score records to show turning points.",
    UiLanguage.Japanese to "この対局には形勢の記録が足りず、変局点を表示できません。",
    UiLanguage.ChineseSimplified to "该对局的形势记录不足，无法显示转折点。",
)

/**
 * 재 봤더니 임계를 넘은 수가 없던 판(2026-10-01 사용자, 백로그 #207).
 *
 * ⚠️ **"최적 수순"이라고 말하지 않는다** — 재는 것은 *연속한 두 수 사이에 임계 이상 흔들린 적이 없다*
 * 뿐이고, 그 평가도 탐색 없는 신경망 1회의 대략값이다. 매 수 몇 집씩 잃은 판도 여기에 온다.
 * 그래서 실제로 잰 것("안정적")만 말한다(사용자 확인).
 */
private val NoScoreSwings: Map<UiLanguage, String> = mapOf(
    UiLanguage.Korean to "변곡점 없이 안정적으로 진행되었습니다.",
    UiLanguage.English to "No turning points — the game stayed steady.",
    UiLanguage.Japanese to "変局点なく安定して進みました。",
    UiLanguage.ChineseSimplified to "没有转折点，对局进行平稳。",
)

/**
 * 「현 지점부터 커스텀 새 대국하기」 버튼(백로그 #172).
 *
 * ⚠️ **수순 번호를 문구에 넣는다** — 이 버튼은 *"지금 보고 있는 그 자리"* 에서 갈라진다는 것이
 * 전부이고, 번호가 없으면 어느 국면에서 시작하는지 화면 어디에서도 다시 확인할 수 없다
 * (타이틀의 "17 / 240"은 버튼과 떨어져 있다). 확인 팝업을 한 번 더 두는 대신 **라벨이 말하게**
 * 한 것이다(2026-09-20 결정).
 */
private val BranchLabels: Map<UiLanguage, (Int) -> String> = mapOf(
    UiLanguage.Korean to { moveNumber: Int -> "${moveNumber}수부터 새 대국" },
    UiLanguage.English to { moveNumber: Int -> "New game from move $moveNumber" },
    UiLanguage.Japanese to { moveNumber: Int -> "$moveNumber 手目から新規対局" },
    UiLanguage.ChineseSimplified to { moveNumber: Int -> "从第 $moveNumber 手开始新对局" },
)

/** 0수(시작 국면)에서 갈라질 때 — 붙일 번호가 없다. */
private val BranchFromStartLabels: Map<UiLanguage, String> = mapOf(
    UiLanguage.Korean to "시작 국면부터 새 대국",
    UiLanguage.English to "New game from the start",
    UiLanguage.Japanese to "開始局面から新規対局",
    UiLanguage.ChineseSimplified to "从开局开始新对局",
)

/**
 * 새 대국을 시작할 수 없을 때 버튼 아래 붙는 사유 — 이유([BranchedGameBlock])마다 한 줄. 승급 대국의 기록이면 어느 수순에서도
 * 풀리지 않으므로 「한 수 전으로 돌아가라」고 말하지 않는다(#312).
 *
 * ⚠️ **비활성만으로는 이유가 안 보인다**(함정 42) — 다시보기는 **마지막 수에서 열리므로**(#156)
 * 기권·종국으로 끝난 판에서는 들어오자마자 눌리지 않는 버튼을 보게 된다. "왜"가 없으면 고장이다.
 * 기조대로 *"기다리면 된다"* 고 말하지 않는다 — 한 수 전으로 돌아가면 **지금** 풀린다.
 */
private val BranchBlockedReasons: Map<BranchedGameBlock, Map<UiLanguage, String>> = mapOf(
    BranchedGameBlock.FinishedPosition to mapOf(
        UiLanguage.Korean to "이미 끝난 국면입니다. 한 수 전으로 돌아가면 그 자리에서 새 대국을 시작할 수 있습니다.",
        UiLanguage.English to "This position is already finished. Step back one move to branch from there.",
        UiLanguage.Japanese to "すでに終局した局面です。一手戻ればそこから新規対局を始められます。",
        UiLanguage.ChineseSimplified to "该局面已经结束。回退一手即可从那里开始新对局。",
    ),
    BranchedGameBlock.RankMeasureGame to mapOf(
        UiLanguage.Korean to "승급 대국 기록에서는 새 대국을 시작할 수 없습니다.",
        UiLanguage.English to "You can't start a new game from a Rank Match record.",
        UiLanguage.Japanese to "昇級対局の記録からは新規対局を始められません。",
        UiLanguage.ChineseSimplified to "无法从升级对局的记录开始新对局。",
    ),
)

/**
 * 진행 중인 **다른** 대국이 저장 슬롯에 있을 때 분기 전에 묻는 말(백로그 #172).
 *
 * ⚠️ **[UiStrings.overwriteWarningMessage]를 그대로 쓰지 않는다** — 그 문구는 *"대국 설정으로
 * 이동하시겠습니까?"* 로 끝난다. 분기는 설정 화면을 **거치지 않고** 바로 판에 서므로, 그대로
 * 가져다 쓰면 일어나지 않을 일을 묻게 된다(함정 39: 안내는 실제로 일어날 일을 말한다).
 * 앞 절(*"그 대국은 이어서 둘 수 없다"*)은 같은 일이라 같은 말로 남기고 **마지막 물음만** 바꿨다.
 * 제목은 홈과 **같은 것**([UiStrings.overwriteWarningTitle])을 쓴다 — 같은 일에 같은 머리말.
 */
private val BranchOverwriteMessages: Map<UiLanguage, (Int) -> String> = mapOf(
    UiLanguage.Korean to { moveNumber: Int ->
        "저장된 대국이 있습니다. 새 대국을 시작하면 그 대국은 이어서 둘 수 없습니다. " +
            "${moveNumber}수 자리에서 새 대국을 시작할까요?"
    },
    UiLanguage.English to { moveNumber: Int ->
        "A saved match exists. Starting a new match means you can no longer resume it. " +
            "Start a new game from move $moveNumber?"
    },
    UiLanguage.Japanese to { moveNumber: Int ->
        "保存された前回の対局が存在します。新しい対局を開始すると前回の対局は再開できなくなります。" +
            "$moveNumber 手目から新しい対局を始めますか？"
    },
    UiLanguage.ChineseSimplified to { moveNumber: Int ->
        "存在已保存的前局。开始新对局后将无法继续之前的对局。" +
            "要从第 $moveNumber 手开始新对局吗？"
    },
)

internal fun gameReplayTitleFor(language: UiLanguage): String = Titles.getValue(language)

internal fun gameHistoryReferenceLabelFor(language: UiLanguage): String =
    ReferenceGameLabels.getValue(language)

/**
 * 대국 기록 우측 상단 「☐ 10수 이하 기록 제외하기」(백로그 #208). 수는 호출부의 상수가 정본이다 — 문구에 박지 않는다.
 */
internal fun gameHistoryHideShortGamesLabelFor(language: UiLanguage, maxMoves: Int): String =
    when (language) {
        UiLanguage.Korean -> "${maxMoves}수 이하 기록 제외하기"
        UiLanguage.English -> "Hide games of $maxMoves moves or fewer"
        UiLanguage.Japanese -> "$maxMoves 手以下の記録を除外"
        UiLanguage.ChineseSimplified -> "隐藏 $maxMoves 手以内的记录"
    }

internal fun gameHistoryNotePlaceholderFor(language: UiLanguage): String =
    NotePlaceholders.getValue(language)

internal fun gameHistoryNoteDialogTitleFor(language: UiLanguage): String =
    NoteDialogTitles.getValue(language)

internal fun gameReplayRowBadgeFor(language: UiLanguage): String = RowBadges.getValue(language)

internal fun gameReplayUnavailableFor(language: UiLanguage): String = Unavailable.getValue(language)

internal fun gameReplayStartPositionFor(language: UiLanguage): String = StartPosition.getValue(language)

internal fun gameReplayShowMoveNumbersLabelFor(language: UiLanguage): String =
    ShowMoveNumbersLabels.getValue(language)

internal fun gameReplayScoreSectionFor(language: UiLanguage): String = ScoreSectionTitles.getValue(language)

internal fun gameReplayNoScoreDataFor(language: UiLanguage): String = NoScoreData.getValue(language)

/**
 * 「변곡점」 절 제목 — `변곡점(최대 5개)`(2026-09-20 "큰 실수"를 대체, 2026-10-01 개수 명시 — 백로그 #207).
 *
 * ⚠️ **"실수"가 아니라 "형세가 흔들린 지점"이다** — [deriveScoreSwingHighlights]가 사람·AI
 * 구분 없이 모든 수순을 보므로, "누구의 잘못"이라는 함의가 없는 이름이어야 한다.
 * ⚠️ **개수를 문구에 박지 않는다** — [ScoreSwingMaxCount] 하나가 정본이고 네 언어가 그 값을 따라온다.
 * 버튼이 그보다 적게 뜨는 판이 많으므로 "최대"가 빠지면 안 된다.
 */
/**
 * 변곡점 제목 옆에 잠깐 붙는 한 마디 — 급수 캐릭터와 둔 판의 형세 기록을 주 모델로 다시 재는 동안(백로그 #215).
 * 재는 대로 변곡점 칩이 바뀌므로, 화면이 저 혼자 달라지는 까닭을 말해 준다. 끝나면 사라진다.
 */
internal fun gameReplayRemeasuringScoresFor(language: UiLanguage): String =
    when (language) {
        UiLanguage.Korean -> "형세 다시 재는 중…"
        UiLanguage.English -> "Re-checking scores…"
        UiLanguage.Japanese -> "形勢を再計測中…"
        UiLanguage.ChineseSimplified -> "正在重新评估形势…"
    }

internal fun gameReplayScoreSwingSectionFor(
    language: UiLanguage,
    maxCount: Int = ScoreSwingMaxCount,
): String =
    when (language) {
        UiLanguage.Korean -> "변곡점(최대 ${maxCount}개)"
        UiLanguage.English -> "Turning points (up to $maxCount)"
        UiLanguage.Japanese -> "変局点（最大 $maxCount 手）"
        UiLanguage.ChineseSimplified -> "转折点（最多 $maxCount 手）"
    }

internal fun gameReplayNoScoreDataForSwingsFor(language: UiLanguage): String =
    NoScoreDataForSwings.getValue(language)

internal fun gameReplayNoScoreSwingsFor(language: UiLanguage): String = NoScoreSwings.getValue(language)

internal fun gameReplayBranchLabelFor(language: UiLanguage, moveNumber: Int): String =
    if (moveNumber <= 0) {
        BranchFromStartLabels.getValue(language)
    } else {
        BranchLabels.getValue(language)(moveNumber)
    }

internal fun gameReplayBranchBlockedFor(language: UiLanguage, block: BranchedGameBlock): String =
    BranchBlockedReasons.getValue(block).getValue(language)

internal fun gameReplayBranchOverwriteMessageFor(language: UiLanguage, moveNumber: Int): String =
    BranchOverwriteMessages.getValue(language)(moveNumber)

/**
 * 제목 뒤에 붙는 고르는 방식 — **큰 순으로 고르고, 보여 주는 차례는 수순**이다
 * ([deriveScoreSwingHighlights]의 정렬 두 번, 2026-10-01 사용자 — 백로그 #207).
 *
 * ⚠️ **임계(5점)는 문구에 넣지 않는다**(사용자 선택) — "최대 5개"와 "5점"이 한 줄에 겹치면 간결하지 않다.
 * 옛 문구 *"이전 수 대비 3 집 이상 증감한 수"* 는 임계만 말하고 개수 상한을 말하지 않았다.
 */
internal fun gameReplayScoreSwingCriterionFor(language: UiLanguage): String =
    when (language) {
        UiLanguage.Korean -> "변동이 큰 순으로 골라 수순대로"
        UiLanguage.English -> "biggest swings, in move order"
        UiLanguage.Japanese -> "変動の大きい順に選び手順どおりに"
        UiLanguage.ChineseSimplified -> "按波动大小选出，按手顺排列"
    }

/**
 * 변곡점 버튼 하나의 라벨 — `1수: -9.5`(2026-09-20 사용자 리메이크). 부호는 그대로 보여준다
 * (양수 = 백에게, 음수 = 흑에게 유리해진 방향) — "실착"이 아니므로 손실 단위(집)도, 항상
 * 음수인 손실 표기도 더 이상 쓰지 않는다.
 */
internal fun gameReplayScoreSwingChipLabelFor(
    language: UiLanguage,
    moveNumber: Int,
    swing: Double,
): String {
    val magnitude = pointsText(abs(swing))
    val signedValue = if (swing >= 0.0) "+$magnitude" else "-$magnitude"
    return when (language) {
        UiLanguage.Korean -> "${moveNumber}수: $signedValue"
        UiLanguage.English -> "Move $moveNumber: $signedValue"
        UiLanguage.Japanese -> "$moveNumber 手目: $signedValue"
        UiLanguage.ChineseSimplified -> "第 $moveNumber 手: $signedValue"
    }
}

/** 기록이 중간에 끊긴 판 — 어디까지 되짚었는지 정직하게 말한다. */
internal fun gameReplayTruncatedFor(language: UiLanguage, moveNumber: Int): String =
    when (language) {
        UiLanguage.Korean -> "${moveNumber}수에서 기록이 어긋나 그 앞까지만 보입니다."
        UiLanguage.English -> "The record breaks at move $moveNumber; replay stops there."
        UiLanguage.Japanese -> "$moveNumber 手目で記録が合わず、そこまでの再生になります。"
        UiLanguage.ChineseSimplified -> "记录在第 $moveNumber 手出现不一致，只能回放到此处。"
    }

/** `12.5` / `10`처럼 소수점 아래 한 자리, 정수면 떼고. 「복기하기」 추천(백로그 #200)도 같은 표기를 쓴다. */
internal fun pointsText(points: Double): String {
    val rounded = (points * 10).roundToInt() / 10.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
}

/**
 * 다시보기의 형세 보기·추천 수(백로그 #218)가 **판에 아무것도 올리지 못했을 때** 띄우는 토스트 셋.
 *
 * ⚠️ **두 줄 안에 끝낸다.** 안드로이드 12부터 글자 토스트는 두 줄에서 잘린다 — 사유 한 줄 + "1회권은 차감되지 않았습니다" 한 줄로
 * 이어 붙였더니 사유가 두 줄을 다 쓰고 **정작 표 얘기가 "…"로 잘렸다**(2026-10-05 에뮬레이터). 그래서 표를 걸었던 사람에게는
 * 문장을 따로 둔다: 표 얘기가 **앞에** 온다.
 *
 * `ticketKept`는 1회권을 걸고 눌렀는가다. 차감은 결과가 나온 뒤에 하므로(`ReplayFeatureLedger`) 한 장도 나가지 않았다 —
 * 말해 주지 않으면 사용자는 잔량을 확인하러 가야 한다.
 */

/** 엔진이 바빠서 답을 못 받았다. 실패가 아니다 — 엔진이 다른 일을 하고 있으면 분석은 기다리지 않고 포기한다(`EngineOperationBusy`). */
internal fun gameReplayAnalysisBusyFor(language: UiLanguage, ticketKept: Boolean): String =
    when (language) {
        UiLanguage.Korean ->
            if (ticketKept) "엔진이 바빠 1회권을 쓰지 않았습니다. 잠시 뒤 다시 눌러 주세요." else "엔진이 바쁩니다. 잠시 뒤 다시 눌러 주세요."
        UiLanguage.English ->
            if (ticketKept) "The engine is busy, so no ticket was used. Tap again shortly." else "The engine is busy. Please tap again shortly."
        UiLanguage.Japanese ->
            if (ticketKept) "エンジンが処理中のため、1回券は使われていません。もう一度押してください。" else "エンジンが処理中です。少し待ってもう一度押してください。"
        UiLanguage.ChineseSimplified ->
            if (ticketKept) "引擎正忙，未消耗单次券。请稍后再点一次。" else "引擎正忙。请稍后再点一次。"
    }

/** 답을 내지 못했다. 예외 원문(영어)은 보이지 않는다 — 사용자가 할 일은 다시 누르기뿐이다. */
internal fun gameReplayAnalysisFailedFor(language: UiLanguage, ticketKept: Boolean): String =
    when (language) {
        UiLanguage.Korean ->
            if (ticketKept) "분석하지 못해 1회권을 쓰지 않았습니다. 다시 눌러 주세요." else "이 국면을 분석하지 못했습니다. 다시 눌러 주세요."
        UiLanguage.English ->
            if (ticketKept) "Could not analyze, so no ticket was used. Please tap again." else "Could not analyze this position. Please tap again."
        UiLanguage.Japanese ->
            if (ticketKept) "分析できなかったため、1回券は使われていません。もう一度押してください。" else "この局面を分析できませんでした。もう一度押してください。"
        UiLanguage.ChineseSimplified ->
            if (ticketKept) "未能分析，未消耗单次券。请再点一次。" else "未能分析此局面。请再点一次。"
    }

/**
 * 추천 수를 물었는데 **판 위에 올릴 후보가 없다.** 끝난 국면에서는 엔진의 추천이 통과뿐이라 그렇다 — 다시보기는 마지막 수에서
 * 열리므로 가장 먼저 눌리는 자리다. 말해 주지 않으면 버튼이 고장 난 것으로 읽힌다.
 */
internal fun gameReplayNoTopMovesFor(language: UiLanguage, ticketKept: Boolean): String =
    when (language) {
        UiLanguage.Korean ->
            if (ticketKept) "표시할 추천 수가 없어 1회권을 쓰지 않았습니다." else "이 국면엔 표시할 추천 수가 없습니다."
        UiLanguage.English ->
            if (ticketKept) "No recommended move to show, so no ticket was used." else "No recommended move to show for this position."
        UiLanguage.Japanese ->
            if (ticketKept) "表示できる推奨手がないため、1回券は使われていません。" else "この局面には表示できる推奨手がありません。"
        UiLanguage.ChineseSimplified ->
            if (ticketKept) "没有可显示的推荐着法，未消耗单次券。" else "此局面没有可显示的推荐着法。"
    }

// ── 원탭 기보 공유 & 자랑 카드 (rezen.dev/g/) ───────────────────────

internal fun gameReplayShareActionLabelFor(language: UiLanguage): String =
    when (language) {
        UiLanguage.Korean -> "기보 공유"
        UiLanguage.English -> "Share game"
        UiLanguage.Japanese -> "棋譜を共有"
        UiLanguage.ChineseSimplified -> "分享棋谱"
    }

internal fun gameReplayShareDialogTitleFor(language: UiLanguage): String =
    when (language) {
        UiLanguage.Korean -> "원탭 기보 공유 · 자랑 카드"
        UiLanguage.English -> "One-tap share & brag card"
        UiLanguage.Japanese -> "ワンタップ棋譜共有・戦績カード"
        UiLanguage.ChineseSimplified -> "一键分享棋谱 · 战绩卡"
    }

internal fun gameReplaySharePrimaryCtaFor(language: UiLanguage): String =
    when (language) {
        UiLanguage.Korean -> "원탭 기보 공유하기"
        UiLanguage.English -> "Share game link"
        UiLanguage.Japanese -> "棋譜リンクを共有"
        UiLanguage.ChineseSimplified -> "一键分享棋谱链接"
    }

internal fun gameReplayShareCopyCtaFor(language: UiLanguage): String =
    when (language) {
        UiLanguage.Korean -> "웹 링크 복사"
        UiLanguage.English -> "Copy link"
        UiLanguage.Japanese -> "リンクをコピー"
        UiLanguage.ChineseSimplified -> "复制链接"
    }

internal fun gameReplayShareOpenWebCtaFor(language: UiLanguage): String =
    when (language) {
        UiLanguage.Korean -> "웹 뷰어 · PNG 카드"
        UiLanguage.English -> "Web viewer & PNG"
        UiLanguage.Japanese -> "Webビューア・PNG"
        UiLanguage.ChineseSimplified -> "网页回放 · PNG卡"
    }

internal fun gameReplayShareCopiedNoticeFor(language: UiLanguage): String =
    when (language) {
        UiLanguage.Korean -> "서버 저장 없는 웹 기보 링크를 복사했습니다."
        UiLanguage.English -> "Serverless web replay link copied."
        UiLanguage.Japanese -> "Web棋譜リンクをコピーしました。"
        UiLanguage.ChineseSimplified -> "已复制网页棋谱回放链接。"
    }

internal fun gameReplayShareSwingLineFor(
    language: UiLanguage,
    moveNumber: Int,
    swingPoints: Double,
): String {
    val pts = pointsText(abs(swingPoints))
    return when (language) {
        UiLanguage.Korean -> "최대 승부처: ${moveNumber}수 (${pts}집 변동)"
        UiLanguage.English -> "Biggest swing: move $moveNumber ($pts pts)"
        UiLanguage.Japanese -> "最大の勝負どころ: $moveNumber 手目 (${pts}目変動)"
        UiLanguage.ChineseSimplified -> "最大转折点: 第 $moveNumber 手 (波动 ${pts} 目)"
    }
}

internal fun gameReplayShareCaptionFor(
    language: UiLanguage,
    boardSize: Int,
    blackName: String,
    whiteName: String,
    outcomeLabel: String,
    moveCount: Int,
    swingLine: String?,
    shareUrl: String,
): String {
    val swingPart = if (swingLine != null) "\n$swingLine" else ""
    return when (language) {
        UiLanguage.Korean ->
            "[포켓 바둑 코치 기보 공유]\n${boardSize}×$boardSize · $blackName(흑) vs $whiteName(백) · $outcomeLabel (${moveCount}수)$swingPart\n\n앱 없이 웹에서 수순 재생하기:\n$shareUrl"
        UiLanguage.English ->
            "[Pocket Go Coach Game Record]\n${boardSize}×$boardSize · $blackName (B) vs $whiteName (W) · $outcomeLabel ($moveCount moves)$swingPart\n\nReplay online without installing:\n$shareUrl"
        UiLanguage.Japanese ->
            "[ポケット囲碁AIコーチ 棋譜共有]\n${boardSize}×$boardSize · $blackName(黒) vs $whiteName(白) · $outcomeLabel (${moveCount}手)$swingPart\n\nブラウザで手順を再生:\n$shareUrl"
        UiLanguage.ChineseSimplified ->
            "[口袋围棋AI教练 棋谱分享]\n${boardSize}×$boardSize · $blackName(黑) vs $whiteName(白) · $outcomeLabel (共${moveCount}手)$swingPart\n\n浏览器直接打谱:\n$shareUrl"
    }
}
