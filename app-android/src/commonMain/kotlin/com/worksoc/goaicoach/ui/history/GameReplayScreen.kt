package com.worksoc.goaicoach.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.worksoc.goaicoach.application.gamehistory.BranchedGameBlock
import com.worksoc.goaicoach.application.gamehistory.GameHistoryEntry
import com.worksoc.goaicoach.application.gamehistory.GameReplayData
import com.worksoc.goaicoach.application.gamehistory.ScoreSwingHighlight
import com.worksoc.goaicoach.application.gamehistory.branchedGameBlockAt
import com.worksoc.goaicoach.application.gamehistory.buildGameReplayTimeline
import com.worksoc.goaicoach.application.gamehistory.canMeasureScoreSwings
import com.worksoc.goaicoach.application.gamehistory.deriveReplayMoveEvaluations
import com.worksoc.goaicoach.application.gamehistory.deriveScoreSwingHighlights
import com.worksoc.goaicoach.presentation.KaTrainUxOptions
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.ui.board.GoBoard
import com.worksoc.goaicoach.ui.designsystem.ActionButton
import com.worksoc.goaicoach.ui.designsystem.ActionButtonContentPadding
import com.worksoc.goaicoach.ui.designsystem.ActionButtonMinHeight
import com.worksoc.goaicoach.ui.designsystem.ActionButtonShape
import com.worksoc.goaicoach.ui.designsystem.AppSpacing
import com.worksoc.goaicoach.ui.designsystem.AppTextSize
import com.worksoc.goaicoach.ui.designsystem.ReplaySkipToFirstIcon
import com.worksoc.goaicoach.ui.designsystem.ReplaySkipToLastIcon
import com.worksoc.goaicoach.ui.foundation.PlatformBackHandler
import com.worksoc.goaicoach.ui.l10n.LocalUiStrings
import com.worksoc.goaicoach.ui.l10n.ReplayTransportStep
import com.worksoc.goaicoach.ui.l10n.UiLanguage
import com.worksoc.goaicoach.ui.l10n.UiStrings
import com.worksoc.goaicoach.ui.l10n.backNavigationLabelFor
import com.worksoc.goaicoach.ui.l10n.gameReplayBranchBlockedFor
import com.worksoc.goaicoach.ui.l10n.gameReplayBranchLabelFor
import com.worksoc.goaicoach.ui.l10n.gameReplayNoScoreDataFor
import com.worksoc.goaicoach.ui.l10n.gameReplayNoScoreDataForSwingsFor
import com.worksoc.goaicoach.ui.l10n.gameReplayNoScoreSwingsFor
import com.worksoc.goaicoach.ui.l10n.gameReplayRemeasuringScoresFor
import com.worksoc.goaicoach.ui.l10n.gameReplayScoreSwingChipLabelFor
import com.worksoc.goaicoach.ui.l10n.gameReplayScoreSwingCriterionFor
import com.worksoc.goaicoach.ui.l10n.gameReplayScoreSwingSectionFor
import com.worksoc.goaicoach.ui.l10n.gameReplayShareActionLabelFor
import com.worksoc.goaicoach.ui.l10n.gameReplayShowMoveNumbersLabelFor
import com.worksoc.goaicoach.ui.l10n.gameReplayStartPositionFor
import com.worksoc.goaicoach.ui.l10n.gameReplayTitleFor
import com.worksoc.goaicoach.ui.l10n.gameReplayTruncatedFor
import com.worksoc.goaicoach.ui.l10n.replayTransportLabelFor
import com.worksoc.goaicoach.ui.monetization.SubscriptionAwareBannerAd
import com.worksoc.goaicoach.ui.play.ScoreTimelineGraph
import com.worksoc.goaicoach.ui.quickactions.AppQuickActions

/**
 * 4 Depth: 한 판을 수순대로 되짚는 화면(백로그 #156).
 *
 * ## 상태를 셸로 올리지 않는다
 * 재생 위치·토글 셋은 전부 **이 화면이 소유**한다. `GoCoachApp.kt`의 상태 훅 예산은 42/42로
 * 여유가 0이라(함정 3), 한 줄만 올려도 `LayeringContractTest`가 깨진다.
 *
 * ## ⚠️ 표시 옵션도 셸의 것을 쓰지 않는다
 * [KaTrainUxOptions]를 **지역 인스턴스로** 만든다. 셸의 `uxOptions`를 고치면 자동저장이 그대로
 * 받아 적어 **대국 중 설정이 영구히 바뀐다**(함정 2) — 다시보기에서 수순 번호를 켰다는 이유로
 * 다음 대국의 판에 번호가 남으면 안 된다.
 *
 * ## ⚠️ 판 위 착수 평가 색은 여기서 열지 않는다
 * `GoBoard`가 `uxOptions.showMoveReview && premium.isActive`로 **스스로** 가른다. 이 화면은
 * `showMoveReview`만 켜 두고 프리미엄 판정은 건드리지 않는다 — 여는 순간 대국 화면에서 파는
 * 기능을 뒷문으로 내주는 것이 된다(함정 14). 무료로 주는 것은 아래 **변곡점 목록**이고,
 * 그건 `#156`의 목적이 명시한 지표다(2026-09-20 리메이크 — "실착"에서 "변곡점"으로).
 *
 * ## 「형세 보기」·「추천 수」는 `ReplayAnalysis.kt`가 맡는다 (백로그 #218)
 * 지금 보고 있는 수순의 국면을 엔진에 물어 영역과 추천 수를 판 위에 올린다. 누가 무엇으로 여는지(구독·광고 1시간·1회권)와
 * 엔진에 묻는 일은 전부 그 파일에 있고, 이 화면은 결과([ReplayAnalysisUi])를 판과 버튼 줄에 건넬 뿐이다.
 */
@Composable
internal fun GameReplayScreen(
    entry: GameHistoryEntry,
    replay: GameReplayData,
    onBackClick: () -> Unit,
    /**
     * 「현 지점부터 커스텀 새 대국하기」(백로그 #172) — 지금 보고 있는 [GameState]를 그대로 준다.
     *
     * ⚠️ **스냅샷을 여기서 짓지 않는다.** 분기 대국은 결국 셸이 목적지를 `InGame`으로 바꿔야
     * 시작되는데, 이 화면은 셸을 모르고(#156이 지킨 경계) 셸도 다시보기를 모른다
     * (`GameReplayContractTest`). 그래서 **국면 하나만** 위로 올려 보내고, 대국 기록 화면이
     * 그것을 `buildBranchedGameSnapshot(...)`으로 옮겨 담아 셸에 넘긴다.
     *
     * `null`이면 버튼 자체를 그리지 않는다 — 배선되지 않은 자리에 죽은 버튼을 두지 않는다.
     */
    onBranchFromHere: ((GameState) -> Unit)?,
    /**
     * 「형세 보기」·「추천 수」가 지나간 국면을 묻는 엔진 창구(백로그 #218).
     *
     * ⚠️ **게이트(1회권·광고·구독)와 분석 상태는 이 파일에 두지 않는다** — `ReplayAnalysis.kt`가 갖는다. 이 화면은
     * 그 결과를 판과 버튼 줄에 건네기만 한다(프리미엄 판정을 직접 보지 않는다는 `GameReplayContractTest`의 그물은 그대로다).
     */
    analysisEngine: ReplayAnalysisEngine,
    modifier: Modifier = Modifier,
    /** 이 판의 형세 기록을 주 모델로 다시 재는 중인가(백로그 #215) — 변곡점 제목 옆에 한 마디를 붙인다. 재는 일은 이 화면 밖에서 한다. */
    isRemeasuringScores: Boolean = false,
) {
    val strings = LocalUiStrings.current

    // ⚠️ **중첩 `BackHandler`다.** 셸(`GoCoachApp.kt:714`)의 핸들러는 목적지가 Home이 아니면
    // 무조건 `exitToHome()`을 불러 **복기를 건너뛰고 홈으로 튄다.** 디스패처는 나중에 등록된
    // 콜백부터 부르고, 이 화면은 셸의 `when(currentDestination)` 안에서 **뒤에** 컴포즈되므로
    // 여기가 먼저 잡는다. 이 저장소의 중첩 `BackHandler` **첫 사례**라 실기로 확인할 것.
    PlatformBackHandler { onBackClick() }

    val timeline = remember(entry.id, replay) {
        buildGameReplayTimeline(setup = entry.setup, moves = replay.moves)
    }
    // ⚠️ **저장된 `replay.moveEvaluations`를 읽지 않는다**(2026-09-20 개정) — 그건 대국이
    // 끝나던 순간의 코드로 캐시해 둔 값이라, 임계값·집계 방식을 바꿔도 이미 기록된 대국에는
    // 반영되지 않는다. `moves`·`scoreSnapshots`(원 데이터)만 믿고 지금 로직으로 매번 다시
    // 계산한다 — `deriveReplayMoveEvaluations` 참고. 이건 판 위 착수 평가 색(구독자 전용,
    // 사람이 둔 수만) 전용이다 — 아래 「변곡점」 목록과는 다른 개념·다른 데이터다.
    val moveEvaluations = remember(entry, replay) { deriveReplayMoveEvaluations(entry, replay) }
    // ⚠️ **「변곡점」은 [moves]도 사람 진영도 보지 않는다**(2026-09-20 사용자 리메이크) —
    // `scoreSnapshots` 하나만으로 사람:사람·사람:AI·AI:AI 모든 대국에 똑같이 뜬다.
    val scoreSwings = remember(replay) { deriveScoreSwingHighlights(replay.scoreSnapshots) }
    // ⚠️ **스냅샷이 있다고 잴 수 있는 것이 아니다**(백로그 #207) — 로컬 영역 계산만 쌓인 판은 그래프는
    // 그려져도 변곡점 후보가 0개다. 그 판을 「안정적으로 진행」이라 말하지 않으려고 따로 본다.
    val canMeasureSwings = remember(replay) { canMeasureScoreSwings(replay.scoreSnapshots) }

    // ⚠️ **마지막 수에서 연다.** 목록 행이 방금 말한 것이 결과이고, 그 국면에서 시작해야 화면이
    // 이어진다. 처음부터 보려면 `⏮`가 한 번이다.
    var moveNumber by remember(entry.id) { mutableIntStateOf(timeline.lastMoveNumber) }
    var showMoveNumbers by remember { mutableStateOf(false) }
    // ⚠️ **요약 + 판 전체의 그래프로 연다**(백로그 #226, 사용자 2026-10-08) — 기본은 요약 정보(흑 사석 · 형세·승률 · 백 사석)와
    // 시작부터 종국까지의 작은 그래프이고, 누르면 화면의 1/3쯤 되는 큰 그래프가 세부 정보와 함께 열린다(가로로 넘기면 수순이 따라간다 —
    // `ReplayScoreGraph.kt`). 「펼친 채로 먼저」(2026-09-19 — 위치를 한눈에 훑는 것은 이 그래프의 몫이다)는 그대로다.
    // ⚠️ 이 값은 **큰 그래프가 열려 있는가**다. 처음에는 기본을 요약 바만으로 뒀다가(스레드가 사용자의 말을 잘못 읽었다) 같은 날 바로잡았다.
    var isScoreExpanded by remember { mutableStateOf(false) }
    var isShareDialogOpen by remember(entry.id) { mutableStateOf(false) }

    val state = timeline.stateAt(moveNumber)
    val analysis = rememberReplayAnalysis(
        engine = analysisEngine,
        replayKey = entry.id,
        moveNumber = moveNumber,
        positionAt = timeline::stateAt,
    )
    val uxOptions = remember(showMoveNumbers) {
        KaTrainUxOptions(
            showMoveNumbers = showMoveNumbers,
            showMoveReview = true,
            showOwnershipOverlay = false,
            isDirectPlayEnabled = false,
            isPlayHapticEnabled = false,
            isPlayEffectEnabled = false,
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // ⚠️ **맨 아래 칸이 제스처 바에 깔린다**(targetSdk 36부터 앱이 시스템 바 영역까지
            // 그린다, #25). 실착 칩이 바로 그 자리라 실기에서 반쯤 가려졌다 — 위쪽은 헤더의
            // `statusBarsPadding()`이 맡고 아래는 이 한 줄이 맡는다(설정·학습 화면과 같은 방식).
            .navigationBarsPadding(),
        // ⚠️ **섹션 사이 간격을 한 상수로 통일한다**(2026-09-19 사용자: "공백이 많지 않게
        // 일관성 있게"). 예전에는 섹션마다 제각각 top/bottom 패딩을 들고 있어 간격이
        // 8·12·16dp로 흩어져 있었다 — 여기 한 곳만 고치면 전부 같이 움직인다.
        verticalArrangement = Arrangement.spacedBy(ReplaySectionGap),
    ) {
        ReplayHeader(
            title = gameReplayTitleFor(strings.language),
            subtitle = { GameHistorySummary(entry = entry, strings = strings, compact = true) },
            onBackClick = onBackClick,
            extraActions = {
                IconButton(onClick = { isShareDialogOpen = true }) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = gameReplayShareActionLabelFor(strings.language),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            },
        )

        if (timeline.isTruncated) {
            Text(
                text = gameReplayTruncatedFor(strings.language, timeline.truncatedAtMoveNumber!!),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = AppSpacing.Space16),
            )
        }

        // ⚠️ **이 앱에서 배너가 처음 화면에 붙는 자리다**(2026-09-19 사용자). 2026-08-08에 홈에서
        // 떼면서(`59d880c`) *"다음에 붙일 곳은 복기 화면"* 이라고 적어 둔 그 자리다
        // (`PREMIUM_MODE.md` 「배너 광고 재노출 위치」 — 그때는 보류 결정, 2026-09-19 #156으로 집행).
        // ⚠️ **헤더 아래다** — 위로 올리면 나가는 길(뒤로가기)이 광고 밑에 깔린다.
        // ⚠️ **구독자에게는 뜨지 않는다** — 판정은 `SubscriptionAwareBannerAd`가 갖는다.
        //
        // ⚠️ **차례가 2026-09-19에 「큰 실수」(2026-09-20 「변곡점」으로 리메이크) 앞으로 다시
        // 바뀌었다** — 광고 → 변곡점 → 사석·승률 → 판 → 조작부. `GameReplayContractTest`가 이
        // 순서를 못박는다.
        SubscriptionAwareBannerAd()

        // ⚠️ **광고와 칩 사이의 완충은 이제 이 섹션 간격(`ReplaySectionGap`) 하나가 맡는다** —
        // 예전에 블런더 섹션 자신이 `top = 12.dp`로 더 얹어 두던 것을 걷어냈다. AdMob의
        // 「실수 클릭 유도 배치 금지」는 여전히 지킨다 — 간격이 0이 아니면 충분하다.
        // ⚠️ **큰 그래프가 열려 있는 동안은 변곡점 줄과 맨 아래 「새 대국」 버튼을 접는다**(백로그 #226) — 그래프가 화면의 1/3을 쓰는데
        // 이 화면에는 스크롤 부모가 없어, 그대로 두면 판에 남는 높이가 없다(S23에서 판이 거의 사라졌다). 넘겨 보는 동안 필요한 것은
        // 그래프·판·이동 버튼이다. 그래프를 닫으면 둘 다 돌아온다.
        if (!isScoreExpanded) {
            ReplayScoreSwingSection(
                canMeasureSwings = canMeasureSwings,
                swings = scoreSwings,
                isRemeasuringScores = isRemeasuringScores,
                currentMoveNumber = moveNumber,
                strings = strings,
                onJumpTo = { target -> moveNumber = target.coerceIn(0, timeline.lastMoveNumber) },
            )
        }

        // ⚠️ **판보다 위다**(2026-09-19) — "흑 사석 · 승률 · 백 사석"을 변곡점 바로 아래,
        // 판 바로 위에 둔다. 형세 그래프(펼치면 나오는 것)도 같은 컴포넌트라 여기 함께 온다.
        ReplayScoreSection(
            replay = replay,
            moveNumber = moveNumber,
            lastMoveNumber = timeline.lastMoveNumber,
            capturedByBlack = state.capturedBy(StoneColor.Black),
            capturedByWhite = state.capturedBy(StoneColor.White),
            isExpanded = isScoreExpanded,
            onExpandedChange = { isScoreExpanded = it },
            onSeek = { target -> moveNumber = target.coerceIn(0, timeline.lastMoveNumber) },
            strings = strings,
        )

        // ⚠️ **스크롤 부모를 두지 않는다.** 판은 `pointerInput`이 `awaitFirstDown().consume()`을
        // `inputEnabled` 판정보다 **먼저** 하므로(`GoBoard.kt:238`), 읽기 전용이어도 판 위에서
        // 시작한 끌기를 삼킨다 — 스크롤 안에 넣으면 판 위에서 화면이 안 굴러간다(함정 44).
        // 대신 판이 남는 높이를 받고, 조작부는 자기 높이만 쓴다.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = AppSpacing.Space12),
            contentAlignment = Alignment.Center,
        ) {
            GoBoard(
                gameState = state,
                // 추천 수·영역은 `ReplayAnalysis.kt`가 **볼 자격이 있을 때만** 건넨다 — 판은 받은 것을 그대로 그린다(#218).
                candidateMoves = analysis.candidateMoves,
                moveReviews = moveEvaluations,
                ownershipEstimate = analysis.ownership,
                uxOptions = uxOptions,
                inputEnabled = false,
                engineActivityIndicator = analysis.activity,
                modifier = Modifier.fillMaxSize(),
                onCoordinateTap = {},
                isGameEnded = moveNumber == timeline.lastMoveNumber,
            )
        }

        ReplayControls(
            moveNumber = moveNumber,
            lastMoveNumber = timeline.lastMoveNumber,
            strings = strings,
            showMoveNumbers = showMoveNumbers,
            analysis = analysis,
            onMoveNumberChange = { next -> moveNumber = next.coerceIn(0, timeline.lastMoveNumber) },
            onToggleMoveNumbers = { showMoveNumbers = !showMoveNumbers },
        )

        // ⚠️ **맨 아래다 — 이동 도구와 섞지 않는다.** 위의 이동 버튼은 이 화면 안에서 위치를
        // 옮기는 것이고, 이것은 **화면을 떠나 새 대국을 시작하는** 버튼이다. 같은 줄에 두면
        // 「다음 수」 옆에서 잘못 눌린다.
        onBranchFromHere?.takeIf { !isScoreExpanded }?.let { startBranch ->
            ReplayBranchSection(
                block = branchedGameBlockAt(state, entry.playerSetup),
                moveNumber = moveNumber,
                language = strings.language,
                onStartBranch = { startBranch(state) },
            )
        }
    }

    if (isShareDialogOpen) {
        GameShareCardDialog(
            entry = entry,
            replay = replay,
            currentState = state,
            moveNumber = moveNumber,
            lastMoveNumber = timeline.lastMoveNumber,
            scoreSwings = scoreSwings,
            strings = strings,
            onDismiss = { isShareDialogOpen = false },
        )
    }
}

/**
 * 「현 지점부터 커스텀 새 대국하기」(백로그 #172).
 *
 * ⚠️ **끝난 국면과 승급 대국의 기록(#312)에서는 비활성이고, 그 사유를 글로 적는다**(함정 42) — 다시보기는 마지막 수에서
 * 열리므로(#156) 기권·종국으로 끝난 판에서는 **들어오자마자** 눌리지 않는 버튼을 만난다.
 * 판정은 `branchedGameBlockAt`(shared) 하나가 갖는다 — 화면이 자기 조건을 따로 쓰면
 * 스냅샷을 짓는 쪽과 어긋난다.
 */
@Composable
private fun ReplayBranchSection(
    block: BranchedGameBlock?,
    moveNumber: Int,
    language: UiLanguage,
    onStartBranch: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.Space16),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Space4),
    ) {
        Button(
            onClick = onStartBranch,
            enabled = block == null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = gameReplayBranchLabelFor(language, moveNumber),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (block != null) {
            Text(
                text = gameReplayBranchBlockedFor(language, block),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

/**
 * 섹션 사이 세로 간격의 유일한 정본(2026-09-19 사용자: "일관성 있게 줄여주기").
 * 바꾸려면 여기 한 줄만 고치면 화면 전체가 같이 움직인다.
 */
internal val ReplaySectionGap = 8.dp

@Composable
internal fun ReplayHeader(
    title: String,
    subtitle: @Composable () -> Unit,
    onBackClick: () -> Unit,
    extraActions: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 대국 기록 목록과 같은 자리·같은 방식(#25).
            .statusBarsPadding()
            .padding(horizontal = AppSpacing.Space8, vertical = AppSpacing.Space8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBackClick) {
            Icon(
                imageVector = Icons.Default.ArrowBack,
                // 「닫기」가 아니라 「뒤로」(QA-22, 2026-11-23) — 다시보기와 기보 보기가 이 머리말을 함께 쓴다.
                contentDescription = backNavigationLabelFor(LocalUiStrings.current.language),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = AppSpacing.Space8),
        ) {
            // 제목은 **한 줄** — 넘치면 글자를 줄인다(20 → 14sp, #275). 이 화면의 판은 높이에 맞춰 그려지므로 머리말이 한 줄 늘면
            // 판이 그만큼 작아진다. 빠른 버튼이 둘이 되자 폭 360dp 폰에서 「도사쿠, 천원 첫 수 (1670)」 같은 기보 제목이 두 줄로 접혔다.
            BasicText(
                text = title,
                style = TextStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = AppTextSize.Text14,
                    maxFontSize = AppTextSize.Text20,
                ),
            )
            // 다시보기는 기록 요약 두 줄(`GameHistorySummary`), 기보 보기는 글 한 줄([ReplayHeaderSubtitle]).
            subtitle()
        }
        extraActions?.invoke()
        // 빠른 버튼 묶음(#270) — 다시보기와 기보 보기의 판이 이 머리말을 함께 쓴다.
        AppQuickActions()
    }
}

/**
 * 빨리 감기(◀◀ ▶▶) 한 번에 옮기는 수 — 이동 버튼은 여섯이다(⏮ ◀◀ ◀ ▶ ▶▶ ⏭). 기보 보기(#269)에 먼저 넣고, 같은 날 다시보기에도 같게 했다
 * (사용자 2026-10-19). 두 화면이 이 부품 하나를 쓰므로 수도 여기 한 곳에 둔다.
 */
internal const val ReplayFastStep = 10

@Composable
internal fun ReplayControls(
    moveNumber: Int,
    lastMoveNumber: Int,
    strings: UiStrings,
    showMoveNumbers: Boolean,
    analysis: ReplayAnalysisUi,
    onMoveNumberChange: (Int) -> Unit,
    onToggleMoveNumbers: () -> Unit,
    /** 이동 버튼과 분석 버튼 사이에 끼우는 줄 — 기보 보기의 「자동 진행」(#269). */
    extraRow: (@Composable () -> Unit)? = null,
) {
    val language = strings.language
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.Space16),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Space4),
    ) {
        // ⚠️ **타이틀은 "17수"가 아니라 "17"이다**(2026-09-19 사용자) — 접미사(한국어 "수",
        // 일본어·중국어 "手")를 뗐다. 언어마다 다르게 골라 떼면 넷 중 셋만 짧아지므로 넷 다
        // 같은 규칙(접미사 없음)으로 맞췄다 — 이 화면 전용 표기이고, `strings.moveCountSuffix`는
        // 다른 화면(`GameMenuSection.kt`·`GamePlaySection.kt`)에서 그대로 쓴다.
        //
        // ⚠️ **체크박스가 이전의 "수순 번호" 버튼을 대신한다.** 버튼 하나를 없애는 대신 타이틀
        // 줄 오른쪽 끝에 얹어 **간결하게** 만들었다(2026-09-19 사용자) — 아래 버튼 줄은 이동
        // 전용으로 남고, 화면 옵션(수순 번호)은 타이틀 옆으로 옮겨 성격이 갈린다.
        Box(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = if (moveNumber == 0) {
                    gameReplayStartPositionFor(language)
                } else {
                    "${strings.moveCountPrefix} $moveNumber / $lastMoveNumber"
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    // ⚠️ 체크박스 자체(20dp 안팎)는 손가락으로 누르기엔 좁다 — 라벨까지 묶어
                    // **줄 전체를 관문으로** 둔다. `Checkbox`의 `onCheckedChange`는 `null`로
                    // 비워 이중 리스너(체크박스 + 바깥 Row)가 서로 다른 값을 부르는 사고를 막는다.
                    // `toggleable`이라 스크린 리더가 체크 상태까지 읽는다(QA-10). 48dp로 키우지 않는다 — 제목 줄이 커지면 판이 작아진다(#275).
                    .toggleable(value = showMoveNumbers, role = Role.Checkbox, onValueChange = { onToggleMoveNumbers() }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = showMoveNumbers, onCheckedChange = null)
                Text(
                    text = gameReplayShowMoveNumbersLabelFor(language),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // ⚠️ **슬라이더는 2026-09-19에 걷어냈다**(사용자: "'수순' 아래의 그래프바를 전격
        // 제거한다"). 자리를 옮긴 것도 아니고 되살릴 계획도 없다 — 위치를 훑는 역할은
        // **위에서 항상 펼쳐져 있는 형세 그래프**가 대신한다(같은 요청의 둘째 문장: 그
        // 그래프를 처음부터 확장 상태로 보여 슬라이더가 빠진 자리를 커버한다). 이동은
        // 아래 이동 버튼과 실착 칩(그 수로 점프)만 남는다.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space6),
        ) {
            ActionButton(
                label = "⏮",
                spokenLabel = replayTransportLabelFor(language, ReplayTransportStep.First),
                enabled = moveNumber > 0,
                onClick = { onMoveNumberChange(0) },
                modifier = Modifier.weight(1f),
                icon = ReplaySkipToFirstIcon,
            )
            // ⚠️ 빨리 감기는 ⏪⏩가 아니라 ◀◀ ▶▶다 — ⏪⏩는 안드로이드에서 컬러 이모지로 그려져 옆의 ◀ ▶와 생김새가 어긋난다.
            ActionButton(
                label = "◀◀",
                spokenLabel = replayTransportLabelFor(language, ReplayTransportStep.FastBackward),
                enabled = moveNumber > 0,
                onClick = { onMoveNumberChange((moveNumber - ReplayFastStep).coerceAtLeast(0)) },
                modifier = Modifier.weight(1f),
            )
            ActionButton(
                label = "◀",
                spokenLabel = replayTransportLabelFor(language, ReplayTransportStep.Previous),
                enabled = moveNumber > 0,
                onClick = { onMoveNumberChange(moveNumber - 1) },
                modifier = Modifier.weight(1f),
            )
            ActionButton(
                label = "▶",
                spokenLabel = replayTransportLabelFor(language, ReplayTransportStep.Next),
                enabled = moveNumber < lastMoveNumber,
                onClick = { onMoveNumberChange(moveNumber + 1) },
                modifier = Modifier.weight(1f),
            )
            ActionButton(
                label = "▶▶",
                spokenLabel = replayTransportLabelFor(language, ReplayTransportStep.FastForward),
                enabled = moveNumber < lastMoveNumber,
                onClick = { onMoveNumberChange((moveNumber + ReplayFastStep).coerceAtMost(lastMoveNumber)) },
                modifier = Modifier.weight(1f),
            )
            ActionButton(
                label = "⏭",
                spokenLabel = replayTransportLabelFor(language, ReplayTransportStep.Last),
                enabled = moveNumber < lastMoveNumber,
                onClick = { onMoveNumberChange(lastMoveNumber) },
                modifier = Modifier.weight(1f),
                icon = ReplaySkipToLastIcon,
            )
        }

        // 「형세 보기」·「추천 수」(백로그 #218) — **지금 보고 있는 수순의 국면**을 엔진에 물어 판 위에 보인다.
        // 2026-09-19에 예비 버튼으로 자리만 잡아 둔 것을 살렸다(사용자: "나중에 엔진도 개입시켜서 적극적으로 리플레이 분석").
        extraRow?.invoke()

        // ⚠️ 게이트·원장·엔진 호출은 전부 `ReplayAnalysis.kt`에 있다 — 여기서 프리미엄 판정을 다시 하지 말 것.
        // ⚠️ 버튼은 대국 화면과 **같은 컴포넌트·같은 이름표**(`UiStrings.featureShortName`)다 — 같은 기능은 같은 얼굴이어야 한다.
        ReplayAnalysisButtons(analysis)
    }
}

/**
 * 형세 지표. **켜고 끄는 것은 그래프 자신이 한다** — 대국 화면과 같은 컴포넌트를 쓴다.
 *
 * ⚠️ **형세 기록이 없으면 그래프를 아예 그리지 않는다.** 접힌 바는 값이 없을 때 `0.0`을 적는데,
 * 0.0은 "호각"이라는 뜻이라 **재지 않은 판을 호각이었다고 말하게 된다**(#156 착수 전 경고).
 */
@Composable
internal fun ReplayScoreSection(
    replay: GameReplayData,
    moveNumber: Int,
    lastMoveNumber: Int,
    capturedByBlack: Int,
    capturedByWhite: Int,
    isExpanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSeek: (Int) -> Unit,
    strings: UiStrings,
) {
    val upToNow = remember(replay, moveNumber) {
        replay.scoreSnapshots.filter { it.hasScoreData && it.moveNumber <= moveNumber }
    }
    val hasAnyScoreData = remember(replay) { replay.scoreSnapshots.any { it.hasScoreData } }

    Column(modifier = Modifier.padding(horizontal = AppSpacing.Space16)) {
        if (!hasAnyScoreData) {
            Text(
                text = gameReplayNoScoreDataFor(strings.language),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )
            return@Column
        }
        if (isExpanded) {
            // 큰 그래프(#226) — 판 전체의 형세를 가로로 넘기며 본다. 넘기면 수순이 따라가고, 위의 세부 정보 줄을 누르면 닫힌다.
            ReplayScoreGraphPanel(
                snapshots = replay.scoreSnapshots,
                moveNumber = moveNumber,
                lastMoveNumber = lastMoveNumber,
                capturedByBlack = capturedByBlack,
                capturedByWhite = capturedByWhite,
                strings = strings,
                onSeek = onSeek,
                onClose = { onExpandedChange(false) },
            )
        } else {
            // 기본 — 요약 정보(대국 화면과 같은 컴포넌트의 접힌 모양) 아래에 판 전체의 그래프. 어느 쪽을 눌러도 위의 큰 그래프가 열린다.
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Space4)) {
                ScoreTimelineGraph(
                    snapshots = upToNow,
                    capturedByBlack = capturedByBlack,
                    capturedByWhite = capturedByWhite,
                    whiteWinRate = upToNow.lastOrNull()?.whiteWinRate,
                    isExpanded = false,
                    onExpandedChange = { onExpandedChange(true) },
                    modifier = Modifier.fillMaxWidth(),
                )
                ReplayScoreOverviewGraph(
                    snapshots = replay.scoreSnapshots,
                    moveNumber = moveNumber,
                    lastMoveNumber = lastMoveNumber,
                    onOpen = { onExpandedChange(true) },
                )
            }
        }
    }
}

/**
 * 「변곡점」 구간(2026-09-20 사용자 리메이크 — "큰 실수"를 대체한다). 칩을 누르면 그 수로 뛴다.
 *
 * ⚠️ **누가 두었는지 보지 않는다** — [ScoreSwingHighlight]는 [ScoreSnapshot] 하나만으로
 * 고르므로, 사람:사람·사람:AI·AI:AI 어느 조합의 대국에도 똑같이 뜬다(옛 "실착" 목록은
 * 사람이 둔 수에만 붙었다).
 *
 * ⚠️ **잴 수 있는 수가 하나도 없는 것**과 **재 봤더니 변곡점이 없는 것**은 다른 말이다 — 앞의
 * 것을 "변곡점 없음"으로 적으면 잴 자료가 없었던 판을 형세가 안정적이던 판으로 바꿔 말하게 된다.
 * ⚠️ 기준은 스냅샷 유무가 아니라 [canMeasureScoreSwings]다(백로그 #207) — 예전엔 기록이 하나라도 있으면
 * "없음"으로 갔는데, #200부터 변곡점은 연속한 신경망 평가끼리만 재므로 로컬 계산만 쌓인 판이 거기 섞였다.
 */
@Composable
internal fun ReplayScoreSwingSection(
    canMeasureSwings: Boolean,
    swings: List<ScoreSwingHighlight>,
    isRemeasuringScores: Boolean,
    currentMoveNumber: Int,
    strings: UiStrings,
    onJumpTo: (Int) -> Unit,
) {
    val language = strings.language
    val remeasuringSuffix = if (isRemeasuringScores) " \u00B7 ${gameReplayRemeasuringScoresFor(language)}" else ""
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.Space16),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Space2),
    ) {
        Text(
            text = "${gameReplayScoreSwingSectionFor(language)} \u00B7 ${gameReplayScoreSwingCriterionFor(language)}$remeasuringSuffix",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.secondary,
        )
        when {
            !canMeasureSwings -> Text(
                text = gameReplayNoScoreDataForSwingsFor(language),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )

            swings.isEmpty() -> Text(
                text = gameReplayNoScoreSwingsFor(language),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )

            else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space6)) {
                items(swings, key = { it.moveNumber }) { highlight ->
                    ReplayToggleButton(
                        label = gameReplayScoreSwingChipLabelFor(
                            language,
                            highlight.moveNumber,
                            highlight.swing,
                        ),
                        // 지금 서 있는 수의 칩은 **채워서** 표시한다. 프리미엄 테두리를 강조에
                        // 쓰지 않는다 — 그 금색은 "프리미엄 축의 기능"이라는 뜻이 이미 있다.
                        isOn = highlight.moveNumber == currentMoveNumber,
                        onClick = { onJumpTo(highlight.moveNumber) },
                        minHeight = ScoreSwingChipMinHeight,
                        contentPadding = ScoreSwingChipContentPadding,
                    )
                }
            }
        }
    }
}

/**
 * 켜짐이 **배경으로** 보이는 작은 버튼. 대국 화면의 `ToggleActionButton`과 생김새를 맞췄지만,
 * 그쪽은 `GameActionButtonState`·`GameUiEvent`를 받아 대국 세션에 묶여 있어 여기서는 못 쓴다.
 *
 * ⚠️ 높이를 고정하지 않는다(함정 9) — 글꼴 배율 2.0에서 글자 상자가 잘린다. 라벨은 한 줄로
 * 유지하되 넘치면 말줄임한다(대국 화면 버튼들과 같은 처리).
 */
@Composable
private fun ReplayToggleButton(
    label: String,
    isOn: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = ActionButtonMinHeight,
    contentPadding: PaddingValues = ActionButtonContentPadding,
) {
    val content = @Composable {
        Text(
            text = label,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
    if (isOn) {
        Button(
            onClick = onClick,
            modifier = modifier.heightIn(min = minHeight),
            shape = ActionButtonShape,
            contentPadding = contentPadding,
        ) { content() }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier.heightIn(min = minHeight),
            shape = ActionButtonShape,
            contentPadding = contentPadding,
        ) { content() }
    }
}

/**
 * 변곡점 칩의 최소 높이 — 이동 버튼([ActionButtonMinHeight], 48dp)보다 **20% 낮다**
 * (2026-09-19 사용자: *"세로 여백이 많아 보인다"*, 2026-09-20 "변곡점"으로 리메이크해도 유지).
 *
 * ⚠️ **48dp를 밑도는 것은 의도다.** Material의 권장 터치 영역이 48dp이므로 이 칩은 그보다 작고,
 * 그래서 **화면의 주 조작부에는 이 높이를 쓰지 않는다** — ⏮◀▶⏭와 수순 번호는 48dp 그대로다.
 * 칩은 "바로 그 수로 뛰는 지름길"이라 같은 일을 슬라이더·이동 버튼으로도 할 수 있다.
 * ⚠️ `height`가 아니라 `heightIn(min=)`이다(함정 9) — 글꼴 배율이 커지면 칩도 함께 자란다.
 */
private val ScoreSwingChipMinHeight: Dp = ActionButtonMinHeight * 0.8f

/** 낮아진 칩에 맞춘 안쪽 여백 — 높이만 줄이고 패딩을 그대로 두면 글자가 상자에 낌다. */
private val ScoreSwingChipContentPadding = PaddingValues(horizontal = AppSpacing.Space10, vertical = AppSpacing.Space4)


/** 머리말 둘째 줄의 글 한 줄 — 기보 보기(`GameRecordViewer`)의 대국자 · 결과 · 날짜 줄. */
@Composable
internal fun ReplayHeaderSubtitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.secondary,
    )
}
