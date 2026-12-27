package com.worksoc.goaicoach.application

import com.worksoc.goaicoach.application.analysis.*
import com.worksoc.goaicoach.application.diagnostic.DiagnosticEventLogPort
import com.worksoc.goaicoach.application.endgame.*
import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.enginecontract.AnalysisLimit
import com.worksoc.goaicoach.shared.enginecontract.DeadStonesResult
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.enginecontract.EngineStatus
import com.worksoc.goaicoach.shared.enginecontract.FinalScoreResult
import com.worksoc.goaicoach.shared.enginecontract.ScoreEstimate
import com.worksoc.goaicoach.shared.policy.EndgameScoreSource
import com.worksoc.goaicoach.shared.scoring.chineseHandicapProbeState
import com.worksoc.goaicoach.testsupport.RecordingDiagnosticEventLog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class EndgameResolverTest {
    @Test
    fun resolveAiEndgameRemovesEngineMarkedDeadStonesAndBuildsLog() = runBlocking {
        val deadWhite = BoardCoordinate.fromLabel("D4", BoardSize.Nine)
        val state = GameState.empty(ruleset = Ruleset.Japanese)
            .copy(
                stones = mapOf(
                    deadWhite to StoneColor.White,
                    BoardCoordinate.fromLabel("C4", BoardSize.Nine) to StoneColor.Black,
                ),
                moves = listOf(
                    Move.Pass(StoneColor.Black),
                    Move.Pass(StoneColor.White),
                ),
            )
        val engine = FakeEndgameJudgeGateway(deadStones = listOf(deadWhite))

        val resolution = resolveAiEndgame(
            judgeGateway = engine,
            originalState = state,
            estimateLimit = AnalysisLimit(visits = 16, timeMillis = 250, candidateCount = 8),
        )

        assertEquals(1, resolution.cleanup.removedCount)
        assertNull(resolution.cleanup.state.stoneAt(deadWhite))
        assertEquals(1, resolution.cleanup.state.capturedByBlack)
        assertEquals(0, resolution.cleanup.state.capturedByWhite)
        assertTrue(resolution.toCandidateText().contains("Removed 1"))
        assertTrue(resolution.toEngineMessage().contains("Dead-stone cleanup removed 1"))
        assertTrue(resolution.toLogDetail(state).contains("removedStones=D4=White"))
        assertTrue(resolution.toLogDetail(state).contains("timingSummary="))
        assertTrue(resolution.toLogDetail(state).contains("deadStonesMs="))
        assertTrue(resolution.toLogDetail(state).contains("diagnosticFinalScoreMs="))
        assertTrue(resolution.timings.resolverTotalMs >= 0L)
    }

    @Test
    fun resolveAiEndgameLogsDiagnosticEventOnScoreDisagreement() = runBlocking {
        val state = GameState.empty(ruleset = Ruleset.Japanese)
            .copy(
                stones = mapOf(
                    BoardCoordinate.fromLabel("C4", BoardSize.Nine) to StoneColor.Black,
                ),
                moves = listOf(
                    Move.Pass(StoneColor.Black),
                    Move.Pass(StoneColor.White),
                ),
            )
        val log = RecordingDiagnosticEventLog()
        val engine = FakeEndgameJudgeGateway(finalScoreRaw = "W+100.5")

        val resolution = resolveAiEndgame(
            judgeGateway = engine,
            originalState = state,
            estimateLimit = AnalysisLimit(visits = 16, timeMillis = 250, candidateCount = 8),
            diagnosticEventLog = log,
        )

        val localRaw = resolution.localFinalScore.rawScore
        val engineRaw = resolution.engineFinalScore?.rawScore
        assertTrue(localRaw != engineRaw)

        assertEquals(1, log.events.size)
        val event = log.events.first()
        assertEquals("score.final_disagreement", event.code)
        assertEquals("W+100.5", event.context["engineFinalScore"])
        assertEquals(localRaw, event.context["localScore"])
    }

    /**
     * ⭐ **#89 재현 국면에서 `score.final_disagreement`가 더는 나지 않는다.**
     *
     * 면적계가 접바둑(9x9 2점, 덤 6.5)을 두 번 통과로 끝내면 KataGo `final_score`는 W+1.5인데
     * (조사 실측, `chinese`의 `whiteHandicapBonus:"N"`), 고치기 전 로컬 계가는 보정 2점을 빠뜨려
     * B+0.5였다 — 결과는 로컬이 정하므로 **승자가 뒤집혔고**, 이런 판마다 Critical 진단 이벤트가 났다.
     * 엔진 쪽 가짜 값은 조사가 잰 그대로다(`final_score` W+1.5, raw NN `whiteLead` +2.206).
     */
    @Test
    fun resolveAiEndgameAgreesWithKataGoFinalScoreOnAChineseHandicapGame() = runBlocking {
        val state = chineseHandicapProbeState(Ruleset.Chinese, komi = 6.5)
        val log = RecordingDiagnosticEventLog()
        val engine = FakeEndgameJudgeGateway(finalScoreRaw = "W+1.5", finalScoreMargin = 1.5, estimateWhiteLead = 2.206)

        val resolution = resolveAiEndgame(
            judgeGateway = engine,
            originalState = state,
            estimateLimit = AnalysisLimit(visits = 16, timeMillis = 250, candidateCount = 8),
            diagnosticEventLog = log,
        )

        assertEquals("W+1.5", resolution.localFinalScore.rawScore)
        assertEquals(2.0, resolution.localFinalScore.whiteHandicapBonus)
        assertEquals(EndgameScoreSource.CleanedLocalArea, resolution.scoreSource)
        assertEquals("W+1.5", resolution.finalScore.rawScore)
        assertEquals(StoneColor.White, resolution.finalScore.winner)
        assertEquals(emptyList(), log.events.map { it.code }, "로컬 계가와 KataGo final_score가 같으면 진단 이벤트가 없어야 한다(#89).")
    }
}

/** 계가가 도는 동안 엔진이 실패해도 결과는 나온다 — 어디서 실패하든(refactor: 엔진 층 재정립, 2026-12-27). */
class EndgameResolverJudgeFailureTest {
    private val state = GameState.empty(ruleset = Ruleset.Japanese)
        .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("C4", BoardSize.Nine)))
        .play(Move.Pass(StoneColor.White))
        .play(Move.Pass(StoneColor.Black))

    private fun resolve(engine: FakeEndgameJudgeGateway) = runBlocking {
        resolveAiEndgame(
            judgeGateway = engine,
            originalState = state,
            estimateLimit = AnalysisLimit(visits = 16),
            assistantJudgeDeadStonesProfile = EngineProfile(),
            assistantJudgeFinalScoreProfile = EngineProfile(),
        )
    }

    /** 판조차 못 놓으면(한 번 더 해 봐도) 엔진이 없는 것이다 — 더 묻지 않고 로컬 계가로 끝낸다. */
    @Test
    fun anEngineThatCannotEvenTakeTheBoardIsNotAskedAgain() {
        val engine = FakeEndgameJudgeGateway(failing = setOf("placeBoard"))

        val resolution = resolve(engine)

        assertEquals(listOf("placeBoard", "placeBoard"), engine.calls)
        assertEquals(resolution.localFinalScore, resolution.finalScore)
    }

    /** 「엔진 다시 시작하기」 — 멀쩡한 새 엔진이 곧 뜬다. 판을 다시 놓고 같은 것을 한 번 더 묻는다. */
    @Test
    fun aQuestionCutByAnEngineRestartIsAskedAgainOnAFreshBoard() {
        val engine = FakeEndgameJudgeGateway(failingOnce = mutableSetOf("placeBoard", "deadStones"))

        val resolution = resolve(engine)

        assertEquals(
            listOf("placeBoard", "placeBoard", "configure", "deadStones", "placeBoard", "configure", "deadStones", "estimateScore"),
            engine.calls,
        )
        assertEquals(null, resolution.deadStonesError)
    }

    /**
     * 사석을 묻다 시간이 다 됐다 — 다시 묻지 않되, 시간 초과는 엔진을 내리므로 형세를 묻기 전에 판을 다시 놓는다.
     * 예전에는 새로 뜬 엔진의 **빈 판** 형세가 최종 점수로 뽑힐 수 있었다. 진단용 `final_score`는 묻지 않는다.
     */
    @Test
    fun aTimedOutQuestionIsNotAskedAgainAndTheNextOneGetsAFreshBoard() {
        val engine = FakeEndgameJudgeGateway(timingOut = setOf("deadStones"))

        val resolution = resolve(engine)

        assertEquals(listOf("placeBoard", "configure", "deadStones", "placeBoard", "estimateScore"), engine.calls)
        assertEquals(-5.0, resolution.engineScoreEstimate?.whiteScoreLead)
        assertEquals("skipped-after-judge-failure", resolution.engineFinalScoreSkippedReason)
    }

    /** 프로필을 거는 명령(`configure`)의 실패도 마찬가지다 — 예전에는 결과 없이 판이 끝났다. */
    @Test
    fun aFailedConfigureStillEndsInAScore() {
        val resolution = resolve(FakeEndgameJudgeGateway(failing = setOf("configure")))

        assertEquals("configure failed", resolution.deadStonesError)
        assertEquals(-5.0, resolution.engineScoreEstimate?.whiteScoreLead)
    }
}

private class FakeEndgameJudgeGateway(
    private val deadStones: List<BoardCoordinate> = emptyList(),
    private val finalScoreRaw: String = "B+5.5",
    private val finalScoreMargin: Double = 5.5,
    private val estimateWhiteLead: Double = -5.0,
    /** 이 이름의 호출은 늘 실패한다 · 처음 한 번만 실패한다 · 시간이 다 된다. */
    private val failing: Set<String> = emptySet(),
    private val failingOnce: MutableSet<String> = mutableSetOf(),
    private val timingOut: Set<String> = emptySet(),
) : EndgameJudgeGateway {
    val calls = mutableListOf<String>()

    private suspend fun <T> answer(call: String, value: () -> T): T {
        calls += call
        check(call !in failing && !failingOnce.remove(call)) { "$call failed" }
        if (call in timingOut) withTimeout(1L) { awaitCancellation() }
        return value()
    }

    override suspend fun placeBoard(state: GameState) = answer("placeBoard") { }

    override suspend fun configure(profile: EngineProfile): EngineStatus =
        answer("configure") { EngineStatus.ready("configured") }

    override suspend fun estimateScore(limit: AnalysisLimit): ScoreEstimate = answer("estimateScore") {
        ScoreEstimate(
            status = EngineStatus.ready("estimated"),
            whiteScoreLead = estimateWhiteLead,
            whiteWinRate = 0.1,
            summary = "fake estimate",
        )
    }

    override suspend fun deadStones(): DeadStonesResult = answer("deadStones") {
        DeadStonesResult(
            status = EngineStatus.ready("dead stones"),
            coordinates = deadStones,
            summary = "fake dead stones",
        )
    }

    override suspend fun scoreFinal(): FinalScoreResult = answer("scoreFinal") {
        FinalScoreResult(
            status = EngineStatus.ready("final"),
            rawScore = finalScoreRaw,
            winner = if (finalScoreRaw.startsWith("B")) StoneColor.Black else StoneColor.White,
            margin = finalScoreMargin,
            summary = "fake final",
        )
    }
}
