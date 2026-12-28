package com.worksoc.goaicoach.ui.play

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.worksoc.goaicoach.application.analysis.JsonPositionAnalysisCacheOpeningInitialMoveCount
import com.worksoc.goaicoach.application.analysis.JsonPositionAnalysisCacheOpeningMaxMoveCount
import com.worksoc.goaicoach.application.engine.EngineBenchmarkProfile
import com.worksoc.goaicoach.application.engine.EngineBenchmarkProgress
import com.worksoc.goaicoach.application.gamehistory.countReviewRecommendationMistakes
import com.worksoc.goaicoach.application.guide.GuideSurface
import com.worksoc.goaicoach.application.rankmeasure.rankMeasureMatchup
import com.worksoc.goaicoach.application.session.GameSessionTurnTimeState
import com.worksoc.goaicoach.match.isRankMeasure
import com.worksoc.goaicoach.presentation.GameScreenState
import com.worksoc.goaicoach.presentation.GameUiEvent
import com.worksoc.goaicoach.presentation.shouldCollapseMenuAfterEvent
import com.worksoc.goaicoach.ui.board.MinFittedBoardSide
import com.worksoc.goaicoach.ui.board.fittedBoardMaxHeightPx
import com.worksoc.goaicoach.ui.designsystem.AppSpacing
import com.worksoc.goaicoach.ui.guide.GuideAnchor
import com.worksoc.goaicoach.ui.guide.GuideBlockingOverlays
import com.worksoc.goaicoach.ui.home.LocalRankMeasureUiState
import com.worksoc.goaicoach.ui.home.RankMeasureChangeDialog
import com.worksoc.goaicoach.ui.l10n.GuideToolLabels
import com.worksoc.goaicoach.ui.l10n.LocalUiStrings
import com.worksoc.goaicoach.ui.l10n.UiLanguage
import com.worksoc.goaicoach.ui.l10n.rankedOpponentLineFor
import com.worksoc.goaicoach.ui.quickactions.AppQuickActions
import com.worksoc.goaicoach.ui.setup.KaTrainUxMenuButton

@Composable
internal fun GoCoachContent(
    screenState: GameScreenState,
    benchmarkProgress: EngineBenchmarkProgress?,
    benchmarkResult: EngineBenchmarkProfile?,
    onScoreGraphExpandedChange: (Boolean) -> Unit,
    onFinalJudgementReview: () -> Unit,
    /**
     * 끝난 판을 다시보기로 연다(백로그 #185) — 계가 팝업과 하단 액션바가 **같은 곳**을 부른다.
     * ⚠️ **이동이라 `GameUiEvent`가 아니다** — `onExitGame`과 같은 선이다.
     */
    onReviewFinishedGame: () -> Unit,
    /** 대국 설정 화면으로 간다(백로그 #185) — 끝난 판에서 하단 액션바가 여는 길. */
    onOpenGameSetup: () -> Unit,
    /** ☰ 메뉴 최하단의 '대국 나가기'(백로그 #175)와 끝난 판 윗줄의 「← 홈」(QA-01)이 부른다. 홈으로 돌아간다. */
    onExitGame: () -> Unit,
    selectedLanguage: UiLanguage,
    onLanguageChange: (UiLanguage) -> Unit,
    turnTimeState: GameSessionTurnTimeState,
    onEvent: (GameUiEvent) -> Unit,
) {
    val strings = LocalUiStrings.current
    val cacheOptimizationPrompt = if (benchmarkProgress == null && benchmarkResult == null) {
        screenState.cacheOptimizationPrompt
    } else {
        null
    }
    var isDisplayMenuExpanded by remember { mutableStateOf(false) }
    val onMenuEvent: (GameUiEvent) -> Unit = { event ->
        onEvent(event)
        if (shouldCollapseMenuAfterEvent(event)) {
            isDisplayMenuExpanded = false
        }
    }
    // ⚠️ **닫았다는 기억을 이 화면이 혼자 들지 않는다**(백로그 #185). 「복기하기」가 목적지를
    // 바꾸면 이 조각이 컴포지션에서 빠졌다가 돌아오는데, 그때 `remember`가 새로 만들어져
    // **판정 결과가 다시 뜬다**(2026-09-22 실기에서 잡혔다). 그래서 화면 밖에도 함께 적는다.
    var dismissedFinalJudgementKey by remember { mutableStateOf(FinishedGameFlow.dismissedJudgementKey) }
    // 백로그 #200 — 「확인」(또는 바깥 탭)으로 판정 결과를 닫은 **그 판의 열쇠**. 말풍선은 이 열쇠가 지금 판과 같을 때만 뜬다.
    // ⚠️ **일부러 화면 안(`remember`)에만 둔다** — 판정 결과의 "닫았음"(`FinishedGameFlow`)과 반대다. 복기·홈·설정으로
    //   나가면 이 조각이 컴포지션에서 빠지며 함께 사라지고, 돌아와도 판정 결과가 다시 뜨지 않으니(그쪽은 화면 밖에 적혀 있다)
    //   다시 설 일이 없다 — 그래서 *"나가면 사라진다"* 와 *"한 판에 한 번"* 이 따로 적지 않아도 성립한다.
    //   새 대국·재대국은 바로 아래 효과가 비우고, 열쇠(수순·결과)가 달라져도 뜨지 않는다.
    var reviewRecommendationKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(screenState.isGameEnded) {
        if (!screenState.isGameEnded) {
            dismissedFinalJudgementKey = null
            FinishedGameFlow.clearDismissedJudgement()
            reviewRecommendationKey = null
        }
    }
    val finalJudgementKey = screenState.finalScoreJudgement?.dialogKey(screenState.gameState.moves.size)
    val finalJudgementToShow = screenState.finalScoreJudgement
        ?.takeIf { finalJudgementKey != null && dismissedFinalJudgementKey != finalJudgementKey }
    val dismissFinalJudgement = {
        dismissedFinalJudgementKey = finalJudgementKey
        FinishedGameFlow.markJudgementDismissed(finalJudgementKey)
    }

    // 백로그 #200 — 이 판의 「5집 이상 실착」 수. 판정 결과 팝업의 배지와 팝업 뒤 말풍선이 **같은 값**을 쓴다.
    // `null`은 "잴 자료가 없었다"라 둘 다 띄우지 않는다(0과 다르다 — `countReviewRecommendationMistakes`의 KDoc).
    val reviewMistakeCount = if (screenState.isGameEnded) {
        countReviewRecommendationMistakes(screenState.gameState.moves, screenState.score.snapshots)
    } else {
        null
    }
    val closeFinalJudgementAndRecommendReview = {
        reviewRecommendationKey = finalJudgementKey
        dismissFinalJudgement()
    }
    // ⚠️ 새 판 준비 중이면 잠시 숨긴다(지우지는 않는다) — 재대국을 누르면 새 판이 서기까지 끝난 판이 몇 초 더 보이는데
    //   (실기 약 20초), 그 위에 말풍선이 남으면 방금 떠난 판을 권하는 셈이다. 새 판이 서면 위 효과가 비운다.
    //   그 구간은 `showsFinishedGame` 한 곳에서 정한다(QA-06, 2026-11-23 — 결과 배지 · 끝난 판 버튼 · 「← 홈」과 같은 규칙).
    val showReviewRecommendation = screenState.showsFinishedGame &&
        finalJudgementToShow == null &&
        reviewRecommendationKey != null &&
        reviewRecommendationKey == finalJudgementKey &&
        (reviewMistakeCount ?: 0) >= 1

    // ⚠️ **벤치마크 팝업은 여기서 그리지 않는다**(2026-09-10). 이 화면은 `InGame`에서만
    // 컴포즈되는데 '엔진 성능 측정' 버튼은 **설정 화면**에 있어서, 여기서 그리면 설정에서 누른
    // 사용자는 막힘·진행·결과·실패 **넷 다** 보지 못한다. 셸(`GoCoachApp`)이 목적지와 무관하게
    // 한 번 그린다(`EngineBenchmarkOverlays`).
    // ⚠️ 그래도 `benchmarkProgress`/`benchmarkResult`는 계속 받는다 — **그리기 위해서가 아니라,
    // 벤치마크가 떠 있는 동안 이 화면의 다른 팝업을 미루기 위해서**다(아래 세 곳).

    if (cacheOptimizationPrompt != null) {
        CacheOptimizationPromptDialog(
            title = strings.cacheOptTitle,
            message = strings.cacheOptBody(
                initialCount = JsonPositionAnalysisCacheOpeningInitialMoveCount,
                maxCount = JsonPositionAnalysisCacheOpeningMaxMoveCount,
                moveCount = cacheOptimizationPrompt.moveCount,
                targetCount = cacheOptimizationPrompt.targetCount,
            ),
            strings = strings,
            onAccept = { onEvent(GameUiEvent.AcceptCacheOptimizationPrompt) },
            onDismiss = { onEvent(GameUiEvent.DismissCacheOptimizationPrompt) },
        )
    }

    // AI 대 AI 관전 중에는 화면이 꺼지지 않게 한다(#205) — 꺼지면 #202에 따라 대국이 멈춘다.
    KeepScreenOnWhile(shouldKeepScreenOnWhileWatching(screenState.matchMode, screenState.isGameEnded))

    // **통과 알림 + 계가 묻기**(백로그 #175). ⚠️ 상태를 이 파일에 두지 않고 그 파일이 들게 한다 —
    // `GoCoachApp.kt`의 상태 훅 예산이 0이고, 여기도 같은 이유로 가볍게 유지한다.
    // ⚠️ **벤치마크가 떠 있는 동안에는 띄우지 않는다** — 아래 계가 팝업과 같은 이유다(팝업이 겹친다).
    if (benchmarkProgress == null && benchmarkResult == null) {
        PassNoticeHost(
            screenState = screenState,
            // '예' = **나도 통과**. 종국 판정은 규칙(`MatchReferee`)이 하고 이 팝업은 하지 않는다.
            onPassAgain = { onEvent(GameUiEvent.Pass) },
        )
        // **AI의 기권 제안**(백로그 #213) — 가망 없는 판에서 AI가 한 번 묻는다. 답이 올 때까지 AI는 두지 않는다.
        AiResignationOfferHost(screenState = screenState, onAnswer = { accepted -> onEvent(GameUiEvent.AnswerAiResignation(accepted)) })
    }

    if (finalJudgementToShow != null && benchmarkProgress == null && benchmarkResult == null) {
        FinalJudgementDialog(
            judgement = finalJudgementToShow,
            strings = strings,
            // 바깥 탭·뒤로 가기도 「확인」과 같은 "닫기"다 — 둘 다 복기로 가지 않았으니 말풍선이 한 번 더 권한다(백로그 #200).
            onDismiss = closeFinalJudgementAndRecommendReview,
            onReview = {
                onFinalJudgementReview()
                closeFinalJudgementAndRecommendReview()
            },
            // ⚠️ **팝업을 먼저 닫고 나간다** — 닫지 않으면 대국 기록 화면 위에 계가 결과가
            // 그대로 떠 있다(다이얼로그는 별도 윈도우라 목적지가 바뀌어도 살아남는다, 함정 7).
            onReplay = {
                dismissFinalJudgement()
                onReviewFinishedGame()
            },
            reviewMistakeCount = reviewMistakeCount,
            // 승급 대국이면 그 판의 상대 급수를 남긴다(백로그 #219). 좌석은 다음 대국을 시작할 때까지 둔 급수 그대로다.
            opponentLine = screenState.playerSetup.rankMeasureMatchup()?.let { matchup ->
                rankedOpponentLineFor(strings.language, matchup.opponentRank)
            },
        )
    }

    // 기력 변동 팝업(백로그 #219, 사용자 2026-10-07) — **판정 결과 창이 닫힌 뒤에** 띄운다. 둘은 별도 윈도우라 함께 뜨면
    // 위아래가 정해지지 않는다(함정 7). **그 승급 대국의 화면에만** 띄운다 — 결과 창에서 바로 복기로 가 일반 대국으로 이어 두면(#320)
    // 아직 답하지 않은 승급 창이 남아 있는데, 그 판의 일이 아니다. 나가면 홈이 띄운다.
    val rankMeasureUiState = LocalRankMeasureUiState.current
    if (finalJudgementToShow == null && screenState.playerSetup.isRankMeasure()) RankMeasureChangeDialog(rankMeasureUiState)

    StoreReviewPromptHost(
        completedJudgementKey = finalJudgementKey?.takeIf {
            screenState.showsFinishedGame && finalJudgementToShow == null && dismissedFinalJudgementKey == it
        },
        isBlockedByDialog = benchmarkProgress != null ||
            benchmarkResult != null ||
            rankMeasureUiState.pendingChange != null ||
            rankMeasureUiState.state.promotionOffer != null,
    )

    // ⚠️ 판을 한 화면에 맞추려고 **세 높이**를 잰다(백로그 #139 1차, 계산은 `fittedBoardMaxHeightPx`).
    //   · 뷰포트 — `verticalScroll` **앞**에서 잰다. 스크롤 안에서는 잴 높이가 없다(함정 45).
    //   · 내용 전체 — `verticalScroll` **뒤**, 그리고 `wrapContentHeight` **뒤**에서 잰다(padding까지 포함).
    //     ⚠️ `verticalScroll`은 `fillMaxSize`의 **최소 높이를 그대로 넘긴다** — 그래서 내용이 화면보다
    //     짧으면 뷰포트 높이로 늘어나 재진다. 그러면 상한이 지금 판 크기에 **고정**되어, 그래프를 접거나
    //     화면이 커져도 판이 다시 커지지 않는다(실측: 그래프 접은 뒤 판이 바닥 크기에 갇혔다).
    //     `wrapContentHeight`가 그 최소를 풀어 **본래 높이**를 재게 한다. 보이는 배치는 같다(위 정렬).
    //   · 판 — `GamePlaySection`이 알려 준다.
    // 보통 폰에서는 상한이 가로폭보다 커서 판이 그대로다 — 줄어드는 것은 넘칠 때(폴드 안쪽 화면 등)뿐이다.
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var contentHeightPx by remember { mutableIntStateOf(0) }
    var boardHeightPx by remember { mutableIntStateOf(0) }
    // 백로그 #200 — 「복기하기」 말풍선이 판을 가리지 않고 그 오른쪽 아래에 서려고 **판 자리**와 **오버레이 원점**을
    // 루트 기준으로 잰다. ⚠️ 둘 다 오버레이의 측정 단계에서만 읽는다(스크롤마다 바뀐다 — 이 화면을 다시 짜지 않게).
    var boardSlotInRoot by remember { mutableStateOf<Rect?>(null) }
    var reviewOverlayOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val boardMaxHeight = fittedBoardMaxHeightPx(
        viewportPx = viewportHeightPx,
        contentPx = contentHeightPx,
        boardPx = boardHeightPx,
        minBoardPx = with(density) { MinFittedBoardSide.roundToPx() },
    )?.let { px -> with(density) { px.toDp() } }

    if (isDisplayMenuExpanded) {
        AlertDialog(
            onDismissRequest = { isDisplayMenuExpanded = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier.fillMaxWidth(0.9f),
            title = {
                Text(
                    // ⚠️ **`matchSetup`("대국 설정")이 아니라 `settingsTitle`("설정")이다**(백로그 #110).
                    // 이 다이얼로그에는 언어·표시 옵션·탐색 시간·진단 액션뿐이고 **플레이어 설정과
                    // 계가/판 설정은 없다** — #76이 사문화된 `showSettings` 블록과 함께 지웠다.
                    // 그 둘을 바꾸는 곳은 대국 설정 로비(대국 시작 전)와 홈 → `설정` 화면(대국 중에도
                    // 가능, 종국 전에는 판 크기·접바둑 잠김)이다.
                    // ⚠️ `matchSetup` 자체를 건드리지 말 것 — 나머지 두 호출부는 맞다
                    // (`GameSetupLobby.kt`가 진짜 대국 설정 화면, `SettingsScreen.kt`가 그 섹션 헤더).
                    text = strings.settingsTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.Space8)
                ) {
                    ExpandedGameMenuSection(
                        screenState = screenState,
                        selectedLanguage = selectedLanguage,
                        onLanguageChange = onLanguageChange,
                        onEvent = onMenuEvent,
                        // 나가면 메뉴도 함께 닫는다 — 안 닫으면 홈 위에 대국 메뉴가 남는다.
                        onExitGame = {
                            isDisplayMenuExpanded = false
                            onExitGame()
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { isDisplayMenuExpanded = false }) {
                    Text(strings.close)
                }
            }
        )
    }

    // ⚠️ **배치 갈래**(백로그 #141) — 폰 배치(스크롤 + #139 판 맞춤) / 넓은 배치(스크롤 없음, 판이 남는
    //   높이를 전부). 판정은 **뷰포트 크기만** 본다(`gameScreenLayoutFor`) — 그래프·범례가 떠도 배치가
    //   흔들리지 않는다. 상태바·내비게이션 바는 여기서 한 번 뺀다.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val layout = gameScreenLayoutFor(maxWidth.value, maxHeight.value)
        if (layout.isWide) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = GameScreenEdgePadding, vertical = AppSpacing.Space12),
            ) {
                GamePlaySection(
                    screenState = screenState,
                    onReviewFinishedGame = onReviewFinishedGame,
                    onOpenGameSetup = onOpenGameSetup,
                    layout = layout,
                    // 넓은 배치는 스크롤이 없어 #139의 판 맞춤이 필요 없다 — 판이 남는 높이를 가진다.
                    boardMaxHeight = null,
                    onBoardHeightChanged = {},
                    onScoreGraphExpandedChange = onScoreGraphExpandedChange,
                    turnTimeState = turnTimeState,
                    onEvent = onEvent,
                    onBoardSlotPositioned = { slot -> boardSlotInRoot = slot },
                    // 넓은 배치도 ☰ 왼쪽에 빠른 버튼 묶음(#270) — 폰 배치의 윗줄과 같은 짝이다.
                    wideMenuButton = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppQuickActions()
                            KaTrainUxMenuButton(
                                menuExpanded = isDisplayMenuExpanded,
                                onMenuExpandedChange = { expanded -> isDisplayMenuExpanded = expanded },
                            )
                        }
                    },
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { size -> viewportHeightPx = size.height }
                    .verticalScroll(rememberScrollState())
                    .wrapContentHeight(align = Alignment.Top)
                    .onSizeChanged { size -> contentHeightPx = size.height }
                    .padding(GameScreenEdgePadding),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Space12),
            ) {
                GameHeaderSection(
                    screenState = screenState,
                    isDisplayMenuExpanded = isDisplayMenuExpanded,
                    onDisplayMenuExpandedChange = { expanded -> isDisplayMenuExpanded = expanded },
                    onExitGame = onExitGame,
                )

                GamePlaySection(
                    screenState = screenState,
                    onReviewFinishedGame = onReviewFinishedGame,
                    onOpenGameSetup = onOpenGameSetup,
                    layout = layout,
                    boardMaxHeight = boardMaxHeight,
                    onBoardHeightChanged = { height -> boardHeightPx = height },
                    onScoreGraphExpandedChange = onScoreGraphExpandedChange,
                    turnTimeState = turnTimeState,
                    onEvent = onEvent,
                    onBoardSlotPositioned = { slot -> boardSlotInRoot = slot },
                    // 폰 배치의 ☰는 헤더(`GameHeaderSection`)가 그린다.
                    wideMenuButton = {},
                )
            }
        }
    }

    // 판정 결과를 닫은 뒤의 「복기하기」 추천(백로그 #200) — **본문 뒤에** 둔다: 형제는 나중이 위에 그려진다(함정 38).
    //   자리는 판 안 아래 끝(폰 — 결과 배지를 가리지 않게, QA-07) → 판 오른쪽 → 화면 오른쪽 아래 끝(폴드) 순이다(`reviewRecommendationPlacement`).
    //   오버레이는 말풍선 밖을 누르는 것을 가로채지 않는다 — 새 대국·재대국 버튼은 그대로 눌린다. 예외는 말풍선이 판에
    //   겹칠 때의 판 위이고, 그때 판을 누르면 말풍선이 닫힌다(끝난 판이라 판에 둘 수는 없다).
    if (showReviewRecommendation) {
        ReviewRecommendationOverlay(
            boardSlotInRoot = { boardSlotInRoot },
            originInRoot = { reviewOverlayOriginInRoot },
            character = reviewRecommendationCharacterFor(screenState.playerSetup),
            mistakeCount = reviewMistakeCount ?: 0,
            language = strings.language,
            closeLabel = strings.close,
            onOpenReview = {
                reviewRecommendationKey = null
                onReviewFinishedGame()
            },
            onDismiss = { reviewRecommendationKey = null },
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .onGloballyPositioned { coordinates -> reviewOverlayOriginInRoot = coordinates.positionInRoot() },
        )
    }

    // ⑤ 대국 화면 — 첫돌이가 **버튼마다 하나씩** 안내한다(백로그 #128, 사용자 확정 ⓒ: 첫 대국에
    // 한 번만 / 2026-09-09 지시: 버튼별로 쪼개고 버튼 옆에서, 버튼에 동그라미).
    //
    // ⚠️ **이 호출이 `Column` 뒤에 있는 이유** — 실기에서 동그라미는 그려지는데 말풍선이 보이지
    // 않았다. 이 화면의 형제들은 `MainActivity`의 `Box` 자식이라 **나중에 온 것이 위에 그려진다**:
    // 앞에 두면 반상이 말풍선을 덮는다. `fillMaxSize` 오버레이가 레이아웃을 밀지 않는 것도
    // 부모가 `Box`이기 때문이다(`Column`이었다면 판을 밀어냈을 것이다).
    //
    // ⚠️ **`blocked`가 이 앵커의 핵심이다.** 위 사슬의 팝업들은 **별도 윈도우**라 창 안 카드를
    // 덮는다 — 덮인 채 "봤음"으로 기록되면 사용자 기준으로는 **0번** 보게 되고, 그것이 사용자
    // 확정 ⓒ를 조용히 무효화한다. 그래서 여섯을 전부 센다.
    // ⚠️ `isGameEnded`를 반드시 넣는다 — `GoCoachApp`의 **끝난 대국 복원** 경로가 그 상태로 들어오고,
    //   그 자리에서 도구를 소개하는 것은 뜻이 없다. (`moves.isEmpty()`를 트리거로 쓰지 말 것 —
    //   접바둑 첫 대국은 AI가 먼저 두므로 그 조건이 첫 프레임에 이미 거짓이다.)
    // ⚠️ **엔진 멈춤 팝업은 이 목록이 볼 수 없다** — 그 상태는 `GamePlaySection` **안**에 있다.
    //   설계 심사가 정직하게 신고한 사각지대이고, 그 팝업이 뜬 채 카드가 함께 뜨면 카드는 덮인다.
    //   다만 카드는 **누를 때만** 기록하므로 소진되지는 않는다(그 비대칭이 `GuideCard`의 KDoc에 있다).
    // ⚠️ 이 앵커는 `CompositionLocalProvider` **안**에 있어야 한다 — 밖에서 그리면
    //   `LocalConsumableUiState`·`LocalUiStrings` 같은 것들이 조용히 기본값으로 잡힌다.
    GuideAnchor(
        surface = GuideSurface.InGame,
        blocked = GuideBlockingOverlays.isShowing ||
            screenState.isGameEnded ||
            benchmarkProgress != null ||
            benchmarkResult != null ||
            cacheOptimizationPrompt != null ||
            finalJudgementToShow != null ||
            isDisplayMenuExpanded,
        // ⚠️ **화면에 적힌 그대로 인용한다** — 가이드가 다른 낱말로 부르면 사용자가 그것을 찾지 못한다.
        //   (돋보기·판 크기 단계는 #143이 그 버튼을 메뉴로 옮기며 함께 지웠다.)
        toolLabels = GuideToolLabels(
            eval = strings.eval,
            topMoves = strings.topMovesAction,
        ),
        // 코치마크가 판 터치를 다 먹는 동안 흐른 시간은 첫 수 시간에 넣지 않는다 — 넘길 때마다 지금 차례를 새로 연다(QA-21, 2026-11-23).
        // ⚠️ 사람 차례에만 — `restartCurrentTurn`은 누적은 두고 시작 시각만 옮기므로 AI 차례에 부르면 AI 시간이 준다(접바둑 첫 판은 AI가 먼저).
        onAcknowledged = { if (!screenState.isGameEnded && screenState.matchSeats.current.isHuman) onEvent(GameUiEvent.RestartTurnClock) },
    )
}

/**
 * 대국 화면 최상위 여백. 보드 "최대 크기" 모드가 **정확히 이 값을 되찾아** 화면 폭 끝까지
 * 그리므로(#38, `GamePlaySection`), 두 값이 어긋나면 보드가 화면 밖으로 나가거나 여백이 남는다.
 * 그래서 숫자를 두 곳에 적지 않고 여기 하나로 둔다.
 */
internal val GameScreenEdgePadding = 16.dp
