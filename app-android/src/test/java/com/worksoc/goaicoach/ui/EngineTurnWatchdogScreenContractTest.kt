package com.worksoc.goaicoach.ui

import com.worksoc.goaicoach.architecture.RepoPaths
import com.worksoc.goaicoach.architecture.readContractSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 백로그 #109 ⓑ — 화면의 와치독이 **차례가 아니라 시도마다** 다시 걸리는지의 **소스 계약**.
 *
 * 수정은 `GamePlaySection`의 와치독 루프에 산다. 순수 규칙(`EngineTurnWatchdogAttempt`)은 공유 모듈 테스트가, 그 규칙으로
 * 도는 루프는 `EngineStallRecoveryWiringTest`의 복제본(`WatchdogLoop`)이 재지만, **화면 루프 자체**를 읽는 테스트가
 * 없었다 — 화면을 예전의 지역 `var watchdogReported`(차례마다 한 번)로 되돌려도 전부 초록인 채 ⓑ가 돌아온다.
 *
 * 지키는 것: 루프가 틱마다 **살아 있는** 완료 순번으로 시도를 갱신하고(`observe`), 그 **뒤에** 이 시도의 보고 여부를
 * 보며, 경과를 그 시도의 기준에서 잰다. 첫 시도는 지금의 순번으로 걸어 화면에 다시 들어와도 차례 시작부터 잰다.
 */
class EngineTurnWatchdogScreenContractTest {

    private fun code(name: String): String =
        RepoPaths.uiFile(name).readContractSource()
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .lines()
            .filterNot { it.trimStart().startsWith("import ") }
            .joinToString("\n") { it.substringBefore("//") }

    private fun String.between(from: String, to: String): String {
        val start = indexOf(from)
        assertTrue("`$from`를 찾지 못했다 — 계약이 보는 자리가 사라졌다.", start >= 0)
        val end = indexOf(to, start + from.length)
        assertTrue("`$to`를 찾지 못했다 — 계약이 보는 자리가 사라졌다.", end >= 0)
        return substring(start, end)
    }

    private fun String.indexOfOrFail(pattern: Regex, what: String): Int {
        val match = pattern.find(this)
        assertTrue(what, match != null)
        return match!!.range.first
    }

    private val screen by lazy { code("GamePlaySection.kt") }
    private val watchdogEffect by lazy { screen.between("LaunchedEffect(watchdogBaseMillis", "showEngineStuckDialog = true") }

    @Test
    fun theWatchdogLoopReArmsOnEveryAttemptFromTheLiveCompletionSeq() {
        assertFalse(
            "화면에 예전의 `watchdogReported`가 남아 있다 — 차례마다 한 번만 보고하면 실패 뒤 조용한 재시도가 멎어도 " +
                "팝업이 다시 뜨지 않는다(#109 ⓑ).",
            screen.contains("watchdogReported"),
        )
        assertTrue(
            "완료 순번이 `rememberUpdatedState`로 살아 있지 않다 — 효과 안에서 붙잡힌 값은 바뀌지 않아 시도가 다시 걸리지 않는다.",
            Regex("""val\s+liveEngineTurnWaitCompletionSeq\s*=\s*rememberUpdatedState\(\s*screenState\.engine\.engineTurnWaitCompletionSeq\s*\)""")
                .containsMatchIn(screen),
        )

        val loopStart = watchdogEffect.indexOfOrFail(
            Regex("""while\s*\("""),
            "와치독 효과에서 틱 루프(`while`)를 찾지 못했다 — 계약이 보는 자리가 사라졌다.",
        )
        val observe = watchdogEffect.indexOfOrFail(
            Regex(
                """watchdogAttempt\s*=\s*watchdogAttempt\.observe\(\s*nowMillis\s*=\s*now\s*,\s*""" +
                    """completionSeq\s*=\s*liveEngineTurnWaitCompletionSeq\.value\s*\)""",
            ),
            "루프가 틱마다 `watchdogAttempt.observe(…, completionSeq = liveEngineTurnWaitCompletionSeq.value)`로 시도를 " +
                "갱신하지 않는다 — 차례 대기 작업이 끝나도 다시 걸리지 않는다(#109 ⓑ).",
        )
        val reportedGate = watchdogEffect.indexOfOrFail(
            Regex("""if\s*\(\s*!\s*watchdogAttempt\.isReported\s*\)"""),
            "루프가 `watchdogAttempt.isReported`로 이 시도의 보고 여부를 보지 않는다(#109 ⓑ).",
        )
        assertTrue(
            "`observe`가 틱 루프 안에서 보고 여부 검사보다 **앞에** 있어야 한다 — 뒤에 있으면 이미 보고한 시도가 " +
                "다음 시도로 넘어가지 못한다(#109 ⓑ).",
            observe in (loopStart + 1) until reportedGate,
        )

        val gated = watchdogEffect.substring(reportedGate)
        assertTrue(
            "경과를 이 시도의 기준(`watchdogAttempt.elapsedMillis(now)`)에서 재지 않는다 — 차례 시작에서 재면 재시도가 곧바로 한도를 넘긴 것으로 보인다.",
            gated.contains("watchdogAttempt.elapsedMillis(now)"),
        )
        assertFalse(
            "경과를 여전히 `now - watchdogBaseMillis`로 잰다 — 시도가 다시 걸려도 기준이 차례 시작에 묶인다(#109 ⓑ).",
            watchdogEffect.contains("now - watchdogBaseMillis"),
        )
        assertTrue(
            "팝업을 띄운 시도를 `watchdogAttempt.reported()`로 표시하지 않는다 — 한 시도에 팝업이 틱마다 다시 보고된다.",
            Regex("""watchdogAttempt\s*=\s*watchdogAttempt\.reported\(\)""").containsMatchIn(gated),
        )
    }

    @Test
    fun theWatchdogStaysQuietWhileTheTimeoutChoiceIsShowing() {
        assertTrue(
            "선택 대기(상태 B)가 `rememberUpdatedState`로 살아 있지 않다 — 효과 안에서 붙잡힌 값은 바뀌지 않는다.",
            Regex("""val\s+liveAwaitingEngineTimeoutChoice\s*=\s*rememberUpdatedState\(\s*screenState\.isAwaitingEngineTimeoutChoice\s*\)""")
                .containsMatchIn(screen),
        )
        val observe = watchdogEffect.indexOf("watchdogAttempt.observe(")
        val skip = watchdogEffect.indexOfOrFail(
            Regex("""if\s*\(\s*liveAwaitingEngineTimeoutChoice\.value\s*\)\s*continue"""),
            "상태 B에서 와치독이 건너뛰지 않는다 — 도는 작업이 없는데 한 번 더 보고해 진단 로그에 없는 멈춤이 찍힌다(#109 검수).",
        )
        val reportedGate = watchdogEffect.indexOfOrFail(
            Regex("""if\s*\(\s*!\s*watchdogAttempt\.isReported\s*\)"""),
            "루프가 `watchdogAttempt.isReported`로 이 시도의 보고 여부를 보지 않는다(#109 ⓑ).",
        )
        assertTrue(
            "상태 B 건너뛰기는 `observe` 뒤, 보고 검사 앞에 있어야 한다 — 앞이면 선택이 난 뒤 시도가 갱신되지 않고, 뒤면 한 번 더 보고한다.",
            skip in (observe + 1) until reportedGate,
        )
    }

    /**
     * backlog #213 — AI의 기권 제안에 답하는 동안은 도는 엔진 작업이 없다. 와치독이 그 시간을 세면 팝업 앞에서 망설이는 사이
     * 「엔진 응답 지연」이 겹쳐 뜨고, 「계속 두기」를 고른 순간에도 이미 한도를 넘긴 채다 — 틱마다 기준을 밀고 건너뛴다.
     */
    @Test
    fun theWatchdogHoldsItsBaseWhileTheResignationOfferAwaitsAnAnswer() {
        assertTrue(
            "기권 제안 대기가 `rememberUpdatedState`로 살아 있지 않다 — 효과 안에서 붙잡힌 값은 바뀌지 않는다.",
            Regex("""val\s+liveAwaitingAiResignationChoice\s*=\s*rememberUpdatedState\(\s*screenState\.isAwaitingAiResignationChoice\s*\)""")
                .containsMatchIn(screen),
        )
        val observe = watchdogEffect.indexOf("watchdogAttempt.observe(")
        val hold = watchdogEffect.indexOfOrFail(
            Regex(
                """if\s*\(\s*liveAwaitingAiResignationChoice\.value\s*\|\|\s*liveEngineStartingUp\.value\s*\)\s*\{\s*""" +
                    """watchdogAttempt\s*=\s*watchdogAttempt\.heldForTheUsersAnswer\(now\)\s*continue\s*\}""",
            ),
            "기권 제안에 답하는 동안이나 엔진이 켜지는 동안 와치독이 기준을 밀며 건너뛰지 않는다 — 팝업 위에, 또는 켜지는 " +
                "엔진을 두고 「엔진 응답 지연」이 뜬다(#213, #316).",
        )
        val reportedGate = watchdogEffect.indexOfOrFail(
            Regex("""if\s*\(\s*!\s*watchdogAttempt\.isReported\s*\)"""),
            "루프가 `watchdogAttempt.isReported`로 이 시도의 보고 여부를 보지 않는다(#109 ⓑ).",
        )
        assertTrue("기권 제안 건너뛰기는 `observe` 뒤, 보고 검사 앞에 있어야 한다.", hold in (observe + 1) until reportedGate)
    }

    /**
     * backlog #202 — 멈춘 사이(앱이 백그라운드) 끝난 시도를 복귀 때 알아챈다. 효과가 멈춤으로 다시 걸릴 때 그 순간의 완료
     * 순번을 들고, 복귀로 다시 걸릴 때 `resumedAfterPause`로 첫 시도를 고친 **뒤에** 루프에 들어가야 한다. 든 값을 차례
     * 시작 시각으로 키 걸면 시계의 `resume`이 그 시각을 옮겨 복귀 순간 값이 사라진다.
     */
    @Test
    fun theFirstAttemptAfterAPauseAccountsForAnAttemptThatEndedWhilePaused() {
        assertTrue(
            "멈춘 순간의 완료 순번을 키 없는 `remember`로 들지 않는다 — 차례 시작 시각을 키로 걸면 `resume`이 그 값을 지운다.",
            Regex("""var\s+watchdogCompletionSeqAtPause\s+by\s+remember\s*\{\s*mutableStateOf<Int\?>\(null\)\s*\}""")
                .containsMatchIn(screen),
        )
        val loopStart = watchdogEffect.indexOf("while")
        assertTrue("와치독 효과에서 틱 루프(`while`)를 찾지 못했다 — 계약이 보는 자리가 사라졌다.", loopStart >= 0)
        val setup = watchdogEffect.substring(0, loopStart)
        assertTrue(
            "멈춤으로 다시 걸릴 때 그 순간의 순번을 적지 않는다.",
            Regex("""watchdogCompletionSeqAtPause\s*=\s*liveEngineTurnWaitCompletionSeq\.value""").containsMatchIn(setup),
        )
        assertTrue(
            "복귀 때 첫 시도를 `resumedAfterPause`로 고치지 않는다 — 백그라운드에서 취소된 차례를 새로 요청한 탐색이 나가기 전의 " +
                "시간까지 얹어 재여 멀쩡한데 팝업이 뜬다(#202).",
            Regex("""watchdogAttempt\s*=\s*watchdogAttempt\.resumedAfterPause\(\s*watchdogCompletionSeqAtPause\s*,""")
                .containsMatchIn(setup),
        )
    }

    /**
     * backlog #204 — 화면에 있는 채로 프로세스가 멈췄다 풀리면(동결·VM 정지 — 수명 콜백이 없어 대국 시계도 안 멈춘다) 풀린 첫
     * 틱이 멈춘 시간까지 세어 멀쩡한 엔진에 팝업을 띄운다. 루프가 **틱마다** 앞 틱과의 틈을 `resumedAfterProcessPause`로
     * 보고, 그 **뒤에** 이 시도의 보고 여부를 봐야 한다.
     */
    @Test
    fun theLoopReArmsTheAttemptAfterAProcessPauseBetweenTicks() {
        val loopStart = watchdogEffect.indexOfOrFail(
            Regex("""while\s*\("""),
            "와치독 효과에서 틱 루프(`while`)를 찾지 못했다 — 계약이 보는 자리가 사라졌다.",
        )
        assertTrue(
            "루프 앞에서 앞 틱 시각을 들지 않는다.",
            Regex("""var\s+previousTickMillis\s*=\s*(System\.currentTimeMillis|currentEpochMillis)\(\)""").containsMatchIn(watchdogEffect.substring(0, loopStart)),
        )
        val rearm = watchdogEffect.indexOfOrFail(
            Regex(
                """watchdogAttempt\s*=\s*watchdogAttempt\.resumedAfterProcessPause\(\s*previousTickMillis\s*,\s*now\s*,\s*""" +
                    """TurnTimerTickIntervalMillis\s*\)""",
            ),
            "루프가 틱마다 `resumedAfterProcessPause(previousTickMillis, now, …)`로 멈춤을 보지 않는다 — 풀린 첫 틱에 오탐 팝업이 뜬다(#204).",
        )
        val advance = watchdogEffect.indexOfOrFail(
            Regex("""previousTickMillis\s*=\s*now\b"""),
            "루프가 앞 틱 시각을 옮기지 않는다 — 한 번의 멈춤 뒤로 틱마다 다시 걸려 팝업이 영영 안 뜬다.",
        )
        val reportedGate = watchdogEffect.indexOfOrFail(
            Regex("""if\s*\(\s*!\s*watchdogAttempt\.isReported\s*\)"""),
            "루프가 `watchdogAttempt.isReported`로 이 시도의 보고 여부를 보지 않는다.",
        )
        assertTrue(
            "멈춤을 보는 것이 틱 루프 안에서, 앞 틱 시각을 옮기기 전, 보고 여부 검사보다 앞에 있어야 한다.",
            rearm in (loopStart + 1) until advance && advance < reportedGate,
        )
    }

    @Test
    fun theFirstAttemptStartsFromTheTurnBaseAndTheCurrentCompletionSeq() {
        val loopStart = watchdogEffect.indexOf("while")
        assertTrue("와치독 효과에서 틱 루프(`while`)를 찾지 못했다 — 계약이 보는 자리가 사라졌다.", loopStart >= 0)
        val setup = watchdogEffect.substring(0, loopStart)
        assertTrue(
            "첫 시도가 차례 기준 시각과 **지금의** 완료 순번으로 걸리지 않는다 — 다른 값이면 화면에 다시 들어오자마자 " +
                "다시 걸려 차례 시작이 아니라 그 순간부터 잰다.",
            Regex(
                """var\s+watchdogAttempt\s*=\s*EngineTurnWatchdogAttempt\(\s*baseMillis\s*=\s*watchdogBaseMillis\s*,\s*""" +
                    """completionSeq\s*=\s*liveEngineTurnWaitCompletionSeq\.value\s*,?\s*\)""",
            ).containsMatchIn(setup),
        )
    }
}
