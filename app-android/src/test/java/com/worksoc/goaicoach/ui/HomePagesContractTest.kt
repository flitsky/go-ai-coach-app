package com.worksoc.goaicoach.ui

import com.worksoc.goaicoach.architecture.RepoPaths
import com.worksoc.goaicoach.architecture.readContractSource
import com.worksoc.goaicoach.ui.home.HomePage
import com.worksoc.goaicoach.ui.home.HomePageMemory
import com.worksoc.goaicoach.ui.l10n.StudyBasicsCategories
import com.worksoc.goaicoach.ui.l10n.StudyCategory
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 백로그 #280 — 홈은 세 페이지를 옆으로 넘긴다(사용자 2026-10-22 · 10-23): 내 정보 ‹ **대국** › 실험실.
 * 페이지 배치는 화면 코드라 단위 테스트가 없다 — 사용자가 정한 것을 소스로 못박는다(주석 · import는 걷어내고 본다).
 */
class HomePagesContractTest {

    /** 주석·import를 걷어낸 본문만 본다 — 이름이 주석에 남아 그물이 헐거워지는 것을 막는다(함정 10-2). */
    private fun codeOf(file: File): String =
        file.readContractSource()
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .lines()
            .filterNot { it.trimStart().startsWith("import ") }
            .joinToString("\n") { it.substringBefore("//") }

    private val home = codeOf(RepoPaths.uiFile("GoCoachHomeScreen.kt"))
    private val lab = codeOf(RepoPaths.uiFile("HomeLabPage.kt"))
    private val shell = codeOf(RepoPaths.uiFile("GoCoachApp.kt"))

    /** 선언 순서가 왼쪽부터의 자리다 — 가운데가 대국, 셋째가 실험실(처음에는 「학습 하기」였다). */
    @Test
    fun pagesRunMyInfoPlayLabFromTheLeft() {
        assertEquals(listOf(HomePage.MyInfo, HomePage.Play, HomePage.Lab), HomePage.entries)
    }

    /**
     * ① 켜면 늘 가운데 · 다른 화면에서 돌아오면 떠났던 페이지 — 그 기억은 프로세스 안에만 있고 처음 값이 대국이다.
     * 오래 쉬어 프로세스가 새로 떠 스플래시가 뜨는 경우도 대국이다(사용자 2026-12-21) — 저장되는 `rememberPagerState`를 쓰면
     * 시스템이 저장해 둔 페이지(내 정보 · 실험실)가 되살아난다.
     */
    @Test
    fun theHomeOpensOnThePlayPageAndComesBackWhereItLeft() {
        assertTrue("홈이 기억한 페이지로 열리지 않는다(#280 ①).", home.contains("PagerState(currentPage = HomePageMemory.page.ordinal)"))
        assertFalse("홈 페이지가 저장되는 상태다 — 스플래시 뒤에 내 정보 · 실험실에서 열린다(2026-12-21).", home.contains("rememberPagerState("))
        assertTrue("페이지의 기억이 처음에 대국이 아니다 — 켜면 늘 가운데다(#280 ①).", home.contains("var page: HomePage = HomePage.Play"))
    }

    /** 다른 화면에 갔다 오면 페이지의 보던 자리로 온다(#315, 사용자 2026-12-22) — 페이지가 제 스크롤을 만들면 홈을 떠날 때 함께 사라진다. */
    @Test
    fun thePagesScrollWithTheHomesMemory() {
        assertTrue("홈이 기억한 스크롤을 쓰지 않는다.", home.contains("HomePageMemory.scrolls"))
        listOf("GoCoachHomeScreen.kt", "HomeLabPage.kt", "MyPageScreen.kt").forEach { file ->
            val code = codeOf(RepoPaths.uiFile(file))
            assertTrue("$file 가 받은 스크롤로 구르지 않는다.", code.contains(".verticalScroll(scrollState)"))
            assertFalse("$file 가 제 스크롤을 만든다 — 다른 화면에 갔다 오면 맨 위로 튄다.", code.contains("rememberScrollState("))
        }
    }

    /**
     * 창이 새로 서면 대국에서 연다(사용자 2026-12-21) — 오래 쉬어 시스템이 프로세스는 남긴 채 창만 다시 세우면 기동 화면이 뜨는데,
     * 그때 남은 기억으로 내 정보에서 열렸다(에뮬레이터 「활동 보관 안 함」으로 재현). 두 플랫폼의 창 자리가 모두 부른다.
     */
    @Test
    fun aNewWindowOpensOnThePlayPage() {
        HomePageMemory.page = HomePage.MyInfo
        HomePageMemory.scrolls.values.forEach { it.dispatchRawDelta(100f) }
        assertEquals("앞이 성립하지 않는다 — 스크롤이 움직이지 않았다.", listOf(100, 100, 100), HomePageMemory.scrolls.values.map { it.value })
        HomePageMemory.startNewWindow()
        assertEquals(HomePage.Play, HomePageMemory.page)
        assertEquals("새 창인데 보던 스크롤이 남았다.", listOf(0, 0, 0), HomePageMemory.scrolls.values.map { it.value })
        listOf("MainActivity.kt", "ios/MainViewController.kt").forEach { path ->
            assertTrue("$path 가 새 창에서 홈을 대국으로 돌리지 않는다.", codeOf(RepoPaths.appAndroid(path)).contains("HomePageMemory.startNewWindow()"))
        }
    }

    /**
     * ⑦ 옆 페이지의 뒤로가기는 가운데로 — 가운데에서는 홈이 잡지 않아 앱을 나간다(셸의 뒤로가기는 홈에서 꺼져 있다).
     * #281부터는 예측 뒤로가기다 — 끄는 동안 가운데가 들어오고, 놓으면 가운데로 넘어간다.
     */
    @Test
    fun backFromASidePageGoesToTheMiddle() {
        assertTrue(
            "옆 페이지에서만 뒤로가기를 잡지 않는다(#280 ⑦ · #281).",
            home.contains("PredictiveBackHandler(enabled = pagerState.currentPage != HomePage.Play.ordinal)"),
        )
        assertTrue(
            "뒤로가기를 놓았을 때 가운데로 넘어가지 않는다(#280 ⑦).",
            home.contains("val target = if (committed) HomePage.Play.ordinal else from"),
        )
        assertTrue("셸의 뒤로가기가 홈에서도 켜졌다 — 가운데에서 앱을 나가지 못한다.", shell.contains("currentDestination != ScreenDestination.Home"))
    }

    /** 내 정보는 따로 된 목적지가 아니라 홈의 왼쪽 페이지다 — 옛 목적지가 되살아나면 같은 화면으로 가는 길이 둘이 된다. */
    @Test
    fun myInfoIsAPageNotADestination() {
        assertFalse("셸에 「내 정보」 목적지가 되살아났다(#280).", shell.contains("ScreenDestination.MyPage"))
        assertTrue("셸이 홈에 내 정보 페이지를 넘기지 않는다.", shell.contains("myInfoPage = { scroll -> MyPageScreen(scroll) }"))
    }

    /** 대국 페이지의 첫 카드는 「일반 대국」(옛 「캐릭터 대국」, #286)이다 — 「서 있는 답」(#239), 2026-10-23 사용자가 시안에서 다시 확인했다. */
    @Test
    fun characterMatchIsTheFirstCard() {
        val character = home.indexOf("title = strings.startMatch")
        val rank = home.indexOf("title = rankMeasureTitleFor(strings.language)")
        assertTrue("대국 카드를 찾지 못했다 — 이 계약의 전제가 바뀌었다.", character >= 0 && rank >= 0)
        assertTrue("「승급 대국」이 「일반 대국」보다 위에 있다(서 있는 답 #239).", character < rank)
    }

    /**
     * 학습은 대국 페이지의 메뉴 칸이다(#288 — 처음은 타일) — 「고전 사활」은 곧바로, 나머지 넷은 「바둑 배우기」 목록으로(#280 → #290, 사용자 2026-10-24).
     * 분류는 빠짐없이 한 곳에 선다.
     */
    @Test
    fun everyStudyCategoryHasExactlyOnePlace() {
        assertEquals(
            "「바둑 배우기」 목록의 차례가 정한 것과 다르다(#280 · #290).",
            listOf(StudyCategory.Rules, StudyCategory.Fundamentals, StudyCategory.LifeAndDeath, StudyCategory.YoutubeLessons),
            StudyBasicsCategories,
        )
        assertFalse("「고전 사활」이 「바둑 배우기」 목록에도 있다 — 대국 페이지의 칸이 곧바로 연다.", StudyCategory.ClassicLifeAndDeath in StudyBasicsCategories)
        assertEquals(
            "자리가 없는 분류가 있다 — 새 분류를 열면 「바둑 배우기」 목록이나 대국 페이지의 칸에 자리를 줄 것.",
            StudyCategory.entries.toSet(),
            StudyBasicsCategories.toSet() + StudyCategory.ClassicLifeAndDeath,
        )
        listOf("onGameRecordsClick", "onClassicLifeAndDeathClick", "onBasicsClick").forEach { row ->
            assertTrue("대국 페이지에 `$row` 메뉴 칸이 없다(#280 · #288 · #290).", home.contains("$row),"))
        }
    }

    /** 바둑판 촬영 분석은 실험실 중복 입구를 없애고 대국 페이지 본 메뉴의 전폭 카드 하나로 통합했다(1.8.7, 사용자 2026-11-25). */
    @Test
    fun boardScanLivesProminentlyOnPlayPageOnly() {
        assertTrue("대국 페이지에 바둑판 촬영 분석 배너 카드가 없다(1.8.7).", home.contains("BoardScanFeatureCard("))
        assertFalse("실험실에 바둑판 촬영 분석 중복 메뉴가 남아 있다(1.8.7).", lab.contains("FeatureId.BoardScan"))
    }
}
