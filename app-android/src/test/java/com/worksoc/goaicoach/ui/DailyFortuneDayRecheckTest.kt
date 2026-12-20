package com.worksoc.goaicoach.ui

import com.worksoc.goaicoach.application.attendance.MillisPerUtcDay
import com.worksoc.goaicoach.architecture.RepoPaths
import com.worksoc.goaicoach.architecture.readContractSource
import com.worksoc.goaicoach.ui.home.DayRecheckMillis
import com.worksoc.goaicoach.ui.home.millisUntilDayRecheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 오늘의 운세가 새 날에 「열어보기」로 돌아온다(사용자 2026-12-21 제보: *"오늘의 운세가 갱신되지 않음"*).
 * ① 켜 둔 채로도 — 다음 하루 경계까지 기다리되 한 번에 1분을 넘기지 않는다. ② 다시 들어올 때 — 앞에 올 때마다 먼저 오늘을 다시 읽는다.
 */
class DailyFortuneDayRecheckTest {

    private val today = 20_000L
    private val nextDay = (today + 1) * MillisPerUtcDay

    @Test
    fun waitsAtMostAMinuteSoTheBoundaryIsNotMissedWhileOpen() {
        assertEquals(DayRecheckMillis, millisUntilDayRecheck(today, nextDay - 5 * 60 * 60 * 1000L))
        assertEquals(30_000L, millisUntilDayRecheck(today, nextDay - 30_000L))
        assertEquals("경계를 지났으면 곧 다시 읽는다", 1_000L, millisUntilDayRecheck(today, nextDay + 10_000L))
    }

    @Test
    fun rereadsTheDayEveryTimeTheAppComesToTheFront() {
        val source = RepoPaths.uiFile("DailyFortuneState.kt").readContractSource()
        val body = source.substringAfter("internal fun rememberDailyFortuneState()").substringBefore("\n}\n")
        assertTrue("앞에 올 때(재진입) 오늘을 다시 읽지 않는다.", body.contains("LifecycleResumeEffect(state)"))
        assertTrue("재진입 · 켜 둔 동안의 기다림이 오늘을 다시 읽지 않는다.", body.contains("state.rereadToday()"))
        assertTrue("앞에서 내려가도 기다림이 멈추지 않는다.", body.contains("onPauseOrDispose { watch.cancel() }"))
    }

    /** 날이 바뀌면 운세 줄의 창(전문 · 운 바꾸기)이 닫힌다 — 남은 운 바꾸기 창은 새 날에 광고만 보이고 아무것도 바꾸지 못한다. */
    @Test
    fun openFortuneDialogsCloseWhenTheDayChanges() {
        val header = RepoPaths.uiFile("HomeDailyHeader.kt").readContractSource()
        assertTrue(header.contains("var showWhole by remember(state.today)"))
        assertTrue(header.contains("var showRefresh by remember(state.today)"))
    }
}
