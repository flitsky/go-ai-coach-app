package com.worksoc.goaicoach.application

import com.worksoc.goaicoach.application.engine.LocalEngineSessionClient
import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.enginecontract.AnalysisLimit
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking

/**
 * **판을 읽는 오퍼레이션은 언제나 제 판부터 세운다**(`LocalEngineCoreSessionDelegate`). 엔진은 하나라, 대국 밖의 화면(다시보기·
 * 바둑판 사진)이 다른 국면을 분석하면 대국 엔진의 판이 그 국면으로 바뀐다(backlog #218) — 앞 오퍼레이션이 판을 어디에 두고
 * 갔든 형세 보기는 제 국면을 답해야 한다.
 */
class LocalEngineSessionClientBorrowedBoardTest {
    private val engine = ParkingCoreApi()
    private val client = LocalEngineSessionClient(coreApi = engine, currentSessionGeneration = { 0L })

    /** 다시보기가 다른 국면의 추천 수를 본 뒤 — 대국의 형세 보기는 판부터 맞춘다. 예전: 빌려 간 국면의 형세를 답했다. */
    @Test
    fun aScoreEstimateResyncsAfterAnAnalysisLeftTheBoardAtAnotherPosition() = runBlocking {
        client.syncAndEstimateGraphScore(LiveGame, Profile)
        client.analyzePosition(ReplayedPosition, SmallLimit)
        val before = engine.calls.size

        client.estimateScoreForState(LiveGame, Profile)

        assertEquals(LiveGameResync, engine.calls.drop(before))
    }

    /**
     * 대국 안에서도 같다 — 바로 앞에서 같은 국면을 맞췄어도 다시 맞춘다. 그사이 엔진이 다시 떴으면(「엔진 다시 시작하기」·시간 초과·
     * OS가 죽임) 판은 비어 있고, 3계층은 그것을 알 길이 없다.
     */
    @Test
    fun aScoreEstimateResyncsEvenRightAfterTheGameSetTheBoard() = runBlocking {
        client.syncAfterHumanMove(LiveGame, Profile, LiveGame.moves.last(), previousReviewCandidates = emptyList())
        val before = engine.calls.size

        client.estimateScoreForState(LiveGame, Profile)

        assertEquals(LiveGameResync, engine.calls.drop(before))
    }

    /**
     * 수순을 다시 두다 **끊긴** 분석(다시보기에서 수순을 넘기면 앞선 분석을 취소한다) — 판은 어느 국면도 아니다.
     * 끊긴 분석이 향하던 바로 그 국면을 물어도 맞춘다.
     */
    @Test
    fun anAnalysisCancelledWhileReplayingMovesLeavesTheBoardUnknown() = runBlocking {
        engine.parkAt("play Black E5")
        val interrupted = async { client.analyzePosition(LiveGame, SmallLimit) }
        engine.awaitParked()
        interrupted.cancel()
        interrupted.join()
        val before = engine.calls.size

        client.estimateScoreForState(LiveGame, Profile)

        assertEquals(LiveGameResync, engine.calls.drop(before))
    }

    /**
     * 엔진을 **띄우기 전에** 판 크기를 알린다(백로그 #215) — 새 대국은 프로세스를 새로 띄우는데, 모르고 띄우면 19줄로 떠서
     * 13줄 판의 첫 `boardsize`에 약 1.2초를 더 쓴다(S23). 알림이 `initialize` 뒤로 가면 이미 뜬 뒤라 소용이 없다.
     */
    @Test
    fun aNewGameTellsTheEngineItsBoardSizeBeforeStartingIt() = runBlocking {
        client.startNewGame(Profile, BoardSize.Thirteen, Ruleset.Japanese, 0, 6.5)

        assertEquals(listOf(13 to 1), engine.boardSizeHints, "the hint must come after `stop` and before `initialize`")
        assertEquals(listOf("stop", "initialize"), engine.calls.take(2))
    }

    @Test
    fun startingTheSessionTellsTheEngineTheBoardSizeFirst() = runBlocking {
        client.startSession(Profile, LiveGame)

        assertEquals(listOf(LiveGame.boardSize.value to 0), engine.boardSizeHints)
    }

    private companion object {
        val Profile = EngineProfile()
        val SmallLimit = AnalysisLimit(visits = 16, timeMillis = 500L, candidateCount = 3)

        /** 대국 화면에 떠 있는 판. */
        val LiveGame: GameState = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
            .play(Move.Play(StoneColor.White, BoardCoordinate.fromLabel("C3", BoardSize.Nine)))

        /** 다시보기에서 들여다본 다른 국면. */
        val ReplayedPosition: GameState = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("D4", BoardSize.Nine)))

        val LiveGameResync = listOf("newGame", "play Black E5", "play White C3", "estimate")
    }
}
