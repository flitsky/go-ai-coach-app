package com.worksoc.goaicoach.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import com.worksoc.goaicoach.application.engine.EngineAnalysisClient
import com.worksoc.goaicoach.application.engine.EngineScoringClient
import com.worksoc.goaicoach.application.gamehistory.GameHistoryEntry
import com.worksoc.goaicoach.application.gamehistory.GameReplayData
import com.worksoc.goaicoach.application.gamehistory.WinRatePeriod
import com.worksoc.goaicoach.application.gamehistory.WinRateShortGameMaxMoveCount
import com.worksoc.goaicoach.application.gamehistory.buildBranchedGameSnapshot
import com.worksoc.goaicoach.application.gamehistory.gameHistoryWinRate
import com.worksoc.goaicoach.application.savedgame.SavedGameSnapshot
import com.worksoc.goaicoach.application.time.currentEpochMillis
import com.worksoc.goaicoach.persistence.ReferenceGameHistoryId
import com.worksoc.goaicoach.persistence.referenceGameHistoryEntry
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.ui.designsystem.AppSpacing
import com.worksoc.goaicoach.ui.designsystem.AppTextSize
import com.worksoc.goaicoach.ui.foundation.LocalAppPlatform
import com.worksoc.goaicoach.ui.l10n.LocalUiStrings
import com.worksoc.goaicoach.ui.l10n.UiLanguage
import com.worksoc.goaicoach.ui.l10n.UiStrings
import com.worksoc.goaicoach.ui.l10n.backNavigationLabelFor
import com.worksoc.goaicoach.ui.l10n.boardSizeNotation
import com.worksoc.goaicoach.ui.l10n.gameHistoryHideShortGamesLabelFor
import com.worksoc.goaicoach.ui.l10n.gameHistoryNoteDialogTitleFor
import com.worksoc.goaicoach.ui.l10n.gameHistoryNotePlaceholderFor
import com.worksoc.goaicoach.ui.l10n.gameHistoryReferenceLabelFor
import com.worksoc.goaicoach.ui.l10n.gameReplayBranchOverwriteMessageFor
import com.worksoc.goaicoach.ui.l10n.gameReplayRowBadgeFor
import com.worksoc.goaicoach.ui.l10n.rankMeasureTitleFor
import com.worksoc.goaicoach.ui.l10n.seatMatchupLabelWithRanksFor
import com.worksoc.goaicoach.ui.l10n.winRateNoGamesFor
import com.worksoc.goaicoach.ui.l10n.winRatePeriodLabelFor
import com.worksoc.goaicoach.ui.l10n.winRateSummaryFor
import com.worksoc.goaicoach.ui.l10n.winRateWhatCountsFor
import com.worksoc.goaicoach.ui.play.FinishedGameFlow
import com.worksoc.goaicoach.ui.play.note
import com.worksoc.goaicoach.ui.quickactions.AppQuickActions

/**
 * 3 Depth: 대국 기록 화면 — Phase 1 범위는 단순 리스트 표시만이다(기보 재분석은 다음 단계,
 * `260823-260830_OFFLINE_ENGAGEMENT_FEATURES_KICKOFF_PLAN.md` 6장). 목록은 이 화면이 직접
 * `GameHistoryStore`에서 읽어온다 — 별도 상태 훅 예산이 빠듯한 `GoCoachApp.kt`에 데이터를
 * 들고 있지 않고, 화면 진입 시점에 한 번 로드한다.
 */
@Composable
internal fun GameHistoryScreen(
    onBackClick: () -> Unit,
    /**
     * 대국 화면에서 「복기하기」로 들어왔을 때, 다시보기를 닫으면 갈 곳(백로그 #185).
     *
     * ⚠️ **나가는 문이 둘이다.** 목록에서 연 다시보기는 지금처럼 **목록**으로 돌아가고,
     * 대국 화면에서 온 것만 **그 대국 화면**으로 돌아간다 — 사용자는 목록에 들른 적이 없다.
     * 하나로 합치면 둘 중 하나는 반드시 엉뚱한 곳으로 간다.
     */
    onReturnToGame: () -> Unit,
    /**
     * 저장 슬롯(`SavedGameStorePort`는 **한 판만** 담는다)에 진행 중인 **다른** 대국이 있는가.
     * 홈의 「캐릭터 대국」이 쓰는 것과 **같은 신호**다 — 분기 대국도 그 슬롯을 밀어내므로
     * 같은 경고를 같은 문구로 띄운다(백로그 #172, 구 U-38).
     */
    hasResumableSession: Boolean,
    /**
     * 분기 대국을 시작한다(백로그 #172). 셸이 복원 경로에 태우고 목적지를 `InGame`으로 바꾼다.
     *
     * ⚠️ **`GameReplayData`를 셸에 넘기지 않는다** — 셸은 다시보기를 몰라야 하고
     * (`GameReplayContractTest`), 그래서 이 화면이 [SavedGameSnapshot]까지 지어서 올린다.
     */
    onStartBranchedGame: (SavedGameSnapshot) -> Unit,
    /**
     * 다시보기의 「형세 보기」·「추천 수」가 쓰는 엔진의 역할 둘(백로그 #218) — 셸은 같은 엔진 객체를 두 번 넘긴다.
     *
     * ⚠️ 합성 타입(`EngineSessionClient`)이 아니라 **필요한 역할만** 받는다(그 타입의 KDoc: 새 소비자는 역할 타입을 받는다).
     * ⚠️ 셸에는 엔진만 올라가 있고 다시보기는 여전히 모른다 — 창구([ReplayAnalysisEngine])는 이 화면이 짓는다.
     */
    engineScoring: EngineScoringClient,
    engineAnalysis: EngineAnalysisClient,
    modifier: Modifier = Modifier,
) {
    val strings = LocalUiStrings.current
    val platform = LocalAppPlatform.current
    val analysisEngine = remember(engineScoring, engineAnalysis) { ReplayAnalysisEngine(engineScoring, engineAnalysis) }
    // ⚠️ **참고 기보는 항상 맨 앞이다** — 실기 기록 정렬(재생 시각 내림차순)에 끼워 넣는 게
    // 아니라, 그 앞에 붙인다. 그래야 나중에 실제로 둔 판이 쌓여도 순서가 안 밀린다.
    //
    // ⚠️ **`var`다 — 한 줄 평을 저장한 뒤 다시 읽지 않고 그 자리에서 갱신한다**(2026-09-20).
    // 전체를 다시 읽으면 정렬이 다시 계산돼 화면이 깜빡이고, 그사이 다른 기록이 추가됐다면
    // 그 판이 슬쩍 끼어드는 모양이 된다.
    var entries by remember(platform) {
        mutableStateOf(
            listOf(referenceGameHistoryEntry()) +
                platform.stores.gameHistory.loadAll().sortedByDescending { it.playedAtMillis },
        )
    }

    // ⚠️ **다시보기는 이 화면의 하위 상태다 — 셸의 목적지가 아니다**(백로그 #156).
    // `GoCoachApp.kt`의 상태 훅 예산이 42/42로 여유 0이라(함정 3), 목적지를 하나 더 만들면
    // 셸에 상태가 늘어 `LayeringContractTest`가 깨진다. 뒤로가기는 `GameReplayScreen`의
    // 중첩 `BackHandler`가 잡는다.
    //
    // ⚠️ **본문까지 한 상태에 담는다.** 목록은 메타데이터만 읽고 본문은 열릴 때 그 한 판만
    // 읽는데(#151), 그 읽기를 컴포지션 안에 두면 *"파일이 없더라도 일단 열린 상태"* 가 먼저
    // 생겨서 컴포지션 중에 상태를 되돌리게 된다 — 리컴포지션을 스스로 부르는 모양이다.
    // 누르는 순간 둘을 함께 집으면 그 틈이 아예 없다.
    var opened by remember { mutableStateOf<Pair<GameHistoryEntry, GameReplayData>?>(null) }
    // ⚠️ **경고 팝업의 상태도 여기 둔다 — 셸로 올리지 않는다**(백로그 #172). `GoCoachApp.kt`의
    // 상태 훅 예산은 42/42로 **여유가 0**이라(함정 3), 셸에 `var showOverwrite`를 하나 더하는
    // 순간 `LayeringContractTest`가 깨진다. 확인을 받고 나서야 셸을 부르면 셸은 상태가 필요 없다.
    //
    // ⚠️ **국면을 담아 둔다 — 부울이 아니다.** 팝업을 여는 순간과 「확인」을 누르는 순간 사이에
    // 사용자가 다시보기에서 수순을 옮길 수 있으므로, 누를 때 다시 읽으면 **경고와 다른 자리**에서
    // 대국이 시작된다. 물어본 그 국면을 그대로 들고 있다가 그것으로 시작한다.
    var pendingBranch by remember { mutableStateOf<GameState?>(null) }
    // 「10수 이하 기록 제외하기」(백로그 #208) — 기본 체크(사용자). 이 화면 안에서만 들고 있다:
    // 셸 상태 훅 예산이 0이고(함정 3), 설정 스냅샷에 넣으면 자동저장 초기화 함정(함정 2)이 열린다.
    // 그래서 화면을 다시 열면 체크된 상태로 돌아온다. 다시보기를 열었다 닫는 동안은 유지된다.
    var hideShortGames by rememberSaveable { mutableStateOf(true) }
    val visibleEntries = visibleGameHistoryEntries(entries, hideShortGames)
    // 대국 화면에서 왔는가 — 다시보기의 **나가는 문**과 덮어쓰기 경고를 함께 가른다(백로그 #185).
    var cameFromGame by remember { mutableStateOf(false) }
    opened?.let { (entry, replay) ->
        // `hasResumableSession`이면 먼저 묻고, 아니면 곧바로 갈라진다 — 확인 팝업을 두 번
        // 겹치지 않는다(2026-09-20 결정: 버튼 라벨이 이미 "17수부터 새 대국"이라 말한다).
        // ⚠️ **방금 끝난 그 판에서 갈라질 때는 경고하지 않는다**(백로그 #185, 2026-09-22 사용자).
        // 저장 슬롯에 남아 있는 것이 **자기 자신**이라, 「진행 중인 다른 대국을 덮어씁니다」가
        // 사실과 다른 말이 된다(함정 39: 안내 문구가 거짓이면 없느니만 못하다).
        val warnBeforeBranch = hasResumableSession && !cameFromGame
        val branch: (GameState) -> Unit = { state ->
            if (warnBeforeBranch) {
                pendingBranch = state
            } else {
                onStartBranchedGame(branchedSnapshotOf(entry, replay, state))
            }
        }
        // 급수 캐릭터와 둔 판의 형세 기록(사람 모델의 임시 값)을 다시보기를 연 동안 주 모델로 마저 잰다(백로그 #215).
        val isRemeasuringScores = ReplayScoreRemeasureEffect(entry, replay, engineScoring) { remeasuredEntry, remeasured ->
            if (opened?.first?.id == remeasuredEntry.id) opened = remeasuredEntry to remeasured
        }
        GameReplayScreen(
            entry = entry,
            replay = replay,
            isRemeasuringScores = isRemeasuringScores,
            onBackClick = {
                opened = null
                if (cameFromGame) {
                    cameFromGame = false
                    onReturnToGame()
                }
            },
            onBranchFromHere = branch,
            analysisEngine = analysisEngine,
            modifier = modifier,
        )
        // ⚠️ 팝업은 다시보기 화면 **위에** 그려야 한다 — `return` 앞에서 함께 컴포즈한다.
        //   제목은 홈의 것을 **그대로** 쓴다(구 U-38: 같은 일에 같은 머리말). 본문만 다르다 —
        //   홈의 문구는 *"대국 설정으로 이동하시겠습니까?"* 로 끝나는데 분기는 설정 화면을
        //   거치지 않는다(함정 39). 사유는 `gameReplayBranchOverwriteMessageFor`의 KDoc.
        pendingBranch?.let { state ->
            AlertDialog(
                onDismissRequest = { pendingBranch = null },
                title = { Text(strings.overwriteWarningTitle, fontWeight = FontWeight.Bold) },
                text = {
                    Text(gameReplayBranchOverwriteMessageFor(strings.language, state.moves.size))
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pendingBranch = null
                            onStartBranchedGame(branchedSnapshotOf(entry, replay, state))
                        },
                    ) {
                        Text(strings.confirm)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingBranch = null }) {
                        Text(strings.cancel)
                    }
                },
            )
        }
        return
    }

    // `hasReplay`가 이미 걸러 주지만 색인과 파일이 어긋날 수 있어(지우다 만 상태) 여기서도
    // 한 번 더 막는다 — 본문이 없으면 열지 않는다.
    val open: (GameHistoryEntry) -> Unit = { entry ->
        val replay = if (entry.id == ReferenceGameHistoryId) {
            platform.assets.referenceGameReplay()
        } else {
            platform.stores.gameHistory.loadReplay(entry.id)
        }
        replay?.takeIf { !it.isEmpty }?.let { nonEmptyReplay -> opened = entry to nonEmptyReplay }
    }

    /**
     * 「복기하기」로 들어왔으면 **목록을 건너뛰고** 그 판의 다시보기를 곧장 연다(백로그 #185).
     *
     * ⚠️ **요청한 판이 맞는지 수순 개수로 확인한다.** 대국 화면은 자기 기록의 id를 모르므로
     * *"가장 최근 기록"* 으로 찾는데, 기록 붙이기가 아직 안 돌았거나 실패했으면 그것은
     * **직전 대국**이다 — 확인 없이 열면 화면은 아무 말 없이 **남의 판**을 보여 준다.
     * 어긋나면 그냥 목록을 보여 준다(사용자가 자기 판을 목록에서 고를 수 있다).
     *
     * ⚠️ **참고 기보는 후보에서 뺀다** — 항상 맨 앞이라 `first()`로 집으면 그것이 잡힌다.
     */
    LaunchedEffect(entries) {
        val requestedMoveCount = FinishedGameFlow.take() ?: return@LaunchedEffect
        val newest = entries.firstOrNull { it.id != ReferenceGameHistoryId } ?: return@LaunchedEffect
        if (newest.moveCount != requestedMoveCount || !newest.hasReplay) return@LaunchedEffect
        cameFromGame = true
        open(newest)
    }

    // ⚠️ **참고 기보는 이 자리에 못 온다** — 그 행은 `onNoteClick`을 아예 안 받는다(고정값,
    // 수정 불가). 그래서 여기서는 항상 실기록이고, `GameHistoryStore.updateNote`를 믿고 쓴다.
    var editingNoteFor by remember { mutableStateOf<GameHistoryEntry?>(null) }
    editingNoteFor?.let { entry ->
        var noteText by remember(entry.id) { mutableStateOf(entry.note.orEmpty()) }
        val save = {
            val saved = noteText.trim().ifEmpty { null }
            platform.stores.gameHistory.updateNote(entry.id, saved)
            entries = entries.map { if (it.id == entry.id) it.copy(note = saved) else it }
            editingNoteFor = null
        }
        AlertDialog(
            onDismissRequest = { editingNoteFor = null },
            title = { Text(gameHistoryNoteDialogTitleFor(strings.language), fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    singleLine = true,
                    placeholder = { Text(gameHistoryNotePlaceholderFor(strings.language)) },
                )
            },
            confirmButton = { TextButton(onClick = save) { Text(strings.confirm) } },
            dismissButton = { TextButton(onClick = { editingNoteFor = null }) { Text(strings.cancel) } },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // targetSdk 36부터 시스템 바 영역까지 앱이 그린다 — 이 한 줄이 없으면 제목과
                // 뒤로가기가 상태 표시줄(시계·배터리) 아래에 깔린다(#25). 설정·학습 화면이
                // 쓰는 것과 같은 자리·같은 방식이다.
                .statusBarsPadding()
                .padding(horizontal = AppSpacing.Space8, vertical = AppSpacing.Space12),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = backNavigationLabelFor(strings.language),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = strings.gameHistoryTitle,
                fontSize = AppTextSize.Text20,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = AppSpacing.Space8),
            )
            Spacer(modifier = Modifier.weight(1f))
            AppQuickActions()
        }

        // 승률(백로그 #227) — 목록 위에 붙박인다. 「10수 이하 기록 제외하기」의 체크와 무관하게 늘 같은 잣대로 센다
        // (목록에 무엇을 보일지와 승률에 무엇을 셀지는 다른 물음이다).
        GameHistoryWinRatePanel(entries = entries, language = strings.language)

        // 「10수 이하 기록 제외하기」 — **목록 바로 위**, 오른쪽 끝(#275). 예전에는 제목 줄의 남는 폭에 있었는데, 빠른 버튼이 둘이 되자
        // 폭 360dp 폰에서 그 폭이 50dp쯤으로 줄어 제목에 붙고 영어(「Game History」)에서는 문구가 거의 다 잘렸다.
        // 이 체크는 목록에 무엇을 보일지를 정한다 — 그래서 승률 아래 · 목록 위가 제자리다(승률은 체크와 무관하다).
        // ⚠️ 줄 전체가 관문이다 — 체크박스만으로는 손가락에 좁다. `onCheckedChange`는 `null`로
        // 비워 이중 리스너를 막는다(다시보기 「수순 표시」와 같은 방식). `toggleable`이라 스크린 리더가 체크 상태까지 읽는다(QA-10).
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.Space8),
            horizontalArrangement = Arrangement.End,
        ) {
            Row(
                modifier = Modifier
                    .toggleable(value = hideShortGames, role = Role.Checkbox, onValueChange = { hideShortGames = it })
                    // 누르는 자리 48dp(QA-18, 2026-11-23) — 체크박스는 `onCheckedChange = null`이면 M3의 48dp를 잃어 36dp였다.
                    .minimumInteractiveComponentSize()
                    .padding(end = AppSpacing.Space8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = hideShortGames, onCheckedChange = null)
                Text(
                    text = gameHistoryHideShortGamesLabelFor(strings.language, ShortGameMaxMoveCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = AppSpacing.Space4),
                )
            }
        }

        if (visibleEntries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = strings.gameHistoryEmptyMessage,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(visibleEntries) { entry ->
                    GameHistoryRow(
                        entry = entry,
                        strings = strings,
                        onClick = { open(entry) }.takeIf { entry.hasReplay },
                        // ⚠️ 참고 기보(id == ReferenceGameHistoryId)는 한 줄 평이 고정값이라
                        // 수정 UI를 안 준다(2026-09-20 사용자 요청 — "수정 불가 처리 필수").
                        onNoteClick = { editingNoteFor = entry }
                            .takeIf { entry.id != ReferenceGameHistoryId },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

/**
 * **승률 요약**(백로그 #227, 사용자 피드백 2026-10-08) — 기간(최근 10판 · 최근 한 달 · 누적)을 고르면 그 기간의 전적을 보인다.
 * 일반 대국과 승급 대국을 따로 적는다. 무엇을 세는지는 `gameHistoryWinRate`가 정한다(사람 대 AI · 11수 이상 · 결과를 아는 판).
 *
 * ⚠️ 번들 참고 기보는 여기서 뺀다 — 사용자가 둔 판이 아니고, 그 id는 이 층만 안다.
 * 고른 기간은 이 화면 안에서만 든다(#208의 체크박스와 같은 이유 — 셸 상태 훅 예산과 자동저장 함정).
 */
@Composable
private fun GameHistoryWinRatePanel(
    entries: List<GameHistoryEntry>,
    language: UiLanguage,
) {
    var period by rememberSaveable { mutableStateOf(WinRatePeriod.LastTenGames) }
    val rate = remember(entries, period) {
        gameHistoryWinRate(entries.filter { it.id != ReferenceGameHistoryId }, period, currentEpochMillis())
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.Space16)
            .padding(bottom = AppSpacing.Space8)
            .testTag(GameHistoryWinRateTag),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Space4),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space8)) {
            WinRatePeriod.entries.forEach { option ->
                FilterChip(
                    selected = period == option,
                    onClick = { period = option },
                    label = { Text(winRatePeriodLabelFor(language, option), style = MaterialTheme.typography.labelMedium) },
                )
            }
        }
        val regular = winRateSummaryFor(language, rate.regular)
        val rankMeasure = winRateSummaryFor(language, rate.rankMeasure)
        if (regular == null && rankMeasure == null) {
            Text(text = winRateNoGamesFor(language), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
        }
        // 줄의 이름은 홈의 두 메뉴 이름이다 — 마이 페이지의 머리말도 같은 이름을 쓴다(백로그 #240).
        regular?.let { WinRateLine(label = LocalUiStrings.current.startMatch, summary = it) }
        rankMeasure?.let { WinRateLine(label = rankMeasureTitleFor(language), summary = it) }
        Text(
            text = winRateWhatCountsFor(language, WinRateShortGameMaxMoveCount),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
        )
    }
    HorizontalDivider()
}

@Composable
private fun WinRateLine(label: String, summary: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space8), verticalAlignment = Alignment.CenterVertically) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
        Text(text = summary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

internal const val GameHistoryWinRateTag = "game-history-win-rate"

/** 「N수 이하 기록 제외하기」의 N(백로그 #208, 사용자 2026-10-01). 이 수 **이하**인 판을 숨긴다. */
internal const val ShortGameMaxMoveCount: Int = 10

/**
 * 대국 기록 목록에 실제로 보일 판(백로그 #208).
 *
 * ⚠️ **거름은 목록 표시에만 건다** — `entries` 자체는 그대로다. 대국 화면 「복기하기」(#185)가 찾는
 * *"가장 최근 기록"* 은 짧은 판일 수 있고, 그걸 걸러 버리면 직전 대국을 열거나 아무것도 안 연다.
 * ⚠️ 참고 기보는 수와 무관하게 늘 남긴다 — 고정 맨 앞 행이다.
 */
internal fun visibleGameHistoryEntries(
    entries: List<GameHistoryEntry>,
    hideShortGames: Boolean,
): List<GameHistoryEntry> =
    if (!hideShortGames) {
        entries
    } else {
        entries.filter { it.id == ReferenceGameHistoryId || it.moveCount > ShortGameMaxMoveCount }
    }

/**
 * 분기 대국의 시작점(백로그 #172) — 계산은 전부 shared의 [buildBranchedGameSnapshot]이 한다.
 *
 * ⚠️ **`topMovesEnabled`는 여기서 정하지 않는다.** 복원 경로가 스냅샷의 값을 설정에 되쓰므로
 * (`applySavedGameRestore`), 지금 값을 모르는 이 화면이 골라 넣으면 사용자의 설정이 조용히
 * 꺼진다 — 셸이 넘겨받아 자기 값으로 덮는다(`GoCoachApp.kt`의 `copy(topMovesEnabled = ...)`).
 */
private fun branchedSnapshotOf(
    entry: GameHistoryEntry,
    replay: GameReplayData,
    state: GameState,
): SavedGameSnapshot =
    buildBranchedGameSnapshot(
        branchState = state,
        playerSetup = entry.playerSetup,
        scoreSnapshots = replay.scoreSnapshots,
        topMovesEnabled = false,
        nowMillis = currentEpochMillis(),
    )

/**
 * 목록의 짧은 날짜(연도 없이) — 언어마다 어순이 달라 패턴과 로케일이 다르다(백로그 #294 — S6: 안드로이드 `SimpleDateFormat`, iOS `NSDateFormatter`,
 * 같은 패턴). 시각(HH:mm)은 뺐다(#151).
 */
internal expect fun formatHistoryMonthDay(epochMillis: Long, language: UiLanguage): String

/** "접바둑(5)"/"호선"처럼 대국 설정 요약에 쓰는 접바둑 값 — [UiStrings.gameModeLabel]과 달리 "대국 방식:" 접두어 없이 목록 행에 바로 쓸 짧은 조각. */
private fun handicapPhrase(strings: UiStrings, handicapCount: Int): String =
    if (handicapCount == 0) {
        strings.handicapEvenGameLabel
    } else {
        "${strings.handicap}($handicapCount)"
    }

/**
 * 한 줄 요약 — **목록 행과 다시보기 헤더가 같은 문구를 쓴다**(백로그 #156).
 *
 * ⚠️ 두 벌로 적으면 한쪽만 고쳐지는 사고가 난다 — 이 저장소가 판 렌더에서 같은 이유로 호출을
 * 하나로 묶어 둔 것과 같은 판단이다(`GamePlaySection.kt`의 `board` 람다).
 */
@Composable
internal fun gameHistorySummaryLine(entry: GameHistoryEntry, strings: UiStrings): String {
    // [날짜] [보드판 크기] [흑백 세팅] [호선/접바둑] [승리한 진영]
    // 예: "9.18 · 13×13 · 사람:AI · 접바둑(3) · 백 불계승"
    //
    // ⚠️ **2026-09-18에 사용자가 다시 정한 배열이다**(백로그 #151). 바뀐 것은 셋이다 —
    // 시각을 뺐고, "플레이한 진영(흑)"을 **실제 대국 세팅(사람:AI)** 으로 바꿨고, 결과를
    // **사람 기준(승/패/기권)에서 진영 기준(백 불계승)** 으로 옮겼다.
    // ⚠️ 사람 기준을 되살리지 말 것 — 이제 **사람:사람·AI:AI 대국도 기록되므로** "승/패"가
    // 누구의 승패인지 말할 수 없는 줄이 생긴다.
    //
    // ⚠️ **구분자는 공백이 아니라 ` · `다**(백로그 #108, 사용자 결정 2026-09-06 — "명확하게").
    // 공백으로만 이으면 영어가 한 문장처럼 읽힌다. 다섯 항목이 서로 다른 축이라는 것이
    // 눈에 보여야 한다. 폭이 문제가 되면 구분자가 아니라 **문구를 줄일 것.**
    // ⚠️ **참고 기보는 날짜 자리에 날짜를 안 적는다**(2026-09-20 사용자 요청) — 그 판이 언제
    // 두어졌는지는 의미가 없고, "이건 실기록이 아니라 예시"라는 게 한눈에 보여야 한다.
    val dateOrReferenceLabel = if (entry.id == ReferenceGameHistoryId) {
        gameHistoryReferenceLabelFor(strings.language)
    } else {
        formatHistoryMonthDay(entry.playedAtMillis, strings.language)
    }
    val summary = listOf(
        dateOrReferenceLabel,
        boardSizeNotation(entry.boardSize),
        // 급수를 직접 정한 상대와 둔 판(승급 대국, 백로그 #219)은 그 급수를 남긴다 — `사람:AI 5급`.
        seatMatchupLabelWithRanksFor(strings, entry.playerSetup),
        handicapPhrase(strings, entry.handicapCount),
        strings.gameHistoryOutcomeLabel(entry.winner, entry.isResign, entry.margin),
    ).joinToString(" \u00B7 ")
    return summary
}

/**
 * 2줄 행(2026-09-20 사용자 요청) — 첫 줄은 기존 요약(날짜·판 크기·세팅·접바둑·결과), 둘째
 * 줄은 한 줄 평이다. 둘은 **서로 다른 것을 누른다** — 첫 줄은 다시보기, 둘째 줄은 한 줄 평
 * 입력이라 한 행 안에 클릭 영역을 둘로 가른다.
 *
 * ⚠️ **[onClick]이 `null`이면 첫 줄은 안 눌린다** — 2026-09-18 이전 기록에는 수순이 저장된
 * 적이 없어(#151) 다시보기가 영영 열리지 않는다. 눌러도 아무 일이 없는 행보다, 아예 눌리지
 * 않고 꼬리표도 없는 편이 *"이 줄은 다르다"* 를 말한다.
 *
 * ⚠️ **[onNoteClick]이 `null`이면 둘째 줄도 안 눌린다** — 번들 참고 기보의 한 줄 평은 고정값이라
 * 수정할 수 없다(사용자 지시 — "수정 불가 처리 필수").
 */
@Composable
private fun GameHistoryRow(
    entry: GameHistoryEntry,
    strings: UiStrings,
    onClick: (() -> Unit)?,
    onNoteClick: (() -> Unit)?,
) {
    val summary = gameHistorySummaryLine(entry, strings)
    // ⚠️ **"참고 기보" 부분만 진하게+강조색**(2026-09-20 사용자 요청) — 나머지 조각(판 크기·
    // 세팅·접바둑·결과)은 실기록 행과 같은 평범한 글자여야 한다. 그 라벨은 항상 요약 줄의
    // **맨 앞 접두어**이므로(`gameHistorySummaryLine`), 통째로 지어 넣지 않고 그 자리만 잘라
    // AnnotatedString으로 다시 잇는다 — 라벨 문구가 언어별로 달라도 그대로 맞는다.
    val summaryText = if (entry.id == ReferenceGameHistoryId) {
        val label = gameHistoryReferenceLabelFor(strings.language)
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)) {
                append(label)
            }
            append(summary.removePrefix(label))
        }
    } else {
        AnnotatedString(summary)
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = AppSpacing.Space16, vertical = AppSpacing.Space12)
                .padding(bottom = AppSpacing.Space4),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space8),
        ) {
            Text(
                text = summaryText,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (onClick != null) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = gameReplayRowBadgeFor(strings.language),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        val hasNote = !entry.note.isNullOrBlank()
        val noteText = entry.note.takeIf { hasNote } ?: gameHistoryNotePlaceholderFor(strings.language)
        Text(
            text = if (hasNote && entry.id == ReferenceGameHistoryId) {
                referenceGameNoteAnnotated(noteText)
            } else {
                AnnotatedString(noteText)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onNoteClick != null) Modifier.clickable(onClick = onNoteClick) else Modifier)
                .padding(horizontal = AppSpacing.Space16)
                .padding(bottom = AppSpacing.Space12),
        )
    }
}

/**
 * 참고 기보 한 줄 평에서 강조할 부분 문자열들(2026-09-20 사용자 요청) — AI 캐릭터 이름 둘("사범 꼬북",
 * "관장")과 "2점 접바둑", "0.5집 석패". **진하게는 쓰지 않는다** — 위 요약 줄의 "참고 기보" 라벨이
 * 이미 진하게+강조색이라, 여기까지 진하게 쓰면 위계가 뭉개진다. 굵기만 빼고 **색은 그 라벨과
 * 같은 강조색을 그대로 쓴다**(2026-09-20 사용자 재요청 — "같은 디자인 아이덴티티로") — 이 조각들이
 * "무엇을 참고해야 하는지"를 가리키는 같은 성격의 강조이기 때문이다.
 *
 * ⚠️ 하드코딩된 한국어 부분 문자열이다. [referenceGameHistoryEntry]의 `note`가 언어 설정과 무관하게
 * 항상 고정된 한 문장(다국어 버전 없음)이기 때문에 그대로 맞는다 — 그 문장이 바뀌면 이 목록도
 * 같이 손봐야 한다.
 */
private val ReferenceGameNoteHighlights = listOf("사범 꼬북", "관장", "2점 접바둑", "0.5집 석패")

@Composable
private fun referenceGameNoteAnnotated(note: String): AnnotatedString {
    // ⚠️ **"참고 기보" 라벨과 같은 색**이어야 한다(`GameHistoryRow`의 `SpanStyle(color = primary)`) —
    // 색이 다르면 라벨과 이 강조가 서로 다른 두 개념처럼 읽힌다.
    val highlightColor = MaterialTheme.colorScheme.primary
    return buildAnnotatedString {
        var cursor = 0
        while (cursor < note.length) {
            val next = ReferenceGameNoteHighlights
                .mapNotNull { phrase ->
                    val index = note.indexOf(phrase, cursor)
                    if (index >= 0) index to phrase else null
                }
                .minByOrNull { (index, _) -> index }
            if (next == null) {
                append(note.substring(cursor))
                break
            }
            val (index, phrase) = next
            append(note.substring(cursor, index))
            withStyle(SpanStyle(color = highlightColor)) {
                append(phrase)
            }
            cursor = index + phrase.length
        }
    }
}
