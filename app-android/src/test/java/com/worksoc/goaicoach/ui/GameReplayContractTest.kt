package com.worksoc.goaicoach.ui

import com.worksoc.goaicoach.architecture.RepoPaths
import com.worksoc.goaicoach.architecture.readContractSource
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 대국 다시보기(백로그 #156)가 지켜야 할 배치. **전부 어겨도 컴파일은 되고 다른 테스트는
 * 초록이다** — 그래서 소스 계약으로 든다.
 */
class GameReplayContractTest {

    /** 주석·import를 걷어낸 본문만 본다 — 이름이 주석에 남아 그물이 헐거워지는 것을 막는다(함정 10-2). */
    private fun source(path: String): String =
        File(path).readContractSource()
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .lines()
            .filterNot { it.trimStart().startsWith("import ") }
            .joinToString("\n") { it.substringBefore("//") }

    private val replay = source(RepoPaths.uiFile("GameReplayScreen.kt").path)
    private val history = source(RepoPaths.uiFile("GameHistoryScreen.kt").path)
    private val analysis = source(RepoPaths.uiFile("ReplayAnalysis.kt").path)
    private val shell = source(RepoPaths.uiFile("GoCoachApp.kt").path)
    private val banner = source(RepoPaths.uiFile("BannerAdView.kt").path)

    /**
     * ⚠️ **셸의 상태 훅 예산은 42/42로 여유 0이다**(함정 3). 다시보기를 `ScreenDestination`으로
     * 올리면 목적지 하나당 최소 한 줄의 상태가 셸에 생겨 `LayeringContractTest`가 깨진다 —
     * 그런데 그 실패 메시지는 "셸이 커졌다"고만 말해서, 다음 사람이 원인을 여기서 찾지 못한다.
     */
    @Test
    fun theShellDoesNotKnowAboutTheReplayScreen() {
        listOf("GameReplayScreen", "GameReplayData", "buildGameReplayTimeline").forEach { name ->
            assertFalse(
                "`GoCoachApp.kt`가 `$name`을 안다 — 다시보기 배선이 셸로 올라왔다. " +
                    "재생 상태는 대국 기록 화면이 소유한다(백로그 #156).",
                shell.contains(name),
            )
        }
    }

    /**
     * ⚠️ **셸의 `uxOptions`를 고치면 자동저장이 그대로 받아 적는다**(함정 2) — 다시보기에서
     * 수순 번호를 켰다는 이유로 **다음 대국의 판에 번호가 남는다.** 그래서 이 화면은 자기
     * [KaTrainUxOptions]를 새로 만든다.
     */
    @Test
    fun theReplayScreenBuildsItsOwnUxOptions() {
        assertTrue(
            "다시보기가 자기 `KaTrainUxOptions(`를 만들지 않는다 — 셸 설정을 빌려 쓰면 " +
                "자동저장이 대국 설정을 영구히 바꾼다(함정 2).",
            replay.contains("KaTrainUxOptions("),
        )
        assertFalse(
            "다시보기가 `GameUiEvent.ChangeUxOptions`를 보낸다 — 그 경로는 셸의 설정을 " +
                "영구 저장한다. 지역 상태로만 바꿀 것.",
            replay.contains("ChangeUxOptions"),
        )
    }

    /**
     * ⚠️ **시스템 뒤로가기가 복기를 건너뛰고 홈으로 튄다.** 셸의 `BackHandler`는 목적지가
     * Home이 아니면 무조건 `exitToHome()`을 부른다 — 다시보기는 목적지가 아니라 하위 상태라
     * 셸이 그것을 모른다. 이 저장소의 **중첩 `BackHandler` 첫 사례**다.
     */
    @Test
    fun theReplayScreenCatchesTheSystemBackItself() {
        assertTrue(
            "다시보기에 `BackHandler`가 없다 — 뒤로가기가 목록을 건너뛰고 홈으로 튄다.",
            replay.contains("BackHandler"),
        )
    }

    /**
     * ⚠️ **판 위 착수 평가 색은 대국 화면에서 파는 기능이다**(`GoBoard.kt`가
     * `uxOptions.showMoveReview && premium.isActive`로 가른다). 다시보기가 그 판정을 자기
     * 손으로 다시 하면 **같은 권한에 지급 경로가 둘**이 되고, 쉬운 쪽이 설계를 무력화한다(함정 14).
     * 무료로 주는 것은 실착 **목록**이고, 판 위 색은 `GoBoard`의 판정을 그대로 따른다.
     */
    @Test
    fun theReplayScreenDoesNotReopenThePremiumGate() {
        listOf("LocalPremiumUiState", "FeatureAccessPolicy", "FeatureId.MoveReview").forEach { name ->
            assertFalse(
                "다시보기가 `$name`을 직접 본다 — 프리미엄 판정은 `GoBoard`가 한다. " +
                    "두 번째 판정 경로를 만들지 말 것(함정 14).",
                replay.contains(name),
            )
        }
    }

    /**
     * ⚠️ **판은 읽기 전용이어도 끌기를 삼킨다.** `GoBoard`의 제스처 루프는
     * `awaitFirstDown().consume()`을 `inputEnabled` 판정보다 **먼저** 한다 — 스크롤 부모 안에
     * 넣으면 판 위에서 시작한 끌기로는 화면이 굴러가지 않는다(함정 44). 게다가 스크롤 안에서는
     * `min(가로, 세로)`가 늘 가로폭이라 넓은 화면에서 판이 화면 밖으로 넘친다(함정 45).
     */
    @Test
    fun theReplayScreenHasNoScrollParent() {
        assertFalse(
            "다시보기가 `verticalScroll`을 쓴다 — 판이 끌기를 삼켜 스크롤이 안 되고(함정 44), " +
                "판 높이 제약이 무한해진다(함정 45). 판에 `weight`를 줄 것.",
            replay.contains("verticalScroll"),
        )
        assertTrue(
            "판이 남는 높이를 받지 않는다 — 조작부가 화면 밖으로 밀린다.",
            replay.contains(".weight(1f)"),
        )
    }

    /**
     * ⚠️ **본문 없는 옛 기록은 눌려서는 안 된다.** 2026-09-18 이전 기록에는 수순이 저장된 적이
     * 없어(#151) 다시보기가 영영 열리지 않는다 — 눌러도 아무 일이 없는 행은 고장으로 읽힌다.
     */
    @Test
    fun onlyRowsWithAStoredRecordAreClickable() {
        assertTrue(
            "목록 행의 클릭이 `hasReplay`로 갈리지 않는다 — 열리지 않는 행이 눌린다.",
            history.contains("takeIf { entry.hasReplay }"),
        )
    }

    /**
     * 사용자가 정한 세로 차례(2026-09-19 두 번째 정정): **광고 → 큰 실수 → 사석·승률 → 판 → 조작부.**
     *
     * ⚠️ **한 번 바뀐 차례다.** 첫 판(같은 날 앞서)은 「조작부 → 사석·승률」 순이었는데, 사용자가
     * 사석·승률(형세 요약)을 판 **위**로 다시 올렸다 — 세 요약(실수·형세·판)이 조작부보다
     * 먼저 오고, 조작하는 도구(슬라이더·버튼)는 맨 끝에 남는다.
     *
     * ⚠️ 차례가 바뀌어도 **컴파일도 되고 화면도 뜬다** — 블록을 옮기는 것은 한 줄 이동이라
     * 다음 사람이 무심코 되돌리기 쉽다. 의도가 있는 배치이므로 소스에서 못박는다.
     */
    @Test
    fun theBlocksStayInTheOrderTheUserChose() {
        val order = listOf(
            "SubscriptionAwareBannerAd(",
            "ReplayScoreSwingSection(",
            "ReplayScoreSection(",
            "GoBoard(",
            "ReplayControls(",
        )
        val positions = order.map { name ->
            val at = replay.indexOf(name)
            assertTrue("다시보기 화면에서 `$name` 호출을 찾지 못했다.", at >= 0)
            name to at
        }
        positions.zipWithNext { (leftName, left), (rightName, right) ->
            assertTrue(
                "세로 차례가 어긋났다 — `$rightName`이 `$leftName`보다 위에 있다. " +
                    "사용자가 정한 차례는 광고 → 큰 실수 → 사석·승률 → 판 → 조작부다(2026-09-19).",
                left < right,
            )
        }
    }

    /**
     * ⚠️ **섹션 간격이 흩어지면 "일관성 있게 줄여 달라"는 요청이 다시 열린다.** 최상위 `Column`의
     * `verticalArrangement`가 간격의 **유일한** 정본이어야 한다 — 개별 섹션(블런더·형세·조작부)이
     * 다시 자기 `top`/`bottom`/양쪽 `vertical` 패딩을 얹으면, `ReplaySectionGap` 하나를 고쳐도
     * 그 섹션만 안 움직이는 사고가 난다.
     *
     * ⚠️ **`ReplayHeader`의 `vertical = 8.dp`는 대상 밖이다** — 그건 헤더 자신의 내부 여백
     * (뒤로가기 아이콘과 제목 사이 프레임)이지 섹션 사이 간격이 아니라서, 애초에 여기 찾는
     * 값들(12dp·2dp·4dp)과 겹치지 않는다.
     */
    @Test
    fun sectionsShareTheOneGapConstant() {
        assertTrue(
            "`ReplaySectionGap`이 최상위 `Column`의 `verticalArrangement`에 안 걸려 있다.",
            replay.contains("verticalArrangement = Arrangement.spacedBy(ReplaySectionGap)"),
        )
        // 리터럴과 **토큰 형태** 둘 다 본다 — 간격 토큰(refactor backlog #51) 이후로는 되살아나도 `AppSpacing.Space12`로 온다.
        listOf(
            "vertical = 12.dp", "vertical = 2.dp", "top = 12.dp", "bottom = 4.dp",
            "vertical = AppSpacing.Space12", "vertical = AppSpacing.Space2", "top = AppSpacing.Space12", "bottom = AppSpacing.Space4",
        ).forEach { needle ->
            assertFalse(
                "섹션 하나가 개별 세로 패딩(`$needle`)을 다시 들고 있다 — `ReplaySectionGap` " +
                    "하나로 통일하기로 했다(2026-09-19).",
                replay.contains(needle),
            )
        }
    }

    /**
     * 수순 타이틀(2026-09-19 두 번째 정정): **"17수 / 17"이 아니라 "17 / 17"**, 가운데 정렬.
     * 오른쪽 끝에는 버튼이 아니라 **체크박스**로 "수순 표시"를 켜고 끈다.
     *
     * ⚠️ **`ReplayToggleButton`으로 만든 "수순 번호" 버튼은 없앴다** — 그 자리는 이제 아래
     * 버튼 줄의 분석 버튼 둘(형세 보기·추천 수, 백로그 #218)이 쓴다.
     */
    @Test
    fun theMoveTitleIsShortAndTheToggleIsACheckbox() {
        assertFalse(
            "다시보기 타이틀이 여전히 `moveCountSuffix`를 붙인다 — \"17수 / 17\"이 아니라 " +
                "\"17 / 17\"이어야 한다(2026-09-19 사용자).",
            replay.contains("\$moveNumber\${strings.moveCountSuffix}"),
        )
        assertTrue(
            "타이틀 줄에 `Checkbox(`가 없다 — 수순 표시 토글이 체크박스여야 한다.",
            replay.contains("Checkbox("),
        )
        assertFalse(
            "옛 \"수순 번호\" 버튼(`strings.moveNumbers`)이 아직 남아 있다 — 체크박스로 옮겼다.",
            replay.contains("strings.moveNumbers"),
        )
    }

    /**
     * 「형세 보기」·「추천 수」는 **살아 있는 버튼**이다(백로그 #218 — 2026-09-19의 예비 버튼을 살렸다).
     * 조작부가 분석 버튼 줄을 그리고, 판이 그 결과(추천 수·영역)를 받는다. 둘 중 하나만 이어져도 컴파일은 된다 —
     * 버튼은 눌리는데 판에 아무것도 안 뜨거나, 결과는 있는데 누를 곳이 없다.
     */
    @Test
    fun theAnalysisButtonsAreWiredToTheBoard() {
        assertTrue(
            "다시보기 조작부가 `ReplayAnalysisButtons(`를 그리지 않는다 — 형세 보기·추천 수 버튼이 없다.",
            replay.contains("ReplayAnalysisButtons("),
        )
        listOf("candidateMoves = analysis.candidateMoves", "ownershipEstimate = analysis.ownership").forEach { wiring ->
            assertTrue(
                "판이 `$wiring`를 받지 않는다 — 버튼을 눌러도 판에 결과가 안 뜬다.",
                replay.contains(wiring),
            )
        }
        assertFalse(
            "다시보기에 눌리지 않는 버튼(`onClick = {}`)이 남아 있다 — 예비 버튼은 #218에서 없앴다.",
            replay.contains("onClick = {}"),
        )
        listOf("FeatureId.Eval", "FeatureId.TopMoves").forEach { feature ->
            assertTrue(
                "분석 버튼이 `strings.featureShortName($feature)`를 안 쓴다 — 대국 화면과 같은 이름 표를 써야 한다.",
                analysis.contains("strings.featureShortName($feature)"),
            )
        }
    }

    /**
     * ⚠️ **다시보기는 대국 화면의 1회권 원장을 쓰지 않는다.** 그 원장(`markOneShot`·`paidAtMove`…)은 **대국의 수순 번호**로
     * 세고 셸 전역이다 — 다시보기의 수순 번호를 거기 적으면, 돌아간 대국의 같은 수순에서 표시가 켜지거나 값을 안 내고
     * 통과한다. 다시보기는 재고에서 차감(`spend`)만 하고, 「이 국면에 값을 치렀다」는 제 원장(`ReplayFeatureLedger`)에 적는다.
     */
    @Test
    fun theReplayAnalysisKeepsItsOwnTicketLedger() {
        listOf("markOneShot", "clearOneShot", "isOneShotActive", "isPaidForMove", "paidAtMove", "expireOneShotsAtMove").forEach { name ->
            assertFalse(
                "다시보기 분석이 대국 화면의 1회권 원장(`$name`)을 건드린다 — 수순 번호가 대국 것과 섞인다.",
                analysis.contains(name) || replay.contains(name),
            )
        }
        assertTrue(
            "다시보기 분석이 `ReplayFeatureLedger`를 쓰지 않는다 — 값을 치른 국면을 어디에 적는가.",
            analysis.contains("ReplayFeatureLedger("),
        )
    }

    /**
     * ⚠️ **다시보기가 여는 것은 형세 보기·추천 수 둘뿐이다.** 판 위 착수 평가 색(`FeatureId.MoveReview`)은 여전히 판이
     * 스스로 가른다([theReplayScreenDoesNotReopenThePremiumGate]) — 분석 파일이 그것까지 판정하기 시작하면 같은 권한에
     * 지급 경로가 둘이 된다(함정 14). 그리고 판정은 6계층에 맡긴다: `FeatureAccessPolicy`를 직접 부르지 않고 셸이 내린
     * `LocalPremiumUiState`의 `resolve`를 쓴다(대국 화면과 같은 길).
     */
    @Test
    fun theReplayAnalysisOpensOnlyEvalAndTopMoves() {
        listOf("FeatureId.MoveReview", "FeatureId.Undo", "FeatureId.BoardScan", "FeatureAccessPolicy").forEach { name ->
            assertFalse(
                "다시보기 분석이 `$name`을 본다 — 여는 것은 형세 보기·추천 수 둘뿐이고, 판정은 `premium.resolve`가 한다.",
                analysis.contains(name),
            )
        }
    }

    /**
     * ⚠️ **1회권은 결과가 나온 뒤에 차감한다.** 엔진이 바쁘면 분석은 기다리지 않고 포기하므로(`EngineOperationBusy`),
     * 누르는 순간 차감하면 아무것도 못 보고 한 장이 나간다. 차감(`consumables.spend`)은 정산 함수 한 곳에만 있어야 하고,
     * 누르는 길(`fun tap`)에는 없어야 한다.
     */
    @Test
    fun theTicketIsChargedOnlyWhenTheResultArrives() {
        assertEquals(
            "다시보기 분석에서 `consumables.spend(`를 부르는 곳이 하나가 아니다 — 차감은 정산(`settleTicket`) 한 곳뿐이어야 한다.",
            1,
            Regex("""consumables\.spend\(""").findAll(analysis).count(),
        )
        val tapBody = analysis.substringAfter("fun tap(").substringBefore("val shownEstimate")
        assertFalse(
            "누르는 길(`fun tap`)이 1회권을 차감한다 — 엔진이 바쁘면 못 보고 한 장이 나간다. 결과가 나온 뒤에 정산할 것.",
            tapBody.contains("spend("),
        )
    }

    /**
     * ⚠️ **판에 보여 줄 것이 없으면 차감하지 않는다.** 끝난 국면에서는 엔진의 추천이 통과뿐이라 판에 올릴 후보가 없는데,
     * 다시보기는 바로 그 마지막 수에서 열린다 — 가장 먼저 눌리는 자리에서 아무것도 못 보고 한 장이 나갔다
     * (2026-10-05 에뮬레이터 실측). 정산(`settleTicket`)은 결과를 살펴보는 `conclude` 한 곳에서만 부른다.
     */
    @Test
    fun theTicketIsNotChargedWhenThereIsNothingToShow() {
        assertEquals(
            "`settleTicket(`을 부르는 곳이 하나가 아니다 — 결과가 비었는지 보지 않고 정산하는 길이 생겼다.",
            2, // 정의 하나 + 호출 하나
            Regex("""settleTicket\(""").findAll(analysis).count(),
        )
        val concludeBody = analysis.substringAfter("fun conclude(").substringBefore("LaunchedEffect(")
        listOf("settleTicket(", "isNullOrEmpty()", "hasSomethingToShow()").forEach { piece ->
            assertTrue(
                "`conclude`에 `$piece`가 없다 — 보여 줄 것이 있는지 본 뒤에만 정산해야 한다.",
                concludeBody.contains(piece),
            )
        }
    }

    /**
     * ⚠️ **화면이 `BannerAdView`를 직접 부르면 구독자에게도 광고가 뜬다.** 등재문이
     * *"광고 없이 편하게 쓰고 싶다면 프리미엄 구독"* 이라 적고 있어, 그것은 스토어가 하는 말과
     * 앱이 하는 일을 어긋나게 한다 — 2026-09-16 거부가 가르친 바로 그것이다(함정 51·52).
     */
    @Test
    fun theReplayScreenShowsTheBannerThroughTheSubscriptionGate() {
        assertTrue(
            "다시보기가 `SubscriptionAwareBannerAd`를 부르지 않는다.",
            replay.contains("SubscriptionAwareBannerAd("),
        )
        assertFalse(
            "다시보기가 `BannerAdView`를 직접 부른다 — 구독자에게도 광고가 뜬다. " +
                "`SubscriptionAwareBannerAd`를 쓸 것.",
            Regex("""(?<!Subscription)(?<!AwareBanner)\bBannerAdView\s*\(""").containsMatchIn(replay),
        )
    }

    /**
     * ⚠️ **`isActive`로 바꾸면 광고를 한 번 본 사람에게 한 시간 동안 배너가 사라진다.**
     * `isActive`는 광고 시청으로 얻은 1시간 부여까지 포함하는데, 등재문이 광고를 없애 준다고
     * 약속한 대상은 **구독**뿐이다. 한 글자 차이라 리뷰에서 놓치기 쉬워 그물을 단다.
     */
    @Test
    fun theBannerGateLooksAtTheSubscriptionNotTheAdGrant() {
        assertTrue(
            "배너 게이트가 `isPurchased`를 보지 않는다.",
            banner.contains("LocalPremiumUiState.current.isPurchased"),
        )
        assertFalse(
            "배너 게이트가 `isActive`를 본다 — 광고를 본 사람에게 한 시간 동안 배너가 사라진다. " +
                "광고를 없애 주기로 한 것은 구독(`isPurchased`)뿐이다.",
            banner.contains("LocalPremiumUiState.current.isActive"),
        )
    }

    /**
     * ⚠️ **슬라이더는 2026-09-19에 없앴다** — 사용자: "'수순' 아래의 그래프바를 전격 제거한다."
     * 되살리려는 유혹이 오면(스크럽이 아쉽다는 피드백 등) 이 테스트가 그 결정을 먼저 보여 준다 —
     * 자리를 옮긴 게 아니라 역할 자체를 위 형세 그래프로 넘긴 것이다(바로 아래 테스트).
     */
    @Test
    fun thereIsNoMoveSliderAnymore() {
        assertFalse(
            "다시보기에 `Slider(`가 남아 있다 — 2026-09-19 사용자 요청으로 걷어냈다. " +
                "위치를 훑는 역할은 확장된 형세 그래프와 이동 버튼·실착 칩이 나눠 맡는다.",
            replay.contains("Slider("),
        )
    }

    /**
     * 「현 지점부터 커스텀 새 대국하기」(백로그 #172).
     *
     * ⚠️ **분기는 이어하기와 같은 길을 타야 한다.** 필요한 것(수순이 실린 국면에서 시작 ·
     * 엔진을 그 자리로 동기화 · 좌석 설정 복원 · 세션/매치 제너레이션 · 턴 시계 리셋)은
     * `SavedSessionController.restore`에 **이미 전부** 있다 — `NewGameController`에 두 번째
     * 진입점을 파면 검증된 경로가 둘로 갈리고, 한쪽만 고쳐지는 사고가 난다(함정 14와 같은 모양).
     */
    @Test
    fun theBranchedGameRidesTheSavedSessionRestorePath() {
        assertTrue(
            "셸이 분기 대국을 `ResumeSavedSession`으로 태우지 않는다 — 복원 경로를 재사용할 것(백로그 #172).",
            shell.contains("onStartBranchedGame") && shell.contains("GameUiEvent.ResumeSavedSession"),
        )
        assertFalse(
            "셸이 분기용 새 진입점을 만들었다 — 이어하기 경로 하나로 모을 것.",
            shell.contains("startBranchedGame(") || shell.contains("branchedSnapshot"),
        )
    }

    /**
     * ⚠️ **원본 기록은 읽기 전용이다**(2026-09-19 사용자, 1번). 분기 대국의 결과는 **완전히 새
     * 기록**으로 쌓이고, 원본을 덮어쓰거나 고치는 경로는 만들지 않는다 — 다시보기 쪽 어디에도
     * 저장소의 쓰기 함수가 있어서는 안 된다.
     */
    @Test
    fun branchingNeverWritesBackToTheSourceRecord() {
        listOf("appendCompletedGame", "saveReplay", "deleteReplay", "store.save").forEach { name ->
            listOf("다시보기" to replay, "대국 기록" to history).forEach { (where, source) ->
                assertFalse(
                    "$where 화면이 `$name`을 부른다 — 분기는 원본을 한 글자도 건드리지 않는다(백로그 #172).",
                    source.contains(name),
                )
            }
        }
    }

    /**
     * ⚠️ **저장 슬롯은 한 판뿐이다.** 진행 중인 **다른** 대국이 있는데 분기하면 그것이 조용히
     * 밀려난다 — 홈의 「캐릭터 대국」이 쓰는 것과 **같은 신호·같은 문구**로 먼저 묻는다(구 U-38).
     *
     * ⚠️ 경고 상태는 **대국 기록 화면이 소유한다** — 셸의 상태 훅 예산이 42/42라(함정 3)
     * `var`를 하나만 올려도 `LayeringContractTest`가 깨진다.
     */
    @Test
    fun branchingAsksBeforeItDiscardsAnotherGameInProgress() {
        assertTrue(
            "분기 경고가 홈과 같은 문구(`overwriteWarningTitle`)를 쓰지 않는다.",
            history.contains("strings.overwriteWarningTitle"),
        )
        assertTrue(
            "분기 경고가 `hasResumableSession`으로 갈리지 않는다 — 진행 중인 대국이 조용히 밀려난다.",
            history.contains("hasResumableSession"),
        )
        assertFalse(
            "경고 상태가 셸로 올라왔다 — 훅 예산 42/42(여유 0)를 깬다(함정 3).",
            shell.contains("pendingBranch"),
        )
    }

    /**
     * ⚠️ **요약 + 판 전체의 그래프로 연다 — 누르면 큰 그래프가 열린다**(백로그 #226, 사용자 2026-10-08).
     * 기본은 요약 정보(흑 사석 · 형세·승률 · 백 사석)와 **시작부터 종국까지의 그래프**이고, 누르면 화면의 1/3쯤으로 커지며 좌우로 넘겨 수순을 옮긴다.
     * ⚠️ 처음 구현은 기본을 **요약 바만**으로 뒀다 — 사용자가 폰에서 보고 바로잡았다(*"요약정보 + 기본 그래프 전체 요약"*). 요약 바만 남기지 말 것.
     */
    @Test
    fun theScoreSectionStartsAsTheSummaryPlusTheWholeGameGraphAndOpensTheBigGraphOnTap() {
        assertTrue(
            "큰 그래프가 처음부터 열려 있다 — 기본은 요약과 판 전체의 작은 그래프다(#226).",
            replay.contains("var isScoreExpanded by remember { mutableStateOf(false) }"),
        )
        assertTrue("기본 화면에 판 전체의 그래프(`ReplayScoreOverviewGraph`)가 없다 — 요약 바만 남았다(#226).", replay.contains("ReplayScoreOverviewGraph("))
        assertTrue(
            "판 전체의 그래프가 지금 수순까지만 받는다 — 시작부터 종국까지를 그려야 한다(#226).",
            replay.substringAfter("ReplayScoreOverviewGraph(").substringBefore(")").contains("snapshots = replay.scoreSnapshots"),
        )
        assertTrue("기본 화면에 요약 정보(접힌 `ScoreTimelineGraph`)가 없다(#226).", replay.contains("isExpanded = false,"))
        assertTrue("펼쳤을 때 다시보기 전용의 큰 그래프(`ReplayScoreGraphPanel`)를 그리지 않는다(#226).", replay.contains("ReplayScoreGraphPanel("))
        assertTrue("큰 그래프가 수순을 옮기는 길(`onSeek`)이 이어져 있지 않다 — 넘겨도 판이 따라오지 않는다(#226).", replay.contains("onSeek = onSeek"))
        val graph = source(RepoPaths.uiFile("ReplayScoreGraph.kt").path)
        assertTrue("큰 그래프의 높이가 화면의 1/3이 아니다(#226).", graph.contains("const val ReplayScoreGraphScreenShare: Float = 1f / 3f"))
        assertTrue("큰 그래프가 가로로 넘겨지지 않는다(#226).", graph.contains("horizontalScroll(scrollState)"))
    }

    /**
     * ⚠️ **형세 재측정은 앱이 앞에 있을 때만 돈다** — 뒤에서 앱이 얼어 있는 동안 평가의 마감이 지나면 깨어나자마자 멀쩡한 엔진이
     * 죽는다. 돌아오면 멈춘 데서 잇고, 「다시 재는 중」은 **정말 재는 동안만** 뜬다(전에는 재측정이 죽어도 끝없이 떠 있었다).
     */
    @Test
    fun theScoreRemeasureRunsOnlyInTheForegroundAndTheLabelFollowsTheLoop() {
        val replayLoop = source(RepoPaths.uiFile("ReplayScoreRemeasure.kt").path)
        val afterGameLoop = source(RepoPaths.uiFile("ScoreRecordRemeasureEffect.kt").path)
        listOf("다시보기" to replayLoop, "대국 직후" to afterGameLoop).forEach { (where, effect) ->
            assertTrue("$where 재측정이 `remeasureScoreRecord(`를 부르지 않는다 — 이 계약이 볼 것이 없다.", effect.contains("remeasureScoreRecord("))
            assertFalse(
                "$where 재측정이 앱이 뒤에 있어도 돈다 — `repeatOnLifecycle(Lifecycle.State.STARTED)` 안에서만 재야 한다.",
                effect.substringBefore("lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {").contains("remeasureScoreRecord("),
            )
        }
        assertTrue("다시보기 재측정이 멈춘 데서 잇지 않는다 — 돌아올 때마다 처음 기록부터 다시 잰다.", replayLoop.contains("record = measured"))
        assertTrue(
            "「다시 재는 중」 표시가 재측정 루프를 따라 켜지고 꺼지지 않는다.",
            Regex("""isRemeasuring = true\s+try \{[\s\S]*remeasureScoreRecord\([\s\S]*\} finally \{\s+isRemeasuring = false""")
                .containsMatchIn(replayLoop) && replayLoop.contains("return isRemeasuring"),
        )
    }
}
