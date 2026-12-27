package com.worksoc.goaicoach.application

import com.worksoc.goaicoach.application.analysis.*
import com.worksoc.goaicoach.application.autoai.*
import com.worksoc.goaicoach.application.contract.*
import com.worksoc.goaicoach.application.diagnostic.DiagnosticEventLogPort
import com.worksoc.goaicoach.application.engine.*
import com.worksoc.goaicoach.application.time.currentEpochMillis
import com.worksoc.goaicoach.shared.diagnostic.DiagnosticEvent
import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.domain.analysisFingerprint
import com.worksoc.goaicoach.shared.domain.describe
import com.worksoc.goaicoach.shared.enginecontract.AnalysisFallbackRecord
import com.worksoc.goaicoach.shared.enginecontract.AnalysisLimit
import com.worksoc.goaicoach.shared.enginecontract.AnalysisResult
import com.worksoc.goaicoach.shared.enginecontract.CandidateMove
import com.worksoc.goaicoach.shared.enginecontract.DeadStonesResult
import com.worksoc.goaicoach.shared.enginecontract.EngineCoreApi
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.enginecontract.EngineSearchMode
import com.worksoc.goaicoach.shared.enginecontract.EngineStatus
import com.worksoc.goaicoach.shared.enginecontract.FinalScoreResult
import com.worksoc.goaicoach.shared.enginecontract.MoveResult
import com.worksoc.goaicoach.shared.enginecontract.ScoreEstimate
import com.worksoc.goaicoach.shared.policy.PlayLevelSetting
import com.worksoc.goaicoach.shared.policy.SearchTimeSettings
import com.worksoc.goaicoach.testsupport.RecordingDiagnosticEventLog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class EngineSessionTest {
    @Test
    fun startSessionInitializesEngineWithoutStartingAGame() = runBlocking {
        val engine = RecordingEngineAdapter()
        val session = LocalEngineCoreSessionDelegate(engine)
        val profile = EngineProfile(
            analysisLimit = AnalysisLimit(visits = 32, timeMillis = 500, candidateCount = 8),
        )

        val result = session.startSession(
            profile = profile,
            state = GameState.withHandicap(BoardSize.Nine, Ruleset.Japanese, handicapCount = 5),
        )

        assertEquals(listOf("initialize:32"), engine.calls)
        assertEquals(null, result.scoreSnapshot)
    }

    @Test
    fun syncToGameStateStartsNewGameAndReplaysAllMoves() = runBlocking {
        val engine = RecordingEngineAdapter()
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
            .play(Move.Pass(StoneColor.White))

        engine.syncToGameState(state)

        assertEquals(
            listOf(
                "newGame:9:japanese",
                "play:Black E5",
                "play:White pass",
            ),
            engine.calls,
        )
    }

    /** 기권은 판을 바꾸지 않고, KataGo의 `play`는 `resign`을 거절한다 — 보내지 않는다. */
    @Test
    fun syncToGameStateDoesNotSendAResignation() = runBlocking {
        val engine = RecordingEngineAdapter()
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
            .play(Move.Resign(StoneColor.White))

        engine.syncToGameState(state)

        assertEquals(listOf("newGame:9:japanese", "play:Black E5"), engine.calls)
    }

    @Test
    fun syncToGameStatePreservesHandicapAndWhiteToPlay() = runBlocking {
        val engine = RecordingEngineAdapter()
        val state = GameState.withHandicap(BoardSize.Nine, Ruleset.Japanese, handicapCount = 2)

        engine.syncToGameState(state)

        assertEquals(StoneColor.White, state.nextPlayer)
        assertEquals(2, engine.lastNewGameHandicapCount)
    }

    @Test
    fun startNewEngineGameConfiguresProfileAndReturnsInitialEstimateSnapshot() = runBlocking {
        val engine = RecordingEngineAdapter()
        val session = LocalEngineCoreSessionDelegate(engine)
        val profile = EngineProfile(
            analysisLimit = AnalysisLimit(visits = 32, timeMillis = 500, candidateCount = 8),
        )

        val result = session.startNewGame(profile, BoardSize.Nine, Ruleset.Japanese, handicapCount = 0, komi = 6.5)

        assertEquals(
            listOf(
                "stop",
                "initialize:32",
                "newGame:9:japanese",
                "estimate:1",
            ),
            engine.calls,
        )
        assertEquals("new game", result.message)
        assertEquals(0, result.scoreSnapshot?.moveNumber)
        assertTrue(result.scoreSnapshot?.whiteScoreLead == 1.5)
    }

    @Test
    fun localScoreSnapshotUsesCurrentMoveNumber() {
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))

        val snapshot = localScoreSnapshot(state)

        assertEquals(1, snapshot.moveNumber)
    }

    @Test
    fun runAutoAiTurnConfiguresSyncsSelectsMoveAndEstimatesScore() = runBlocking {
        val engine = RecordingEngineAdapter()
        val session = LocalEngineCoreSessionDelegate(engine)
        val state = GameState.empty()
        val playLevel = PlayLevelSetting()

        val result = session.runAutoAiTurn(
            currentState = state,
            playLevel = playLevel,
            currentProfile = EngineProfile(),
            searchTimeSettings = SearchTimeSettings(),
            searchMode = EngineSearchMode.GtpStatefulFast,
            isolateSearchCache = false,
            analysisProvider = { limit -> engine.analyze(limit) },
        )

        assertEquals(
            listOf(
                "configure:16",
                "newGame:9:japanese",
                "analyze:16",
                "play:Black E5",
                "estimate:1",
            ),
            engine.calls,
        )
        assertEquals(playLevel, result.playLevel)
        assertEquals(1, result.turnOutcome.gameState.moves.size)
        assertEquals("Black E5", result.turnOutcome.lastMoveText)
    }

    @Test
    fun runAutoAiTurnClearsSearchCacheOnlyWhenIsolationIsRequested() = runBlocking {
        val engine = RecordingEngineAdapter()
        val session = LocalEngineCoreSessionDelegate(engine)

        session.runAutoAiTurn(
            currentState = GameState.empty(),
            playLevel = PlayLevelSetting(),
            currentProfile = EngineProfile(),
            searchTimeSettings = SearchTimeSettings(),
            searchMode = EngineSearchMode.GtpStatefulFast,
            isolateSearchCache = true,
            analysisProvider = { limit -> engine.analyze(limit) },
        )

        assertEquals(
            listOf(
                "configure:16",
                "newGame:9:japanese",
                "clearSearchCache",
                "analyze:16",
                "play:Black E5",
                "estimate:1",
            ),
            engine.calls,
        )
    }

    /**
     * T4(refactor backlog #74, 설계 F2) — 분석이 **진짜로 실패**해 `genMove`로 떨어질 때는 먼저 엔진을 다시 맞춘다.
     * GTP 경로의 실패는 프로세스를 내린 뒤라, 맞추지 않은 `genMove`는 판 크기·덤·수순을 모르는 새 프로세스가
     * 빈 판의 수를 낸다. 그래서 `analyze`와 `genMove` 사이에 `configure` + `newGame` + 수순 재생이 끼어야 한다.
     */
    @Test
    fun runAutoAiTurnResyncsTheEngineBeforeFallingBackToGenMoveAfterARealAnalysisFailure() = runBlocking {
        val engine = RecordingEngineAdapter(
            analysisFailure = IllegalStateException("KataGo process input is not initialized"),
        )
        val session = LocalEngineCoreSessionDelegate(engine)
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))

        val result = session.runAutoAiTurn(
            currentState = state,
            playLevel = PlayLevelSetting(),
            currentProfile = EngineProfile(),
            searchTimeSettings = SearchTimeSettings(),
            searchMode = EngineSearchMode.GtpStatefulFast,
            isolateSearchCache = false,
            analysisProvider = { limit -> engine.analyze(limit) },
        )

        assertEquals(
            listOf(
                "configure:16",
                "newGame:9:japanese",
                "play:Black E5",
                "analyze:16",
                // ↓ 폴백 직전의 재동기화 — 이 셋이 없으면 genMove는 엔진이 기억하는(또는 새 프로세스의 빈) 판에 둔다.
                "configure:16",
                "newGame:9:japanese",
                "play:Black E5",
                "genMove:White",
                "estimate:1",
            ),
            engine.calls,
        )
        assertEquals(Move.Pass(StoneColor.White), result.turnOutcome.gameState.moves.last())
    }

    @Test
    fun adapterSessionClientAnalyzesExplicitPositionAfterSyncingState() = runBlocking {
        val engine = RecordingEngineAdapter()
        val client = LocalEngineSessionClient(
            coreApi = engine,
            currentSessionGeneration = { 0L },
            capabilitiesProvider = {
                EngineSessionCapabilities(
                    supportsDeviceBenchmark = true,
                    backend = EngineSessionBackend.LocalEngine,
                )
            },
        )
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))

        client.analyzePosition(
            state = state,
            limit = AnalysisLimit(visits = 32, timeMillis = 1_000, candidateCount = 3),
        )

        assertEquals(
            listOf(
                "newGame:9:japanese",
                "play:Black E5",
                "analyze:32",
            ),
            engine.calls,
        )
        assertEquals(EngineSessionBackend.LocalEngine, client.capabilities.backend)
        assertEquals(true, client.capabilities.supportsDeviceBenchmark)
    }

    /**
     * 시간 초과로 끝난 형세 분석의 진단은 **실제로 기다린 마감**(캡 10초 + 20초)을 적는다 — 캡 자체가 아니다
     * (refactor backlog #17). 예전에는 `timeoutMillis=10000`이 찍혀, 로그만 보면 10초에 끊긴 것처럼 읽혔다.
     */
    @Test
    fun aTimedOutPositionAnalysisLogsTheDeadlineItActuallyWaitedNotTheSearchCap() = runBlocking {
        val timeout = runCatching { withTimeout(1) { awaitCancellation() } }.exceptionOrNull()
        assertTrue(timeout is TimeoutCancellationException)
        val log = RecordingDiagnosticEventLog()
        val client = LocalEngineSessionClient(
            coreApi = RecordingEngineAdapter(analysisFailure = timeout),
            currentSessionGeneration = { 0L },
            diagnosticEventLog = log,
        )
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))

        assertFailsWith<TimeoutCancellationException> {
            client.analyzePosition(
                state = state,
                limit = AnalysisLimit(visits = 32, timeMillis = 10_000, candidateCount = 3),
            )
        }

        val event = log.events.single { event -> event.code == "engine.operation.timeout" }
        assertEquals("position_analysis", event.context["operation"])
        assertEquals("30000", event.context["timeoutMillis"])
    }

    @Test
    fun capabilitiesAreAskedAgainOnEveryReadSoALateAnswerStillArrives() {
        // #101: 클라이언트가 엔진보다 **먼저** 만들어진다. 만들 때 모르던 답(로컬 프로세스가
        // 실제로 떴는가)이 나중에 도착하는데, 그때 클라이언트는 이미 살아 있다.
        var localProcessConfirmed = false
        val client = LocalEngineSessionClient(
            coreApi = RecordingEngineAdapter(),
            currentSessionGeneration = { 0L },
            capabilitiesProvider = {
                EngineSessionCapabilities(supportsDeviceBenchmark = localProcessConfirmed)
            },
        )

        assertEquals(false, client.capabilities.supportsDeviceBenchmark)

        localProcessConfirmed = true

        // ⚠️ 값으로 굳어 있으면 여기가 여전히 false다 — 엔진이 떠도 기기 벤치마크가 **영영** 막힌다
        // (`evaluateEngineBenchmarkGate`는 이 플래그가 false면 Block을 돌려준다).
        assertEquals(true, client.capabilities.supportsDeviceBenchmark)
    }

    @Test
    fun capabilitiesProviderIsNotCalledWhileTheClientIsBeingBuilt() {
        // 생성자에서 한 번이라도 부르면 그 호출은 **부트스트랩이 끝나기 전**에 일어난다 —
        // 아직 존재하지 않는 것을 들여다보는 셈이고, 그 한 번의 답이 그대로 굳는다.
        var calls = 0
        val client = LocalEngineSessionClient(
            coreApi = RecordingEngineAdapter(),
            currentSessionGeneration = { 0L },
            capabilitiesProvider = {
                calls += 1
                EngineSessionCapabilities(supportsDeviceBenchmark = false)
            },
        )

        assertEquals(0, calls)

        assertEquals(false, client.capabilities.supportsDeviceBenchmark)

        assertEquals(1, calls)
    }

    @Test
    fun capabilitiesDefaultToTheUnverifiedAnswerWhenNoProviderIsGiven() {
        val client = LocalEngineSessionClient(coreApi = RecordingEngineAdapter(), currentSessionGeneration = { 0L })

        // "모른다"의 기본값은 **못 한다** 쪽이어야 한다 — 없는 능력을 열어주지 않는다.
        assertEquals(false, client.capabilities.supportsDeviceBenchmark)
        assertEquals(EngineSessionBackend.LocalEngine, client.capabilities.backend)
    }

    /**
     * refactor backlog #18: 이 클라이언트가 만드는 `position_analysis` 요청이 **지금의 세션 세대**를
     * 싣는다. 예전에는 `0L`을 박아 모든 로그가 `g0`이었다 — 무르기로 세대가 넘어가도 그대로였다.
     */
    @Test
    fun positionAnalysisOperationIdFollowsTheCurrentSessionGeneration() = runBlocking {
        var generation = 3L
        var generationReads = 0
        var nowMillis = 0L
        val diagnosticLog = RecordingDiagnosticEventLog()
        val client = LocalEngineSessionClient(
            coreApi = RecordingEngineAdapter(),
            currentSessionGeneration = {
                generationReads += 1
                generation
            },
            diagnosticEventLog = diagnosticLog,
            // 읽을 때마다 1분씩 흐르는 시계 — 분석이 전부 `engine.operation.slow`로 기록돼
            // 요청의 operationId와 세대가 로그에 드러난다.
            clock = EngineClock {
                nowMillis += 60_000L
                nowMillis
            },
        )
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
        val limit = AnalysisLimit(visits = 32, timeMillis = 2_000L, candidateCount = 16)

        // 만들 때 한 번 읽어 담아 두면 그 값으로 굳는다 — 세대는 분석할 때마다 새로 묻는다.
        assertEquals(0, generationReads)

        client.analyzePosition(state = state, limit = limit)
        generation = 4L // 무르기 한 번 — 세션 세대가 넘어간다.
        client.analyzePosition(state = state, limit = limit)

        val slowEvents = diagnosticLog.events.filter { event -> event.code == "engine.operation.slow" }
        assertEquals(listOf("position_analysis", "position_analysis"), slowEvents.map { it.context["operation"] })
        assertEquals(listOf("3", "4"), slowEvents.map { it.context["sessionGeneration"] })
        val operationIds = slowEvents.map { event -> event.context.getValue("operationId") }
        assertTrue(operationIds[0].startsWith("position_analysis:g3:m1:"), operationIds[0])
        assertTrue(operationIds[1].startsWith("position_analysis:g4:m1:"), operationIds[1])
    }

    @Test
    fun adapterSessionClientReusesCompleteJsonPositionAnalysisCache() = runBlocking {
        val engine = RecordingEngineAdapter()
        val cacheStore = InMemoryPositionAnalysisCacheStore()
        val client = LocalEngineSessionClient(
            coreApi = engine,
            currentSessionGeneration = { 0L },
            positionAnalysisCacheStore = cacheStore,
        )
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
        val limit = AnalysisLimit(
            visits = 32,
            timeMillis = 2_000L,
            candidateCount = 16,
            includePolicy = true,
            refinePolicyMoves = 0,
            minVisitsPerCandidate = 0,
            minTimeMillis = null,
        )

        val first = client.analyzePosition(
            state = state,
            limit = limit,
            searchMode = EngineSearchMode.JsonPositionAnalysis,
        )
        val second = client.analyzePosition(
            state = state,
            limit = limit,
            searchMode = EngineSearchMode.JsonPositionAnalysis,
        )

        assertEquals(32, first.rootVisits)
        assertEquals(32, second.rootVisits)
        assertTrue(second.summary.contains("cache hit"))
        assertEquals(
            listOf(
                "newGame:9:japanese",
                "play:Black E5",
                "analyze:32",
            ),
            engine.calls,
        )
    }

    @Test
    fun adapterSessionClientReusesReusablePartialJsonPositionAnalysisCache() = runBlocking {
        val engine = RecordingEngineAdapter(analyzedRootVisits = { 20 })
        val cacheStore = InMemoryPositionAnalysisCacheStore()
        val client = LocalEngineSessionClient(
            coreApi = engine,
            currentSessionGeneration = { 0L },
            positionAnalysisCacheStore = cacheStore,
        )
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
        val limit = AnalysisLimit(
            visits = 32,
            timeMillis = 2_000L,
            candidateCount = 16,
            includePolicy = true,
        )

        val first = client.analyzePosition(
            state = state,
            limit = limit,
            searchMode = EngineSearchMode.JsonPositionAnalysis,
        )
        val second = client.analyzePosition(
            state = state,
            limit = limit,
            searchMode = EngineSearchMode.JsonPositionAnalysis,
        )

        assertEquals(20, first.rootVisits)
        assertEquals(20, second.rootVisits)
        assertTrue(second.summary.contains("partial root=20/32"))
        assertEquals(1, engine.calls.count { call -> call == "analyze:32" })
    }

    @Test
    fun adapterSessionClientStoresButDoesNotReuseDiagnosticOnlyJsonCache() = runBlocking {
        val engine = RecordingEngineAdapter(analyzedRootVisits = { 4 })
        val cacheStore = InMemoryPositionAnalysisCacheStore()
        val client = LocalEngineSessionClient(
            coreApi = engine,
            currentSessionGeneration = { 0L },
            positionAnalysisCacheStore = cacheStore,
        )
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
        val limit = AnalysisLimit(
            visits = 32,
            timeMillis = 2_000L,
            candidateCount = 16,
            includePolicy = true,
        )

        client.analyzePosition(
            state = state,
            limit = limit,
            searchMode = EngineSearchMode.JsonPositionAnalysis,
        )
        client.analyzePosition(
            state = state,
            limit = limit,
            searchMode = EngineSearchMode.JsonPositionAnalysis,
        )

        assertEquals(1, cacheStore.entryCount)
        assertEquals(2, engine.calls.count { call -> call == "analyze:32" })
    }

    @Test
    fun adapterSessionClientRecordsVisitFillWarningWhenRootVisitsAreShort() = runBlocking {
        val engine = RecordingEngineAdapter(analyzedRootVisits = { 12 })
        val diagnosticLog = RecordingDiagnosticEventLog()
        val client = LocalEngineSessionClient(
            coreApi = engine,
            currentSessionGeneration = { 0L },
            diagnosticEventLog = diagnosticLog,
        )
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))

        client.analyzePosition(
            state = state,
            limit = AnalysisLimit(visits = 32, timeMillis = 2_000L, candidateCount = 16),
            searchMode = EngineSearchMode.JsonPositionAnalysis,
        )

        assertEquals(1, diagnosticLog.events.size)
        assertEquals("engine.visit_fill_short", diagnosticLog.events.single().code)
        assertEquals("12", diagnosticLog.events.single().context["rootVisits"])
        assertEquals("32", diagnosticLog.events.single().context["requestedVisits"])
    }

    /**
     * 2계약이 실은 폴백 사실을 3계층이 **진단 이벤트 한 줄로** 바꾼다(refactor backlog #16ⓐ).
     *
     * ⚠️ 이 사건은 지금까지 **완전 무음이었다** — `KataGoProcessEngineAdapter.analyze()`의
     * `runCatching`이 전부 삼키고 조용히 GTP로 내려갔으므로, 매 수마다 일어나고 있어도
     * 앱에도 로그에도 흔적이 없었다.
     */
    @Test
    fun adapterSessionClientRecordsAnalysisFallbackReportedByTheEngine() = runBlocking {
        val engine = RecordingEngineAdapter(
            analysisFallback = AnalysisFallbackRecord(
                fromPath = "json-position-analysis",
                toPath = "gtp-analyze",
                reason = "IOException: analysis process died",
            ),
        )
        val diagnosticLog = RecordingDiagnosticEventLog()
        val client = LocalEngineSessionClient(
            coreApi = engine,
            currentSessionGeneration = { 0L },
            diagnosticEventLog = diagnosticLog,
        )

        client.analyzePosition(
            state = GameState.empty(),
            limit = AnalysisLimit(visits = 32, timeMillis = 2_000L, candidateCount = 16),
            searchMode = EngineSearchMode.JsonPositionAnalysis,
        )

        val event = diagnosticLog.events.single { it.code == "engine.analysis.fallback" }
        assertEquals("json-position-analysis", event.context["from"])
        assertEquals("gtp-analyze", event.context["to"])
        assertEquals("IOException: analysis process died", event.context["reason"])
    }

    @Test
    fun adapterSessionClientDoesNotRecordVisitFillWarningWhenRootVisitsAreComplete() = runBlocking {
        val engine = RecordingEngineAdapter(analyzedRootVisits = { limit -> limit.visits })
        val diagnosticLog = RecordingDiagnosticEventLog()
        val client = LocalEngineSessionClient(
            coreApi = engine,
            currentSessionGeneration = { 0L },
            diagnosticEventLog = diagnosticLog,
        )

        client.analyzePosition(
            state = GameState.empty(),
            limit = AnalysisLimit(visits = 32, timeMillis = 2_000L, candidateCount = 16),
            searchMode = EngineSearchMode.JsonPositionAnalysis,
        )

        assertEquals(emptyList<DiagnosticEvent>(), diagnosticLog.events)
    }

    @Test
    fun adapterSessionClientReusesTrustedJsonPositionAnalysisProvider() = runBlocking {
        val engine = RecordingEngineAdapter()
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
        val limit = AnalysisLimit(
            visits = 32,
            timeMillis = 2_000L,
            candidateCount = 16,
            includePolicy = true,
            refinePolicyMoves = 0,
            minVisitsPerCandidate = 0,
            minTimeMillis = null,
        )
        val key = positionAnalysisCacheKeyFor(
            state = state,
            searchMode = EngineSearchMode.JsonPositionAnalysis,
            limit = limit,
        )
        val trustedEntry = PositionAnalysisCacheEntry(
            key = key,
            result = AnalysisResult(
                status = EngineStatus.ready("trusted"),
                candidates = listOf(
                    CandidateMove(
                        move = Move.Play(StoneColor.White, BoardCoordinate.fromLabel("D4", BoardSize.Nine)),
                        pointLoss = 0.0,
                        engineOrder = 0,
                    ),
                ),
                summary = "trusted cache result",
                rootVisits = 64,
                elapsedMillis = 1_000L,
            ),
            createdAtMillis = currentEpochMillis(),
            requestedRootVisits = 32,
            rootVisits = 64,
            origin = PositionAnalysisCacheOrigin.OperatorTrusted,
        )
        val client = LocalEngineSessionClient(
            coreApi = engine,
            currentSessionGeneration = { 0L },
            trustedPositionAnalysisCacheProviders = listOf(
                InMemoryTrustedPositionAnalysisCacheProvider(listOf(trustedEntry)),
            ),
        )

        val result = client.analyzePosition(
            state = state,
            limit = limit,
            searchMode = EngineSearchMode.JsonPositionAnalysis,
        )

        assertEquals(64, result.rootVisits)
        assertTrue(result.summary.contains("origin=operator-trusted"))
        assertEquals(emptyList<String>(), engine.calls)
    }

    @Test
    fun adapterSessionClientOptimizesCacheWithUncappedExecutionLimitUnderGameplayKey() = runBlocking {
        val engine = RecordingEngineAdapter()
        val cacheStore = InMemoryPositionAnalysisCacheStore()
        val client = LocalEngineSessionClient(
            coreApi = engine,
            currentSessionGeneration = { 0L },
            positionAnalysisCacheStore = cacheStore,
        )
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
        val cacheLimit = AnalysisLimit(
            visits = 32,
            timeMillis = 2_000L,
            candidateCount = 16,
            includePolicy = true,
        )
        val plan = PositionAnalysisCacheOptimizationPlan(
            gameFingerprint = state.analysisFingerprint(),
            finalState = state,
            finalMoveCount = state.moves.size,
            targets = listOf(
                PositionAnalysisCacheOptimizationTarget(
                    state = state,
                    moveNumber = state.moves.size,
                    levelLabel = "초급 7단계",
                    cacheLimit = cacheLimit,
                    executionLimit = cacheLimit.copy(timeMillis = null),
                ),
            ),
        )

        val result = client.optimizePositionAnalysisCache(plan)

        assertEquals(1, result.completeTargets)
        assertEquals(1, cacheStore.entryCount)
        assertEquals(2_000L, cacheStore.entries.single().key.limit.timeMillis)
        assertTrue(engine.calls.contains("analyze:32"))
    }

    @Test
    fun estimateScoreForStateAlwaysSyncsBoardBeforeEstimating() = runBlocking {
        val engine = RecordingEngineAdapter()
        val session = LocalEngineCoreSessionDelegate(engine)
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))

        session.estimateScoreForState(
            state = state,
            profile = EngineProfile(),
        )

        assertEquals(
            listOf(
                "newGame:9:japanese",
                "play:Black E5",
                "estimate:5",
            ),
            engine.calls,
        )
    }

    @Test
    fun syncAfterHumanMoveAppliesAssistantJudgeCapsForPassPassEndgame() = runBlocking {
        val engine = RecordingEngineAdapter()
        val session = LocalEngineCoreSessionDelegate(engine)
        val state = GameState.empty()
            .play(Move.Pass(StoneColor.Black))
            .play(Move.Pass(StoneColor.White))
        val profile = EngineProfile(
            analysisLimit = AnalysisLimit(visits = 32, timeMillis = null, candidateCount = 8),
        )

        val result = session.syncAfterHumanMove(
            afterMove = state,
            profile = profile,
            move = Move.Pass(StoneColor.White),
            previousReviewCandidates = emptyList(),
        )

        assertEquals(
            listOf(
                AssistantJudgeDeadStonesTimeCapMillis,
                AssistantJudgeFinalScoreTimeCapMillis,
            ),
            engine.configuredProfiles.map { profile -> profile.analysisLimit.timeMillis },
        )
        assertEquals(listOf(32, 32), engine.configuredProfiles.map { profile -> profile.analysisLimit.visits })
        assertEquals(AssistantJudgeDeadStonesTimeCapMillis, result.endgame?.timings?.assistantJudgeDeadStonesTimeCapMs)
        assertEquals(AssistantJudgeFinalScoreTimeCapMillis, result.endgame?.timings?.assistantJudgeFinalScoreTimeCapMs)
        assertEquals(AssistantJudgeEndgameTotalTimeCapMillis, result.endgame?.timings?.assistantJudgeTotalTimeCapMs)
        assertEquals(1, engine.scoreFinalCalls)
        assertEquals(null, result.endgame?.engineFinalScoreSkippedReason)
        assertTrue(result.endgame?.toLogDetail(state)?.contains("assistantJudgeDeadStonesTimeCapMs=2000") == true)
        assertTrue(result.endgame?.toLogDetail(state)?.contains("assistantJudgeFinalScoreTimeCapMs=1000") == true)
        assertTrue(result.endgame?.toLogDetail(state)?.contains("assistantJudgeTotalTimeCapMs=3000") == true)
        assertTrue(result.endgame?.toLogDetail(state)?.contains("diagnosticKataGoFinalScore=B+0.5") == true)
    }

    @Test
    fun resolveEndgameForStateAppliesAssistantJudgeCaps() = runBlocking {
        val engine = RecordingEngineAdapter()
        val session = LocalEngineCoreSessionDelegate(engine)
        val state = GameState.empty()
            .play(Move.Pass(StoneColor.Black))
            .play(Move.Pass(StoneColor.White))
        val profile = EngineProfile(
            analysisLimit = AnalysisLimit(visits = 64, timeMillis = null, candidateCount = 8),
        )

        val resolution = session.resolveEndgameForState(
            state = state,
            profile = profile,
            prePassCandidates = emptyList(),
        )

        assertEquals(
            listOf(
                AssistantJudgeDeadStonesTimeCapMillis,
                AssistantJudgeFinalScoreTimeCapMillis,
            ),
            engine.configuredProfiles.map { configured -> configured.analysisLimit.timeMillis },
        )
        assertEquals(listOf(64, 64), engine.configuredProfiles.map { configured -> configured.analysisLimit.visits })
        assertEquals(AssistantJudgeDeadStonesTimeCapMillis, resolution.timings.assistantJudgeDeadStonesTimeCapMs)
        assertEquals(AssistantJudgeFinalScoreTimeCapMillis, resolution.timings.assistantJudgeFinalScoreTimeCapMs)
        assertEquals(AssistantJudgeEndgameTotalTimeCapMillis, resolution.timings.assistantJudgeTotalTimeCapMs)
        assertEquals(1, engine.scoreFinalCalls)
        assertEquals(null, resolution.engineFinalScoreSkippedReason)
        assertTrue(resolution.toLogDetail(state).contains("assistantJudgeDeadStonesTimeCapMs=2000"))
        assertTrue(resolution.toLogDetail(state).contains("assistantJudgeFinalScoreTimeCapMs=1000"))
        assertTrue(resolution.toLogDetail(state).contains("assistantJudgeTotalTimeCapMs=3000"))
    }
}

private class RecordingEngineAdapter(
    private val analyzedRootVisits: (AnalysisLimit) -> Int? = { limit -> limit.visits },
    private val analysisFallback: AnalysisFallbackRecord? = null,
    /** 주면 `analyze`가 호출 기록을 남긴 뒤 이것을 던진다(refactor backlog #74 T4). */
    private val analysisFailure: Throwable? = null,
) : EngineCoreApi {
    val calls = mutableListOf<String>()
    val configuredProfiles = mutableListOf<EngineProfile>()
    var scoreFinalCalls: Int = 0
        private set
    var lastNewGameHandicapCount: Int? = null
        private set

    override suspend fun initialize(profile: EngineProfile): EngineStatus {
        calls += "initialize:${profile.analysisLimit.visits}"
        return EngineStatus.ready("initialized")
    }

    override suspend fun configure(profile: EngineProfile): EngineStatus {
        configuredProfiles += profile
        calls += "configure:${profile.analysisLimit.visits}"
        return EngineStatus.ready("configured")
    }

    override suspend fun newGame(
        boardSize: BoardSize,
        ruleset: Ruleset,
        handicapCount: Int,
        komi: Double,
    ): EngineStatus {
        lastNewGameHandicapCount = handicapCount
        calls += "newGame:${boardSize.value}:${ruleset.katagoName}"
        return EngineStatus.ready("new game")
    }

    override suspend fun syncStaticPosition(state: GameState): EngineStatus {
        calls += "syncStaticPosition:${state.stones.size}"
        return EngineStatus.ready("static position synced")
    }

    override suspend fun playMove(move: Move): EngineStatus {
        calls += "play:${move.describe(BoardSize.Nine)}"
        return EngineStatus.ready("played")
    }

    override suspend fun genMove(player: StoneColor): MoveResult =
        MoveResult(
            status = EngineStatus.ready("generated"),
            move = Move.Pass(player),
            summary = "generated",
        ).also {
            calls += "genMove:${player.label}"
        }

    override suspend fun undoMove(): EngineStatus =
        EngineStatus.ready("undone")

    override suspend fun clearSearchCache(): EngineStatus =
        EngineStatus.ready("cache cleared").also {
            calls += "clearSearchCache"
        }

    override suspend fun analyze(limit: AnalysisLimit): AnalysisResult {
        if (analysisFailure != null) {
            calls += "analyze:${limit.visits}"
            throw analysisFailure
        }
        return analyzeSuccessfully(limit)
    }

    private fun analyzeSuccessfully(limit: AnalysisLimit): AnalysisResult =
        AnalysisResult(
            status = EngineStatus.ready("analyzed"),
            candidates = listOf(
                CandidateMove(
                    move = Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)),
                    pointLoss = 0.0,
                    visits = analyzedRootVisits(limit),
                    engineOrder = 0,
                ),
            ),
            summary = "analyzed",
            rootVisits = analyzedRootVisits(limit),
            elapsedMillis = 10L,
            fallback = analysisFallback,
        ).also {
            calls += "analyze:${limit.visits}"
        }

    override suspend fun estimateScore(limit: AnalysisLimit): ScoreEstimate {
        calls += "estimate:${limit.candidateCount}"
        return ScoreEstimate(
            status = EngineStatus.ready("estimated"),
            whiteScoreLead = 1.5,
            whiteWinRate = 0.55,
            summary = "estimated",
        )
    }

    override suspend fun deadStones(): DeadStonesResult =
        DeadStonesResult(
            status = EngineStatus.ready("dead stones"),
            coordinates = emptyList(),
            summary = "dead stones",
        )

    override suspend fun scoreFinal(): FinalScoreResult {
        scoreFinalCalls += 1
        return FinalScoreResult(
            status = EngineStatus.ready("final"),
            rawScore = "B+0.5",
            summary = "final",
        )
    }

    override suspend fun stop(): EngineStatus =
        EngineStatus.stopped("stopped").also {
            calls += "stop"
        }

    override fun forceReset() {
        calls += "forceReset"
    }
}

private class InMemoryPositionAnalysisCacheStore : PositionAnalysisCacheStore {
    private val entryMap = mutableMapOf<PositionAnalysisCacheKey, PositionAnalysisCacheEntry>()
    val entryCount: Int
        get() = entryMap.size

    val entries: List<PositionAnalysisCacheEntry>
        get() = entryMap.values.toList()

    override fun get(
        key: PositionAnalysisCacheKey,
        nowMillis: Long,
    ): PositionAnalysisCacheEntry? =
        entryMap[key]?.takeIf { entry -> entry.quality.isReusable }

    override fun peek(
        key: PositionAnalysisCacheKey,
        nowMillis: Long,
    ): PositionAnalysisCacheEntry? =
        entryMap[key]

    override fun put(
        entry: PositionAnalysisCacheEntry,
        nowMillis: Long,
    ) {
        val existing = entryMap[entry.key]
        if (shouldReplacePositionAnalysisCacheEntry(existing, entry)) {
            entryMap[entry.key] = entry
        }
    }

    override fun statsText(nowMillis: Long): String =
        "entries=${entryMap.size}"
}

private class InMemoryTrustedPositionAnalysisCacheProvider(
    entries: List<PositionAnalysisCacheEntry>,
) : TrustedPositionAnalysisCacheProvider {
    private val entryMap = entries.associateBy { entry -> entry.key }

    override fun get(
        key: PositionAnalysisCacheKey,
        nowMillis: Long,
    ): PositionAnalysisCacheEntry? =
        entryMap[key]?.takeIf { entry -> entry.quality.isReusable && !entry.isExpired(nowMillis) }

    override fun peek(
        key: PositionAnalysisCacheKey,
        nowMillis: Long,
    ): PositionAnalysisCacheEntry? =
        entryMap[key]?.takeIf { entry -> !entry.isExpired(nowMillis) }

    override fun statsText(nowMillis: Long): String =
        "trustedEntries=${entryMap.size}"
}
