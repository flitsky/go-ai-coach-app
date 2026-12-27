package com.worksoc.goaicoach.application

import com.worksoc.goaicoach.application.analysis.*
import com.worksoc.goaicoach.application.autoai.*
import com.worksoc.goaicoach.application.contract.*
import com.worksoc.goaicoach.application.endgame.*
import com.worksoc.goaicoach.application.engine.*
import com.worksoc.goaicoach.application.engine.operation.*
import com.worksoc.goaicoach.application.rankmeasure.rankMeasurePlayerSetup
import com.worksoc.goaicoach.application.savedgame.*
import com.worksoc.goaicoach.application.session.*
import com.worksoc.goaicoach.application.topmoves.*
import com.worksoc.goaicoach.match.AutoPlayDelaySetting
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.match.SeatController
import com.worksoc.goaicoach.match.SidePlayerSetup
import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.enginecontract.AnalysisLimit
import com.worksoc.goaicoach.shared.enginecontract.AnalysisPreset
import com.worksoc.goaicoach.shared.enginecontract.AnalysisResult
import com.worksoc.goaicoach.shared.enginecontract.CandidateMove
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.enginecontract.EngineSearchMode
import com.worksoc.goaicoach.shared.enginecontract.EngineStatus
import com.worksoc.goaicoach.shared.enginecontract.ScoreEstimate
import com.worksoc.goaicoach.shared.policy.EngineOperationResultGuard
import com.worksoc.goaicoach.shared.policy.KgsRank
import com.worksoc.goaicoach.shared.policy.MoveAnalysisSnapshot
import com.worksoc.goaicoach.shared.policy.PlayLevelSetting
import com.worksoc.goaicoach.shared.policy.SearchTimeSettings
import com.worksoc.goaicoach.testsupport.FakeEngineSessionClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class TopMovesApplicationTest {
    /**
     * T6(refactor backlog #15) — 추천 수 분석이 엔진이 다른 오퍼레이션을 하고 있어 포기하면([EngineOperationBusy]) 실패로
     * 보이지 않고 **기존 "잠시 뒤" 흐름으로 미룬다**: 실패 표시가 없고, 실행 때 걸어 둔 분석 키를 풀고(안 풀면 다시 건 자동
     * 요청이 "같은 키"로 건너뛰어진다), 엔진이 한가해지면 같은 국면을 다시 걸어 이번에는 결과를 싣는다.
     */
    @Test
    fun topMovesThatGiveUpBecauseTheEngineIsBusyAreDeferredAndRunAgainOnceIdle() {
        val state = GameState.empty()
        var controllerState = topMoveControllerState(state = state)
        var engineGivesUp = true
        val client = object : FakeEngineSessionClient() {
            override suspend fun analyzePosition(
                state: GameState,
                limit: AnalysisLimit,
                searchMode: EngineSearchMode,
            ): AnalysisResult {
                if (engineGivesUp) throw EngineOperationBusy("analyzePosition")
                return AnalysisResult(
                    status = EngineStatus.ready("analysis complete"),
                    candidates = listOf(CandidateMove(move = Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)), pointLoss = 0.0)),
                    summary = "raw",
                )
            }
        }
        val launched = mutableListOf<EngineOperationKind>()
        var failureDisplay: TopMoveAnalysisFailureDisplayPlan? = null
        var appliedUpdate: TopMoveAnalysisUpdate? = null
        val deferral = TopMoveAnalysisDeferral()
        val controller = TopMovesController(
            engineClient = client,
            currentControllerState = { controllerState },
            isGameEnded = { false },
            isEngineReady = { true },
            isEngineBusy = { false },
            isEngineOperationInFlight = { false },
            shouldShowResumePrompt = { false },
            currentPlayerSetup = { PlayerSetup() },
            showMoveReviewEnabled = { false },
            pendingPostUndoEngineSync = { false },
            analysisCacheEnabled = { false },
            cachedResultFor = { null },
            currentGameState = { state },
            currentAnalysisKey = { controllerState.core.analysisState.lastAnalysisKey },
            currentSessionGeneration = { 0L },
            launchEngineOperation = { operation, block ->
                launched += operation.kind
                runBlocking { block() }
            },
            applyLaunchUpdate = { update -> controllerState = controllerState.withCore(controllerState.core.copy(analysisState = update.analysisState)) },
            applyTopMoveAnalysisUpdate = { update, _ -> appliedUpdate = update },
            putUndoRestoreCache = { _, _ -> },
            putAnalysisCache = { _, _ -> },
            applyFailureDisplay = { failureDisplay = it },
            appendEngineOperationDiscardLog = { discard -> error("the position did not change — nothing to discard: $discard") },
            applyShowTopMovesStateUpdate = { update -> error("not used: $update") },
            deferredAutomaticAnalysis = deferral,
        )

        controller.requestAnalysis(state, automatic = true)

        assertEquals(listOf(EngineOperationKind.TopMoves), launched)
        assertNull(failureDisplay, "giving up is not a failure — no failure text, the last analysis stays")
        assertNull(controllerState.core.analysisState.lastAnalysisKey, "the key set at launch must be released")
        assertNull(appliedUpdate)

        engineGivesUp = false
        assertTrue(controller.resumeDeferredAnalysisIfIdle(), "the deferred position must be picked up once the engine is idle")

        assertEquals(listOf(EngineOperationKind.TopMoves, EngineOperationKind.TopMoves), launched)
        assertEquals(1, appliedUpdate?.candidateMoves?.size, "the second run brings the analysis")
        assertNull(failureDisplay)
    }

    /**
     * T6b(refactor backlog #15) — 엔진의 오퍼레이션 락이 쥐여 있으면(5계층 장부는 모르는 낡은 작업이라도) 자동 추천 수는
     * **띄우지 않고** 곧바로 미룬다. 띄웠다가 포기하면 busy가 켜졌다 꺼지며 트리거 효과가 다시 돌아, 락이 풀릴 때까지
     * 요청과 포기가 되풀이될 수 있다. 락이 풀려야 다시 건다.
     */
    @Test
    fun automaticTopMovesAreDeferredWithoutLaunchingWhileTheEngineOperationLockIsHeld() {
        val state = GameState.empty()
        var controllerState = topMoveControllerState(state = state)
        var operationInFlight = true
        val launched = mutableListOf<EngineOperationKind>()
        val controller = TopMovesController(
            engineClient = FakeTopMoveEngineSessionClient(
                result = AnalysisResult(status = EngineStatus.ready("analysis complete"), candidates = emptyList(), summary = "raw"),
            ),
            currentControllerState = { controllerState },
            isGameEnded = { false },
            isEngineReady = { true },
            isEngineBusy = { false },
            isEngineOperationInFlight = { operationInFlight },
            shouldShowResumePrompt = { false },
            currentPlayerSetup = { PlayerSetup() },
            showMoveReviewEnabled = { false },
            pendingPostUndoEngineSync = { false },
            analysisCacheEnabled = { false },
            cachedResultFor = { null },
            currentGameState = { state },
            currentAnalysisKey = { controllerState.core.analysisState.lastAnalysisKey },
            currentSessionGeneration = { 0L },
            launchEngineOperation = { operation, block ->
                launched += operation.kind
                runBlocking { block() }
            },
            applyLaunchUpdate = { update -> controllerState = controllerState.withCore(controllerState.core.copy(analysisState = update.analysisState)) },
            applyTopMoveAnalysisUpdate = { _, _ -> },
            putUndoRestoreCache = { _, _ -> },
            putAnalysisCache = { _, _ -> },
            applyFailureDisplay = { failure -> error("not a failure: $failure") },
            appendEngineOperationDiscardLog = { discard -> error("nothing to discard: $discard") },
            applyShowTopMovesStateUpdate = { update -> error("not used: $update") },
            deferredAutomaticAnalysis = TopMoveAnalysisDeferral(),
        )

        controller.requestAnalysis(state, automatic = true)
        val resumedWhileHeld = controller.resumeDeferredAnalysisIfIdle()

        assertEquals(emptyList<EngineOperationKind>(), launched, "a request that would only give up must not be launched")
        assertFalse(resumedWhileHeld, "the deferred request waits until the lock is released")
        operationInFlight = false
        assertTrue(controller.resumeDeferredAnalysisIfIdle())
        assertEquals(listOf(EngineOperationKind.TopMoves), launched)
    }

    /**
     * 분석이 도는 **동안** 세대가 바뀌었다 — 그 결과는 버린다(시작할 때 읽어 둔 세대와 견주면 그대로 판에 오른다). 걸어 둔 키까지
     * 풀어야 같은 국면의 자동 요청이 다시 걸린다 — 안 풀면 추천 수를 켰는데 판이 빈 채로 남는다.
     */
    @Test
    fun topMovesThatWentStaleWhileTheEngineRanAreDiscardedAndCanBeAskedAgain() {
        val state = GameState.empty()
        lateinit var game: TopMovesGame
        game = TopMovesGame(state, onAnalyze = { if (game.launched.size == 1) game.sessionGeneration += 1 })

        game.controller.requestAnalysis(state, automatic = true)

        assertNull(game.appliedUpdate, "a result of the previous session must not reach the board")
        assertEquals(1, game.discards.size)
        assertNull(game.controllerState.core.analysisState.lastAnalysisKey, "the key set at launch must be released")

        game.controller.requestAnalysis(state, automatic = true)

        assertEquals(listOf(EngineOperationKind.TopMoves, EngineOperationKind.TopMoves), game.launched)
        assertEquals(1, game.appliedUpdate?.candidateMoves?.size, "the second run brings the analysis")
    }

    @Test
    fun deferredTopMoveRequestWaitsForEngineIdleAndKeepsLatestPosition() {
        val deferral = TopMoveAnalysisDeferral()
        val first = GameState.empty()
        val latest = first.play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))

        deferral.defer(first, deep = false)
        deferral.defer(latest, deep = true)

        assertNull(deferral.takeWhenIdle(isEngineBusy = true))
        assertEquals(
            DeferredTopMoveAnalysisRequest(targetState = latest, deep = true),
            deferral.takeWhenIdle(isEngineBusy = false),
        )
        assertNull(deferral.takeWhenIdle(isEngineBusy = false))
    }
    @Test
    fun buildTopMoveAnalysisPlanCreatesBoundedLimitAndCacheKey() {
        val state = GameState.empty()
        val profile = EngineProfile()

        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = profile,
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )

        assertEquals(5, plan.candidateCount)
        assertEquals(5, plan.analysisLimit.candidateCount)
        assertEquals(AnalysisPreset.Lite, plan.analysisKey.preset)
        assertEquals(false, plan.analysisKey.deep)
    }

    @Test
    fun completedAnalysisUpdateBuildsSnapshotAndCachePayload() {
        val state = GameState.empty()
        val coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine)
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )
        val result = AnalysisResult(
            status = EngineStatus.ready("analysis complete"),
            candidates = listOf(
                CandidateMove(
                    move = Move.Play(StoneColor.Black, coordinate),
                    pointLoss = 0.0,
                ),
            ),
            rootVisits = plan.analysisLimit.visits,
            summary = "raw",
        )

        val update = buildCompletedTopMoveAnalysisUpdate(
            targetState = state,
            result = result,
            rawCandidateText = "raw candidate text",
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            plan = plan,
            deep = false,
            topMovesEnabled = true,
        )

        assertEquals(1, update.snapshot.scoredPlayCount)
        assertEquals(coordinate, (update.candidateMoves.single().move as Move.Play).coordinate)
        assertTrue(update.candidateText.contains("Analysis cache miss"))
        assertEquals("analysis complete", update.engineMessage)
        assertNotNull(update.cachedResult)
        assertNotNull(update.undoRestoreResult)
    }

    @Test
    fun completedAnalysisUpdateDoesNotStorePayloadWhenCacheDisabled() {
        val state = GameState.empty()
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )
        val result = AnalysisResult(
            status = EngineStatus.ready("analysis complete"),
            candidates = emptyList(),
            rootVisits = plan.analysisLimit.visits,
            summary = "raw",
        )

        val update = buildCompletedTopMoveAnalysisUpdate(
            targetState = state,
            result = result,
            rawCandidateText = "raw candidate text",
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            plan = plan,
            deep = false,
            topMovesEnabled = false,
            cacheEnabled = false,
        )

        assertTrue(update.candidateText.contains("Analysis cache disabled"))
        assertNull(update.cachedResult)
        assertNull(update.undoRestoreResult)
    }

    @Test
    fun completedAnalysisUpdateRestoresAfterUndoOnlyWhenRootVisitsAreComplete() {
        val state = GameState.empty()
        val candidate = CandidateMove(
            move = Move.Play(
                player = StoneColor.Black,
                coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine),
            ),
            pointLoss = 0.0,
        )
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )

        val complete = buildCompletedTopMoveAnalysisUpdate(
            targetState = state,
            result = AnalysisResult(
                status = EngineStatus.ready("complete"),
                candidates = listOf(candidate),
                rootVisits = plan.analysisLimit.visits,
                summary = "complete",
            ),
            rawCandidateText = "complete text",
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            plan = plan,
            deep = false,
            topMovesEnabled = false,
            cacheEnabled = false,
        )
        val short = buildCompletedTopMoveAnalysisUpdate(
            targetState = state,
            result = AnalysisResult(
                status = EngineStatus.ready("short"),
                candidates = listOf(candidate),
                rootVisits = plan.analysisLimit.visits - 1,
                summary = "short",
            ),
            rawCandidateText = "short text",
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            plan = plan,
            deep = false,
            topMovesEnabled = false,
            cacheEnabled = false,
        )

        assertNotNull(complete.undoRestoreResult)
        assertNull(short.undoRestoreResult)
    }

    @Test
    fun topMoveAnalysisCompletionPlanAppliesSuccessFailureOrDiscard() {
        val state = GameState.empty()
        val changedState = state
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
        val candidate = CandidateMove(
            move = Move.Play(
                player = StoneColor.Black,
                coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine),
            ),
            pointLoss = 0.0,
        )
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )
        val token = topMoveAnalysisOperationToken(
            targetState = state,
            plan = plan,
            sessionGeneration = 3L,
        )
        val update = buildCompletedTopMoveAnalysisUpdate(
            targetState = state,
            result = AnalysisResult(
                status = EngineStatus.ready("complete"),
                candidates = listOf(candidate),
                rootVisits = plan.analysisLimit.visits,
                summary = "complete",
            ),
            rawCandidateText = "complete text",
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            plan = plan,
            deep = false,
            topMovesEnabled = true,
        )

        val success = buildTopMoveAnalysisSuccessCompletionPlan(
            token = token,
            currentState = state,
            currentAnalysisKey = plan.analysisKey,
            currentSessionGeneration = 3L,
            update = update,
        )
        val failure = buildTopMoveAnalysisFailureCompletionPlan(
            token = token,
            currentState = state,
            currentAnalysisKey = plan.analysisKey,
            currentSessionGeneration = 3L,
            targetState = state,
            error = IllegalStateException("analysis failed"),
            topMovesEnabled = true,
        )
        val discarded = buildTopMoveAnalysisSuccessCompletionPlan(
            token = token,
            currentState = changedState,
            currentAnalysisKey = plan.analysisKey,
            currentSessionGeneration = 3L,
            update = update,
        )

        assertTrue(success is TopMoveAnalysisCompletionPlan.ApplySuccess)
        assertEquals(update, (success as TopMoveAnalysisCompletionPlan.ApplySuccess).update)
        assertEquals(plan.analysisKey, success.analysisKey)
        assertTrue(failure is TopMoveAnalysisCompletionPlan.ApplyFailure)
        assertEquals("analysis failed", (failure as TopMoveAnalysisCompletionPlan.ApplyFailure).display.engineMessage)
        assertTrue(discarded is TopMoveAnalysisCompletionPlan.Discard)
    }

    @Test
    fun topMoveAnalysisCompletionApplyPlanCarriesCacheUpdateDisposition() {
        val state = GameState.empty()
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )
        val token = topMoveAnalysisOperationToken(
            targetState = state,
            plan = plan,
            sessionGeneration = 3L,
        )
        val candidate = CandidateMove(
            move = Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)),
            pointLoss = 0.0,
        )
        val update = buildCompletedTopMoveAnalysisUpdate(
            targetState = state,
            result = AnalysisResult(
                status = EngineStatus.ready("cached"),
                candidates = listOf(candidate),
                rootVisits = plan.analysisLimit.visits,
                summary = "cached summary",
            ),
            rawCandidateText = "cached candidate text",
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            plan = plan,
            deep = false,
            topMovesEnabled = true,
        )
        val applyPlan = buildTopMoveAnalysisSuccessCompletionPlan(
            token = token,
            currentState = state,
            currentAnalysisKey = plan.analysisKey,
            currentSessionGeneration = 3L,
            update = update,
        ).toApplyPlan()

        assertTrue(applyPlan is TopMoveAnalysisCompletionApplyPlan.ApplySuccess)
        val success = applyPlan as TopMoveAnalysisCompletionApplyPlan.ApplySuccess
        assertEquals(plan.analysisKey, success.analysisKey)
        assertEquals(update, success.update)
        assertEquals(update.cachedResult, success.update.cachedResult)
    }

    @Test
    fun runTopMoveAnalysisDelegatesExplicitStateToEngineClient() = runBlocking {
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
        val candidate = CandidateMove(
            move = Move.Play(StoneColor.White, BoardCoordinate.fromLabel("D4", BoardSize.Nine)),
            pointLoss = 0.0,
        )
        val client = FakeTopMoveEngineSessionClient(
            result = AnalysisResult(
                status = EngineStatus.ready("analysis ready"),
                candidates = listOf(candidate),
                summary = "engine summary",
            ),
        )
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )

        val update = client.runTopMoveAnalysis(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            plan = plan,
            deep = false,
            topMovesEnabled = true,
            cacheEnabled = false,
        )

        assertEquals(state, client.analyzedState)
        assertEquals(plan.analysisLimit, client.analyzedLimit)
        assertEquals(EngineSearchMode.GtpStatefulFast, client.analyzedSearchMode)
        assertEquals("analysis ready", update.engineMessage)
        assertEquals(1, update.candidateMoves.size)
        assertNull(update.cachedResult)
    }

    @Test
    fun topMovesReturnCandidatesWithinOneAndThreeSecondLimitsUsingFastSearch() = runBlocking {
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
        val candidate = CandidateMove(
            move = Move.Play(StoneColor.White, BoardCoordinate.fromLabel("D4", BoardSize.Nine)),
            pointLoss = 0.0,
        )

        listOf(1_000L, 3_000L).forEach { maximumMillis ->
            val client = FakeTopMoveEngineSessionClient(
                result = AnalysisResult(
                    status = EngineStatus.ready("analysis ready"),
                    candidates = listOf(candidate),
                    summary = "engine summary",
                ),
            )
            val plan = buildTopMoveAnalysisPlan(
                targetState = state,
                engineProfile = EngineProfile(
                    analysisLimit = AnalysisLimit(
                        visits = 64,
                        timeMillis = maximumMillis,
                        candidateCount = 5,
                    ),
                ),
                analysisPreset = AnalysisPreset.Balanced,
                deep = false,
            )

            val update = client.runTopMoveAnalysis(
                targetState = state,
                engineProfile = EngineProfile(),
                analysisPreset = AnalysisPreset.Balanced,
                plan = plan,
                deep = false,
                topMovesEnabled = true,
                cacheEnabled = true,
            )

            assertEquals(maximumMillis, client.analyzedLimit?.timeMillis)
            assertEquals(16, client.analyzedLimit?.visits)
            assertEquals(EngineSearchMode.GtpStatefulFast, client.analyzedSearchMode)
            assertEquals(EngineSearchMode.GtpStatefulFast, plan.analysisKey.searchMode)
            assertTrue(update.candidateMoves.isNotEmpty())
            assertNotNull(update.cachedResult)
        }
    }

    @Test
    fun runTopMoveAnalysisEffectUsesEffectAndExecutionContext(): Unit = runBlocking {
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
        val candidate = CandidateMove(
            move = Move.Play(StoneColor.White, BoardCoordinate.fromLabel("D4", BoardSize.Nine)),
            pointLoss = 0.0,
        )
        val client = FakeTopMoveEngineSessionClient(
            result = AnalysisResult(
                status = EngineStatus.ready("analysis ready"),
                candidates = listOf(candidate),
                summary = "engine summary",
            ),
        )
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Balanced,
            deep = true,
        )
        val effect = GameSessionEffect.RunTopMoveAnalysis(
            plan = plan,
            deep = true,
            automatic = true,
        )

        val update = client.runTopMoveAnalysisEffect(
            effect = effect,
            context = TopMoveAnalysisExecutionContext(
                targetState = state,
                engineProfile = EngineProfile(),
                analysisPreset = AnalysisPreset.Balanced,
                topMovesEnabled = false,
                cacheEnabled = true,
            ),
        )

        assertEquals(state, client.analyzedState)
        assertEquals(plan.analysisLimit, client.analyzedLimit)
        assertEquals(EngineSearchMode.GtpStatefulFast, client.analyzedSearchMode)
        assertTrue(update.engineMessage.startsWith("Move review analysis ready"))
        assertEquals(0, update.candidateMoves.size)
        assertNotNull(update.cachedResult)
    }

    @Test
    fun runTopMoveAnalysisWorkflowResultWrapsSuccessAndFailure() = runBlocking {
        val state = GameState.empty()
        val candidate = CandidateMove(
            move = Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)),
            pointLoss = 0.0,
        )
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )
        val effect = GameSessionEffect.RunTopMoveAnalysis(
            plan = plan,
            deep = false,
            automatic = true,
        )
        val context = TopMoveAnalysisExecutionContext(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            topMovesEnabled = true,
            cacheEnabled = true,
        )

        val success = FakeTopMoveEngineSessionClient(
            result = AnalysisResult(
                status = EngineStatus.ready("analysis ready"),
                candidates = listOf(candidate),
                summary = "summary",
            ),
        ).runTopMoveAnalysisWorkflowResult(effect, context)
        val failure = FakeTopMoveEngineSessionClient(
            failure = IllegalStateException("engine failed"),
        ).runTopMoveAnalysisWorkflowResult(effect, context)

        assertTrue(success is TopMoveAnalysisWorkflowResult.Success)
        assertEquals("analysis ready", (success as TopMoveAnalysisWorkflowResult.Success).update.engineMessage)
        assertTrue(failure is TopMoveAnalysisWorkflowResult.Failure)
        assertEquals("engine failed", (failure as TopMoveAnalysisWorkflowResult.Failure).error.message)
    }

    @Test
    fun topMoveAnalysisWorkflowResultBuildsApplyDisposition() = runBlocking {
        val state = GameState.empty()
        val candidate = CandidateMove(
            move = Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)),
            pointLoss = 0.0,
        )
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )
        val effect = GameSessionEffect.RunTopMoveAnalysis(
            plan = plan,
            deep = false,
            automatic = true,
        )
        val context = TopMoveAnalysisExecutionContext(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            topMovesEnabled = true,
            cacheEnabled = true,
        )
        val token = topMoveAnalysisOperationToken(
            targetState = state,
            plan = plan,
            sessionGeneration = 3L,
        )
        suspend fun applyPlanOf(client: FakeTopMoveEngineSessionClient): TopMoveAnalysisCompletionApplyPlan =
            buildTopMoveAnalysisCompletionPlan(
                result = client.runTopMoveAnalysisWorkflowResult(effect, context),
                token = token,
                currentState = state,
                currentAnalysisKey = plan.analysisKey,
                currentSessionGeneration = 3L,
                targetState = state,
                topMovesEnabled = true,
                deep = false,
            ).toApplyPlan()

        val success = applyPlanOf(
            FakeTopMoveEngineSessionClient(
                result = AnalysisResult(
                    status = EngineStatus.ready("analysis ready"),
                    candidates = listOf(candidate),
                    summary = "summary",
                ),
            ),
        )
        val failure = applyPlanOf(FakeTopMoveEngineSessionClient(failure = IllegalStateException("engine failed")))

        assertTrue(success is TopMoveAnalysisCompletionApplyPlan.ApplySuccess)
        assertEquals(
            "analysis ready",
            (success as TopMoveAnalysisCompletionApplyPlan.ApplySuccess).update.engineMessage,
        )
        assertTrue(failure is TopMoveAnalysisCompletionApplyPlan.ApplyFailure)
        assertEquals(
            "engine failed",
            (failure as TopMoveAnalysisCompletionApplyPlan.ApplyFailure).display.engineMessage,
        )
    }

    @Test
    fun cachedAnalysisUpdateKeepsDisplayMovesOnlyWhenTopMovesEnabled() {
        val state = GameState.empty()
        val snapshot = MoveAnalysisSnapshot.from(
            state = state,
            candidates = listOf(
                CandidateMove(
                    move = Move.Play(
                        player = StoneColor.Black,
                        coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine),
                    ),
                    pointLoss = 0.0,
                ),
            ),
        )
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )
        val cached = CachedAnalysisResult(snapshot = snapshot, candidateText = "cached text")

        val hidden = buildCachedTopMoveAnalysisUpdate(
            targetState = state,
            cacheKey = plan.analysisKey,
            cached = cached,
            topMovesEnabled = false,
        )
        val shown = buildCachedTopMoveAnalysisUpdate(
            targetState = state,
            cacheKey = plan.analysisKey,
            cached = cached,
            topMovesEnabled = true,
        )

        assertEquals(0, hidden.candidateMoves.size)
        assertEquals(1, shown.candidateMoves.size)
        assertTrue(hidden.engineMessage.startsWith("Move review analysis cache hit"))
        assertTrue(shown.engineMessage.startsWith("Top Moves cache hit"))
    }

    @Test
    fun launchPlanRestoresCurrentSnapshotForAutomaticSameKeyDisplayRefresh() {
        val state = GameState.empty()
        val candidate = CandidateMove(
            move = Move.Play(
                player = StoneColor.Black,
                coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine),
            ),
            pointLoss = 0.0,
        )
        val snapshot = MoveAnalysisSnapshot.from(state = state, candidates = listOf(candidate))
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )
        var cacheRequested = false

        val launchPlan = buildTopMoveAnalysisLaunchPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
            automatic = true,
            topMovesEnabled = true,
            currentCandidateMoves = emptyList(),
            reviewAnalysis = snapshot,
            lastAnalysisKey = plan.analysisKey,
            cachedResultFor = {
                cacheRequested = true
                null
            },
        )

        assertTrue(launchPlan is TopMoveAnalysisLaunchPlan.RestoreCurrentSnapshot)
        assertEquals(1, (launchPlan as TopMoveAnalysisLaunchPlan.RestoreCurrentSnapshot).candidateMoves.size)
        assertFalse(cacheRequested)
    }

    @Test
    fun launchPlanSkipsAutomaticSameKeyWhenDisplayDoesNotNeedRefresh() {
        val state = GameState.empty()
        val candidate = CandidateMove(
            move = Move.Play(
                player = StoneColor.Black,
                coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine),
            ),
            pointLoss = 0.0,
        )
        val snapshot = MoveAnalysisSnapshot.from(state = state, candidates = listOf(candidate))
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )

        val launchPlan = buildTopMoveAnalysisLaunchPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
            automatic = true,
            topMovesEnabled = true,
            currentCandidateMoves = listOf(candidate),
            reviewAnalysis = snapshot,
            lastAnalysisKey = plan.analysisKey,
            cachedResultFor = { null },
        )

        assertTrue(launchPlan is TopMoveAnalysisLaunchPlan.Skip)
    }

    @Test
    fun launchPlanUsesCachedAnalysisBeforeRunningEngine() {
        val state = GameState.empty()
        val candidate = CandidateMove(
            move = Move.Play(
                player = StoneColor.Black,
                coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine),
            ),
            pointLoss = 0.0,
        )
        val snapshot = MoveAnalysisSnapshot.from(state = state, candidates = listOf(candidate))
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )

        val launchPlan = buildTopMoveAnalysisLaunchPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
            automatic = false,
            topMovesEnabled = true,
            currentCandidateMoves = emptyList(),
            reviewAnalysis = MoveAnalysisSnapshot.empty(state),
            lastAnalysisKey = null,
            cachedResultFor = { key ->
                if (key == plan.analysisKey) {
                    CachedAnalysisResult(snapshot = snapshot, candidateText = "cached text")
                } else {
                    null
                }
            },
        )

        assertTrue(launchPlan is TopMoveAnalysisLaunchPlan.UseCached)
        assertEquals(plan.analysisKey, (launchPlan as TopMoveAnalysisLaunchPlan.UseCached).analysisKey)
        assertEquals(1, launchPlan.update.candidateMoves.size)
    }

    @Test
    fun launchRequestBuildsTheSameCachedAnalysisPlanAsExpandedArguments() {
        val state = GameState.empty()
        val candidate = CandidateMove(
            move = Move.Play(
                player = StoneColor.Black,
                coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine),
            ),
            pointLoss = 0.0,
        )
        val snapshot = MoveAnalysisSnapshot.from(state = state, candidates = listOf(candidate))
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )
        val cached = CachedAnalysisResult(snapshot = snapshot, candidateText = "cached text")

        val launchPlan = buildTopMoveAnalysisLaunchPlan(
            request = TopMoveAnalysisLaunchRequest(
                targetState = state,
                engineProfile = EngineProfile(),
                analysisPreset = AnalysisPreset.Lite,
                deep = false,
                automatic = false,
                topMovesEnabled = true,
                currentCandidateMoves = emptyList(),
                reviewAnalysis = MoveAnalysisSnapshot.empty(state),
                lastAnalysisKey = null,
            ),
            cachedResultFor = { key -> cached.takeIf { key == plan.analysisKey } },
        )

        assertTrue(launchPlan is TopMoveAnalysisLaunchPlan.UseCached)
        assertEquals(plan.analysisKey, (launchPlan as TopMoveAnalysisLaunchPlan.UseCached).analysisKey)
        assertEquals(1, launchPlan.update.candidateMoves.size)
    }

    @Test
    fun undoAnalysisRestoreCacheStoresOnlyCompleteRootVisitResults() {
        val state = GameState.empty()
        val candidate = CandidateMove(
            move = Move.Play(
                player = StoneColor.Black,
                coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine),
            ),
            pointLoss = 0.0,
        )
        val snapshot = MoveAnalysisSnapshot.from(state = state, candidates = listOf(candidate))
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )
        val cache = UndoAnalysisRestoreCache(maxEntries = 4)

        cache.put(
            key = plan.analysisKey,
            result = CachedAnalysisResult(
                snapshot = snapshot,
                candidateText = "partial",
                quality = PositionAnalysisCacheQuality.from(
                    rootVisits = plan.analysisLimit.visits - 1,
                    requestedRootVisits = plan.analysisLimit.visits,
                ),
            ),
        )
        assertNull(cache.get(plan.analysisKey))

        cache.put(
            key = plan.analysisKey,
            result = CachedAnalysisResult(
                snapshot = snapshot,
                candidateText = "complete",
                quality = PositionAnalysisCacheQuality.from(
                    rootVisits = plan.analysisLimit.visits,
                    requestedRootVisits = plan.analysisLimit.visits,
                ),
            ),
        )

        assertEquals("complete", cache.get(plan.analysisKey)?.candidateText)
        assertTrue(cache.statsText().contains("undoRestoreEntries=1"))
    }

    @Test
    fun launchStateUpdateAppliesCachedAnalysisToAnalysisState() {
        val state = GameState.empty()
        val candidate = CandidateMove(
            move = Move.Play(
                player = StoneColor.Black,
                coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine),
            ),
            pointLoss = 0.0,
        )
        val snapshot = MoveAnalysisSnapshot.from(state = state, candidates = listOf(candidate))
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )
        val update = buildCachedTopMoveAnalysisUpdate(
            targetState = state,
            cacheKey = plan.analysisKey,
            cached = CachedAnalysisResult(snapshot = snapshot, candidateText = "cached text"),
            topMovesEnabled = true,
        )

        val stateUpdate = GameSessionAnalysisState.empty(state)
            .applyTopMoveAnalysisLaunchPlan(
                TopMoveAnalysisLaunchPlan.UseCached(
                    analysisKey = plan.analysisKey,
                    update = update,
                ),
            )

        assertNotNull(stateUpdate)
        assertEquals(plan.analysisKey, stateUpdate?.analysisState?.lastAnalysisKey)
        assertEquals(1, stateUpdate?.analysisState?.candidateMoves?.size)
        assertEquals(update.engineMessage, stateUpdate?.engineMessage)
        assertNull(stateUpdate?.effect)
    }

    @Test
    fun launchStateUpdateBuildsRunTopMoveEffectAndMarksPendingAnalysisKey() {
        val state = GameState.empty()
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )

        val stateUpdate = GameSessionAnalysisState.empty(state)
            .applyTopMoveAnalysisLaunchPlan(
                TopMoveAnalysisLaunchPlan.RunEngine(
                    plan = plan,
                    deep = true,
                    automatic = true,
                ),
            )

        assertEquals(plan.analysisKey, stateUpdate?.analysisState?.lastAnalysisKey)
        assertEquals(plan, stateUpdate?.effect?.plan)
        assertEquals(true, stateUpdate?.effect?.deep)
        assertEquals(true, stateUpdate?.effect?.automatic)
        assertNull(stateUpdate?.engineMessage)
    }

    @Test
    fun launchPlanRunsEngineWhenNoCurrentOrCachedAnalysisExists() {
        val state = GameState.empty()
        val expected = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )

        val launchPlan = buildTopMoveAnalysisLaunchPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
            automatic = false,
            topMovesEnabled = false,
            currentCandidateMoves = emptyList(),
            reviewAnalysis = MoveAnalysisSnapshot.empty(state),
            lastAnalysisKey = null,
            cachedResultFor = { null },
        )

        assertTrue(launchPlan is TopMoveAnalysisLaunchPlan.RunEngine)
        val run = launchPlan as TopMoveAnalysisLaunchPlan.RunEngine
        assertEquals(expected, run.plan)
        assertEquals(false, run.deep)
        assertEquals(false, run.automatic)
    }

    @Test
    fun controllerStateBuildsTopMoveAnalysisLaunchPlan() {
        val state = GameState.empty()
        val controller = topMoveControllerState(state = state)
        val expected = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )

        val launchPlan = controller.toTopMoveAnalysisLaunchPlan(
            targetState = state,
            deep = false,
            automatic = false,
            cachedResultFor = { null },
        )

        assertTrue(launchPlan is TopMoveAnalysisLaunchPlan.RunEngine)
        val run = launchPlan as TopMoveAnalysisLaunchPlan.RunEngine
        assertEquals(expected, run.plan)
        assertEquals(false, run.deep)
        assertEquals(false, run.automatic)
    }

    @Test
    fun topMoveAnalysisApplicationRunnerLaunchesEngineWorkForHandicapWhiteTurn() = runBlocking {
        val state = GameState.withHandicap(
            boardSize = BoardSize.Nine,
            ruleset = Ruleset.Japanese,
            handicapCount = 2,
        )
        val coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine)
        var analysisState = GameSessionAnalysisState.empty(state)
        var appliedUpdate: TopMoveAnalysisUpdate? = null
        var appliedKey: AnalysisCacheKey? = null
        var cachedAnalysis: CachedAnalysisResult? = null
        var undoCachedAnalysis: CachedAnalysisResult? = null
        var failureDisplay: TopMoveAnalysisFailureDisplayPlan? = null
        var discardLog: EngineOperationResultGuard.Discard? = null
        val operations = mutableListOf<EngineOperationKind>()
        val client = FakeTopMoveEngineSessionClient(
            result = AnalysisResult(
                status = EngineStatus.ready("analysis complete"),
                candidates = listOf(
                    CandidateMove(
                        move = Move.Play(StoneColor.White, coordinate),
                        pointLoss = 0.0,
                    ),
                ),
                summary = "raw",
            ),
        )

        runTopMoveAnalysisApplication(
            TopMoveAnalysisRunRequest(
                engineClient = client,
                controllerState = topMoveControllerState(state = state, analysisState = analysisState),
                targetState = state,
                deep = false,
                automatic = false,
                pendingPostUndoEngineSync = false,
                isGameEnded = false,
                isEngineReady = true,
                isEngineBusy = false,
                shouldShowResumePrompt = false,
                playerSetup = PlayerSetup(
                    white = SidePlayerSetup(controller = SeatController.Human),
                ),
                analysisCacheEnabled = false,
                cachedResultFor = { null },
                currentState = { state },
                currentAnalysisKey = { analysisState.lastAnalysisKey },
                currentSessionGeneration = { 7L },
                launchEngineOperation = { operation, block ->
                    operations += operation.kind
                    runBlocking { block() }
                },
                runEngineWork = { block -> block() },
                applyLaunchUpdate = { update ->
                    analysisState = update.analysisState
                },
                applyTopMoveAnalysisUpdate = { update, key ->
                    appliedUpdate = update
                    appliedKey = key
                },
                putUndoRestoreCache = { _, cached -> undoCachedAnalysis = cached },
                putAnalysisCache = { _, cached -> cachedAnalysis = cached },
                applyFailureDisplay = { failureDisplay = it },
                appendEngineOperationDiscardLog = { discardLog = it },
                deferAfterBusy = { error("an idle engine must not defer the analysis") },
                releaseDiscardedAnalysisKey = { error("nothing was discarded") },
            ),
        )

        assertEquals(listOf(EngineOperationKind.TopMoves), operations)
        assertEquals(state, client.analyzedState)
        assertNotNull(analysisState.lastAnalysisKey)
        assertEquals(analysisState.lastAnalysisKey, appliedKey)
        assertEquals(1, appliedUpdate?.candidateMoves?.size)
        assertNull(appliedUpdate?.cachedResult)
        assertNull(cachedAnalysis)
        assertNull(undoCachedAnalysis)
        assertNull(failureDisplay)
        assertNull(discardLog)
    }

    /**
     * **승급 대국에서는 추천 수 탐색이 아예 걸리지 않는다**(백로그 #219, 사용자 2026-10-06 — 대국 중 도움 없음).
     * 버튼을 잠그는 것만으로는 모자라다: 「매 수 추천」·「착수 평가」를 켜 둔 사람에게는 매 턴 **자동으로** 걸리기 때문이다.
     * 같은 요청이 일반 대국에서는 그대로 걸린다(대조군) — 막힌 이유가 승급 대국이라는 것 하나임을 본다.
     */
    @Test
    fun aRankMeasureGameNeverLaunchesTopMoveAnalysis() {
        val state = GameState.empty(boardSize = BoardSize.Nine)

        fun launchedFor(playerSetup: PlayerSetup, automatic: Boolean): List<EngineOperationKind> {
            val operations = mutableListOf<EngineOperationKind>()
            var analysisState = GameSessionAnalysisState.empty(state)
            runTopMoveAnalysisApplication(
                TopMoveAnalysisRunRequest(
                    engineClient = FakeTopMoveEngineSessionClient(
                        result = AnalysisResult(status = EngineStatus.ready("analysis complete"), candidates = emptyList(), summary = "raw"),
                    ),
                    controllerState = topMoveControllerState(state = state, analysisState = analysisState),
                    targetState = state,
                    deep = false,
                    automatic = automatic,
                    pendingPostUndoEngineSync = false,
                    isGameEnded = false,
                    isEngineReady = true,
                    isEngineBusy = false,
                    shouldShowResumePrompt = false,
                    playerSetup = playerSetup,
                    showMoveReviewEnabled = true,
                    analysisCacheEnabled = false,
                    cachedResultFor = { null },
                    currentState = { state },
                    currentAnalysisKey = { analysisState.lastAnalysisKey },
                    currentSessionGeneration = { 7L },
                    launchEngineOperation = { operation, block ->
                        operations += operation.kind
                        runBlocking { block() }
                    },
                    runEngineWork = { block -> block() },
                    applyLaunchUpdate = { update -> analysisState = update.analysisState },
                    applyTopMoveAnalysisUpdate = { _, _ -> },
                    putUndoRestoreCache = { _, _ -> },
                    putAnalysisCache = { _, _ -> },
                    applyFailureDisplay = { },
                    appendEngineOperationDiscardLog = { },
                    deferAfterBusy = { error("an idle engine must not defer the analysis") },
                    releaseDiscardedAnalysisKey = { error("nothing was discarded") },
                ),
            )
            return operations
        }

        val rankMeasure = rankMeasurePlayerSetup(StoneColor.Black, KgsRank.kyu(18))
        assertEquals(emptyList(), launchedFor(rankMeasure, automatic = true), "the per-move analysis must not run")
        assertEquals(emptyList(), launchedFor(rankMeasure, automatic = false), "a tap must not run it either")
        assertEquals(listOf(EngineOperationKind.TopMoves), launchedFor(PlayerSetup(), automatic = false), "control: a regular game still runs it")
    }

    @Test
    fun topMoveAnalysisCompletionApplierAppliesSuccessFailureAndDiscard() {
        val state = GameState.empty()
        val key = analysisKeyFor(
            state = state,
            preset = AnalysisPreset.Lite,
            limit = AnalysisLimit(visits = 16, timeMillis = 250, candidateCount = 1),
            deep = false,
        )
        val snapshot = MoveAnalysisSnapshot.from(
            state,
            listOf(
                CandidateMove(
                    move = Move.Play(
                        StoneColor.Black,
                        BoardCoordinate.fromLabel("E5", BoardSize.Nine),
                    ),
                    pointLoss = 0.0,
                ),
            ),
        )
        val cached = CachedAnalysisResult(
            snapshot = snapshot,
            candidateText = "cached",
            quality = PositionAnalysisCacheQuality(
                tier = PositionAnalysisCacheQualityTier.Complete,
                rootVisits = 16,
                requestedRootVisits = 16,
            ),
        )
        val update = TopMoveAnalysisUpdate(
            snapshot = snapshot,
            reviewCandidateMoves = snapshot.candidatesForReview(),
            candidateMoves = snapshot.candidatesForDisplay(),
            candidateText = "candidate",
            engineMessage = "engine",
            cachedResult = cached,
            undoRestoreResult = cached,
        )
        val failure = TopMoveAnalysisFailureDisplayPlan(
            targetState = state,
            engineMessage = "failed",
            clearDisplayedTopMoves = true,
        )
        val discard = EngineOperationResultGuard.Discard(reason = "stale")
        var appliedUpdate: TopMoveAnalysisUpdate? = null
        var appliedKey: AnalysisCacheKey? = null
        var undoCache: CachedAnalysisResult? = null
        var analysisCache: CachedAnalysisResult? = null
        var appliedFailure: TopMoveAnalysisFailureDisplayPlan? = null
        var appendedDiscard: EngineOperationResultGuard.Discard? = null
        var deferred: TopMoveAnalysisCompletionApplyPlan.Defer? = null
        var releasedKeys = 0
        val deferral = TopMoveAnalysisCompletionApplyPlan.Defer(targetState = GameState.empty(), deep = true)

        fun apply(plan: TopMoveAnalysisCompletionApplyPlan) {
            applyTopMoveAnalysisCompletionApplication(
                TopMoveAnalysisCompletionApplyRunRequest(
                    applyPlan = plan,
                    applyTopMoveAnalysisUpdate = { nextUpdate, nextKey ->
                        appliedUpdate = nextUpdate
                        appliedKey = nextKey
                    },
                    putUndoRestoreCache = { _, value -> undoCache = value },
                    putAnalysisCache = { _, value -> analysisCache = value },
                    applyFailureDisplay = { appliedFailure = it },
                    appendEngineOperationDiscardLog = { appendedDiscard = it },
                    deferAfterBusy = { deferred = it },
                    releaseDiscardedAnalysisKey = { releasedKeys += 1 },
                ),
            )
        }

        apply(TopMoveAnalysisCompletionApplyPlan.ApplySuccess(update, key))
        apply(TopMoveAnalysisCompletionApplyPlan.ApplyFailure(failure))
        apply(TopMoveAnalysisCompletionApplyPlan.Discard(discard))
        apply(deferral)

        assertEquals(update, appliedUpdate)
        assertEquals(key, appliedKey)
        assertEquals(cached, undoCache)
        assertEquals(cached, analysisCache)
        assertEquals(failure, appliedFailure)
        assertEquals(discard, appendedDiscard)
        assertEquals(deferral, deferred)
        assertEquals(1, releasedKeys, "only the discarded result releases its key here")
    }

    @Test
    fun topMoveAnalysisResultGuardRejectsChangedPositionOrAnalysisKey() {
        val state = GameState.empty()
            .play(Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)))
        val changedState = state
            .play(Move.Play(StoneColor.White, BoardCoordinate.fromLabel("D5", BoardSize.Nine)))
        val plan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )
        val deepPlan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = true,
        )
        val token = topMoveAnalysisOperationToken(
            targetState = state,
            plan = plan,
        )

        assertEquals(EngineOperationKind.TopMoves, token.operation.kind)
        assertEquals(EngineFallbackPolicy.CachedAnalysis, token.operation.fallbackPolicy)
        assertEquals(plan.analysisLimit.timeMillis, token.operation.timeoutPolicy.timeoutMillis)
        assertEquals("local-engine", token.operation.backendId)
        assertEquals(
            EngineOperationResultGuard.Apply,
            evaluateTopMoveAnalysisResultGuard(
                token = token,
                currentState = state,
                currentAnalysisKey = plan.analysisKey,
            ),
        )
        assertTrue(
            evaluateTopMoveAnalysisResultGuard(
                token = token,
                currentState = changedState,
                currentAnalysisKey = plan.analysisKey,
            ) is EngineOperationResultGuard.Discard,
        )
        assertTrue(
            evaluateTopMoveAnalysisResultGuard(
                token = token,
                currentState = state,
                currentAnalysisKey = deepPlan.analysisKey,
            ) is EngineOperationResultGuard.Discard,
        )
    }

    @Test
    fun topMoveAnalysisFailureDisplayPlanPreservesHiddenTopMovesText() {
        val state = GameState.empty()

        val hidden = buildTopMoveAnalysisFailureDisplayPlan(
            targetState = state,
            error = IllegalStateException("engine failed"),
            topMovesEnabled = false,
        )
        val shown = buildTopMoveAnalysisFailureDisplayPlan(
            targetState = state,
            error = Throwable(),
            topMovesEnabled = true,
        )

        assertEquals("engine failed", hidden.engineMessage)
        assertEquals(false, hidden.clearDisplayedTopMoves)
        assertNull(hidden.candidateText)
        assertEquals("Top Moves analysis failed.", shown.engineMessage)
        assertEquals(true, shown.clearDisplayedTopMoves)
        assertEquals("Top Moves analysis failed.", shown.candidateText)
    }

    @Test
    fun planShowTopMovesUsesCachedBestMoveWithoutDeepFallback() {
        val state = GameState.empty()
        val snapshot = MoveAnalysisSnapshot.from(
            state = state,
            candidates = listOf(
                CandidateMove(
                    move = Move.Play(
                        player = StoneColor.Black,
                        coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine),
                    ),
                    pointLoss = 0.0,
                ),
            ),
        )
        val currentPlan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Deep,
            deep = false,
        )

        val showPlan = planShowTopMoves(
            reviewAnalysis = snapshot,
            lastAnalysisKey = currentPlan.analysisKey,
            currentPlan = currentPlan,
            analysisPreset = AnalysisPreset.Deep,
            isEngineBusy = false,
        )

        assertTrue(showPlan is ShowTopMovesPlan.ShowCached)
        assertEquals(1, (showPlan as ShowTopMovesPlan.ShowCached).candidateMoves.size)
    }

    @Test
    fun controllerStateBuildsShowTopMovesPlanFromCurrentAnalysis() {
        val state = GameState.empty()
        val candidate = CandidateMove(
            move = Move.Play(
                player = StoneColor.Black,
                coordinate = BoardCoordinate.fromLabel("E5", BoardSize.Nine),
            ),
            pointLoss = 0.0,
        )
        val snapshot = MoveAnalysisSnapshot.from(state = state, candidates = listOf(candidate))
        val currentPlan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )
        val controller = topMoveControllerState(
            state = state,
            analysisState = GameSessionAnalysisState.reset(
                candidateText = "cached analysis",
                reviewAnalysis = snapshot,
            ).copy(lastAnalysisKey = currentPlan.analysisKey),
        )

        val showPlan = controller.toShowTopMovesPlan(isEngineBusy = false)

        assertTrue(showPlan is ShowTopMovesPlan.ShowCached)
        assertEquals(1, (showPlan as ShowTopMovesPlan.ShowCached).candidateMoves.size)
    }

    @Test
    fun showTopMovesApplicationPlanShowsCachedCandidatesAndEnablesSetting() {
        val state = GameState.empty()
        val candidate = CandidateMove(
            move = Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)),
            pointLoss = 0.0,
        )
        val snapshot = MoveAnalysisSnapshot.from(state = state, candidates = listOf(candidate))
        val currentPlan = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        )
        val controller = topMoveControllerState(
            state = state,
            topMovesEnabled = false,
            analysisState = GameSessionAnalysisState.reset(
                candidateText = "cached analysis",
                reviewAnalysis = snapshot,
            ).copy(lastAnalysisKey = currentPlan.analysisKey),
        )

        val plan = controller.toShowTopMovesApplicationPlan(
            isGameEnded = false,
            isEngineReady = true,
            isEngineBusy = false,
            shouldShowResumePrompt = false,
            playerSetup = PlayerSetup(),
        )

        assertTrue(plan.update.settingsState.topMovesEnabled)
        assertEquals(1, plan.update.analysisState.candidateMoves.size)
        assertTrue(plan.update.engineMessage.orEmpty().contains("Showing 1 scored best move"))
        assertNull(plan.analysisRequest)
    }

    @Test
    fun showTopMovesApplicationPlanRequestsAnalysisWhenCurrentSnapshotIsMissing() {
        val state = GameState.empty()
        val controller = topMoveControllerState(
            state = state,
            topMovesEnabled = false,
        )

        val plan = controller.toShowTopMovesApplicationPlan(
            isGameEnded = false,
            isEngineReady = true,
            isEngineBusy = false,
            shouldShowResumePrompt = false,
            playerSetup = PlayerSetup(),
        )

        assertTrue(plan.update.settingsState.topMovesEnabled)
        assertTrue(plan.update.analysisState.candidateMoves.isEmpty())
        assertEquals(state, plan.analysisRequest?.targetState)
        assertEquals(false, plan.analysisRequest?.deep)
    }

    @Test
    fun showTopMovesApplicationPlanHidesCandidatesWhenRequestIsBlocked() {
        val state = GameState.empty()
        val candidate = CandidateMove(
            move = Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)),
            pointLoss = 0.0,
        )
        val controller = topMoveControllerState(
            state = state,
            topMovesEnabled = true,
            analysisState = GameSessionAnalysisState.empty(state)
                .copy(candidateMoves = listOf(candidate)),
        )

        val plan = controller.toShowTopMovesApplicationPlan(
            isGameEnded = false,
            isEngineReady = true,
            isEngineBusy = true,
            shouldShowResumePrompt = false,
            playerSetup = PlayerSetup(),
        )

        assertFalse(plan.update.settingsState.topMovesEnabled)
        assertTrue(plan.update.analysisState.candidateMoves.isEmpty())
        assertEquals("Top Moves is available only on human turns.", plan.update.engineMessage)
        assertNull(plan.analysisRequest)
    }

    /**
     * 「매 수 추천」 스위치는 설정이다 — 엔진이 바쁘거나 상대 차례여도 켜진 채 남고(전에는 누른 스위치가 말없이 도로 꺼졌다), 보이던
     * 후보도 지우지 않는다. 분석은 다음 자동 요청이 건다.
     */
    @Test
    fun theEveryMoveSwitchStoresTheSettingWhileTheEngineIsBusyAndTheNextRequestRuns() {
        val state = GameState.empty()
        val shown = CandidateMove(move = Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("C3", BoardSize.Nine)), pointLoss = 0.0)
        val game = TopMovesGame(
            state,
            topMovesEnabled = false,
            analysisState = GameSessionAnalysisState.empty(state).copy(candidateMoves = listOf(shown)),
        )
        game.isEngineBusy = true

        game.controller.showForCurrentState(everyMove = true)

        assertTrue(game.controllerState.settings.topMovesEnabled, "the switch must stay on")
        assertEquals(listOf(shown), game.controllerState.core.analysisState.candidateMoves)
        assertEquals(emptyList<EngineOperationKind>(), game.launched, "a busy engine must not be asked")

        game.isEngineBusy = false
        game.controller.requestAnalysis(state, automatic = true)

        assertEquals(listOf(EngineOperationKind.TopMoves), game.launched)
    }

    @Test
    fun runShowTopMovesApplicationAppliesUpdateBeforeRequestingAnalysis() {
        val state = GameState.empty()
        val controller = topMoveControllerState(
            state = state,
            topMovesEnabled = false,
        )
        var applied: ShowTopMovesStateUpdate? = null
        var requested: ShowTopMovesAnalysisRequest? = null

        runShowTopMovesApplication(
            ShowTopMovesRunRequest(
                controllerState = controller,
                isGameEnded = false,
                isEngineReady = true,
                isEngineBusy = false,
                shouldShowResumePrompt = false,
                playerSetup = PlayerSetup(),
                everyMove = false,
                applyUpdate = { update -> applied = update },
                requestAnalysis = { request -> requested = request },
            ),
        )

        assertTrue(applied?.settingsState?.topMovesEnabled == true)
        assertEquals(state, requested?.targetState)
        assertEquals(false, requested?.deep)
    }

    @Test
    fun runHideTopMovesApplicationDisablesSettingAndClearsDisplayedCandidates() {
        val state = GameState.empty()
        val candidate = CandidateMove(
            move = Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)),
            pointLoss = 0.0,
        )
        val controller = topMoveControllerState(
            state = state,
            topMovesEnabled = true,
            analysisState = GameSessionAnalysisState.empty(state)
                .copy(candidateMoves = listOf(candidate)),
        )
        var applied: ShowTopMovesStateUpdate? = null

        runHideTopMovesApplication(
            HideTopMovesRunRequest(
                controllerState = controller,
                applyUpdate = { update -> applied = update },
            ),
        )

        assertEquals(false, applied?.settingsState?.topMovesEnabled)
        assertTrue(applied?.analysisState?.candidateMoves.orEmpty().isEmpty())
        assertEquals(
            "Top Moves hidden. Background move review keeps using fast best-1 analysis.",
            applied?.engineMessage,
        )
    }

    @Test
    fun runSearchTimeTopMovesResetApplicationClearsDisplayedAndReviewAnalysis() {
        val state = GameState.empty()
        val candidate = CandidateMove(
            move = Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)),
            pointLoss = 0.0,
        )
        val snapshot = MoveAnalysisSnapshot.from(state = state, candidates = listOf(candidate))
        val key = buildTopMoveAnalysisPlan(
            targetState = state,
            engineProfile = EngineProfile(),
            analysisPreset = AnalysisPreset.Lite,
            deep = false,
        ).analysisKey
        val original = GameSessionAnalysisState.reset(
            candidateText = "cached analysis",
            reviewAnalysis = snapshot,
        ).copy(
            candidateMoves = listOf(candidate),
            reviewCandidateMoves = listOf(candidate),
            lastAnalysisKey = key,
        )
        var applied: GameSessionAnalysisState? = null

        runSearchTimeTopMovesResetApplication(
            SearchTimeTopMovesResetRunRequest(
                analysisState = original,
                state = state,
                applyAnalysisState = { analysis -> applied = analysis },
            ),
        )

        assertTrue(applied?.candidateMoves.orEmpty().isEmpty())
        assertTrue(applied?.reviewCandidateMoves.orEmpty().isEmpty())
        assertEquals(0, applied?.reviewAnalysis?.scoredPlayCount)
        assertNull(applied?.lastAnalysisKey)
        assertEquals(
            "Search time changed. Analysis cache will rebuild with the new time cap.",
            applied?.candidateText,
        )
    }
}

private fun topMoveControllerState(
    state: GameState,
    analysisState: GameSessionAnalysisState = GameSessionAnalysisState.empty(state),
    topMovesEnabled: Boolean = true,
): GameSessionControllerState =
    GameSessionControllerState(
        core = GameSessionCoreState(
            gameState = state,
            isGameEnded = false,
            analysisState = analysisState,
            scoreState = GameSessionScoreState.reset(
                scoreText = "score",
                scoreSnapshots = listOf(localScoreSnapshot(state)),
                endgameLog = "endgame",
            ),
            runtimeState = GameSessionRuntimeState(
                playLevel = PlayLevelSetting(),
                engineProfile = EngineProfile(),
                analysisPreset = AnalysisPreset.Lite,
            ),
            moveReviewState = GameSessionMoveReviewState.reset(
                moveReviewText = "review",
                lastMoveText = "none",
            ),
            engineMessage = "engine",
        ),
        settings = GameSessionSettingsState(
            playerSetup = PlayerSetup(),
            autoPlayDelaySetting = AutoPlayDelaySetting.Default,
            searchTimeSettings = SearchTimeSettings(),
            topMovesEnabled = topMovesEnabled,
            boardSize = BoardSize.Nine,
        ),
        benchmark = EngineBenchmarkUiState.initial(
            benchmarkText = "benchmark",
            profile = null,
        ),
        savedSession = SavedSessionUiState(),
        autoAiTurn = AutoAiTurnUiState(),
        positionCacheOptimization = PositionAnalysisCacheOptimizationUiState(),
    )

/** [TopMovesController]를 앱의 배선처럼 묶은 시험용 대국 — 컨트롤러가 쓴 상태를 다음 읽기가 그대로 본다. */
private class TopMovesGame(
    state: GameState,
    topMovesEnabled: Boolean = true,
    analysisState: GameSessionAnalysisState = GameSessionAnalysisState.empty(state),
    onAnalyze: () -> Unit = {},
) {
    var controllerState = topMoveControllerState(state, analysisState, topMovesEnabled)
    var sessionGeneration = 1L
    var isEngineBusy = false
    val launched = mutableListOf<EngineOperationKind>()
    val discards = mutableListOf<EngineOperationResultGuard.Discard>()
    var appliedUpdate: TopMoveAnalysisUpdate? = null

    val controller = TopMovesController(
        engineClient = object : FakeEngineSessionClient() {
            override suspend fun analyzePosition(
                state: GameState,
                limit: AnalysisLimit,
                searchMode: EngineSearchMode,
            ): AnalysisResult {
                onAnalyze()
                return AnalysisResult(
                    status = EngineStatus.ready("analysis complete"),
                    candidates = listOf(CandidateMove(move = Move.Play(StoneColor.Black, BoardCoordinate.fromLabel("E5", BoardSize.Nine)), pointLoss = 0.0)),
                    summary = "raw",
                )
            }
        },
        currentControllerState = { controllerState },
        isGameEnded = { false },
        isEngineReady = { true },
        isEngineBusy = { isEngineBusy },
        isEngineOperationInFlight = { false },
        shouldShowResumePrompt = { false },
        currentPlayerSetup = { PlayerSetup() },
        showMoveReviewEnabled = { false },
        pendingPostUndoEngineSync = { false },
        analysisCacheEnabled = { false },
        cachedResultFor = { null },
        currentGameState = { state },
        currentAnalysisKey = { controllerState.core.analysisState.lastAnalysisKey },
        currentSessionGeneration = { sessionGeneration },
        launchEngineOperation = { operation, block ->
            launched += operation.kind
            runBlocking { block() }
        },
        applyLaunchUpdate = { update -> controllerState = controllerState.withCore(controllerState.core.copy(analysisState = update.analysisState)) },
        applyTopMoveAnalysisUpdate = { update, _ -> appliedUpdate = update },
        putUndoRestoreCache = { _, _ -> },
        putAnalysisCache = { _, _ -> },
        applyFailureDisplay = { failure -> error("not a failure: $failure") },
        appendEngineOperationDiscardLog = { discard -> discards += discard },
        applyShowTopMovesStateUpdate = { update ->
            controllerState = controllerState
                .withCore(controllerState.core.copy(analysisState = update.analysisState))
                .copy(settings = update.settingsState)
        },
        deferredAutomaticAnalysis = TopMoveAnalysisDeferral(),
    )
}

private class FakeTopMoveEngineSessionClient(
    private val result: AnalysisResult? = null,
    private val failure: Throwable? = null,
) : FakeEngineSessionClient() {
    var analyzedState: GameState? = null
        private set
    var analyzedLimit: AnalysisLimit? = null
        private set
    var analyzedSearchMode: EngineSearchMode? = null
        private set

    override suspend fun analyzePosition(
        state: GameState,
        limit: AnalysisLimit,
        searchMode: EngineSearchMode,
    ): AnalysisResult {
        analyzedState = state
        analyzedLimit = limit
        analyzedSearchMode = searchMode
        failure?.let { throw it }
        return result ?: error("not used")
    }
}
