package com.worksoc.goaicoach.ui

import com.worksoc.goaicoach.architecture.RepoPaths
import com.worksoc.goaicoach.architecture.readContractSource
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 목록에서 하나를 열었다 돌아오면 **떠난 자리 그대로**여야 한다(백로그 #315, 사용자 2026-12-22).
 *
 * 하위 화면은 목록 화면의 상태다 — 열려 있으면 그것을 그리고 `return`한다(함정 3). 그동안 목록은 컴포지션을 떠나므로
 * 스크롤 상태를 그 `return` **아래에서** 만들면 함께 사라져 맨 위로 튄다. 컴파일도 되고 화면도 떠서 소스 계약으로 든다.
 */
class ListScrollKeptContractTest {

    @Test
    fun listsKeepTheirScrollAboveTheEarlyReturn() {
        assertEquals(
            "하위 화면을 그리고 `return`한 뒤에 스크롤 상태를 만든다 — 돌아오면 목록이 맨 위로 튄다. " +
                "그 `return`보다 위에서 만들어 넘긴다(선례 `GameRecordsScreen`의 `listState`).",
            emptyList<String>(),
            RepoPaths.uiSourceFiles().flatMap { file ->
                scrollStatesBelowEarlyReturn(file.readContractSource()).map { line -> "${file.name}:$line" }
            },
        )
    }

    /** 그물이 헛돌지 않는지 — 고치기 전의 두 모양은 걸리고, 고친 모양은 지나간다(함정 24). */
    @Test
    fun theNetCatchesBothOldShapes() {
        fun screen(above: String, list: String) = """
            |internal fun Screen() {
            |$above
            |    opened?.let { item ->
            |        Detail(item)
            |        return
            |    }
            |    $list
            |}
        """.trimMargin()
        assertEquals(listOf(7), scrollStatesBelowEarlyReturn(screen("", "LazyColumn(modifier = Modifier) {")))
        assertEquals(listOf(7), scrollStatesBelowEarlyReturn(screen("", "Column(Modifier.verticalScroll(rememberScrollState())) {")))
        assertEquals(
            emptyList<Int>(),
            scrollStatesBelowEarlyReturn(screen("    val list = rememberLazyListState()", "LazyColumn(state = list) {")),
        )
    }

    /** 함수 맨 바깥 블록의 `return`(하위 화면으로 갈아 끼운 자리) 뒤에서 스크롤 상태를 새로 만드는 줄 번호(1부터). */
    private fun scrollStatesBelowEarlyReturn(source: String): List<Int> {
        val lines = source.lines()
        var swapped = false
        return lines.indices.filter { index ->
            val line = lines[index]
            if (line == "}") swapped = false
            if (line == "        return" && lines.getOrNull(index + 1) == "    }") swapped = true
            swapped && (ScrollState.containsMatchIn(line) || (LazyList.containsMatchIn(line) && "state =" !in lines.drop(index).take(3).joinToString()))
        }.map { it + 1 }
    }

    private companion object {
        val ScrollState = Regex("""\bremember(Scroll|LazyList|LazyGrid)State\(""")
        val LazyList = Regex("""\bLazy(Column|Row|VerticalGrid)\(""")
    }
}
