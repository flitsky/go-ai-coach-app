package com.worksoc.goaicoach.application.endgame

import com.worksoc.goaicoach.application.concurrency.runCatchingUnlessCancelled
import com.worksoc.goaicoach.application.diagnostic.DiagnosticEventLogPort
import com.worksoc.goaicoach.application.diagnostic.NoopDiagnosticEventLog
import com.worksoc.goaicoach.application.diagnostic.scoreDisagreementDiagnosticEvent
import com.worksoc.goaicoach.application.time.currentEpochMillis
import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.DeadStoneCleaner
import com.worksoc.goaicoach.shared.domain.DeadStoneCleanupResult
import com.worksoc.goaicoach.shared.domain.DeadStoneDetector
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.describe
import com.worksoc.goaicoach.shared.enginecontract.AnalysisLimit
import com.worksoc.goaicoach.shared.enginecontract.CandidateMove
import com.worksoc.goaicoach.shared.enginecontract.DeadStonesResult
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.enginecontract.EngineStatus
import com.worksoc.goaicoach.shared.enginecontract.FinalScoreResult
import com.worksoc.goaicoach.shared.enginecontract.ScoreEstimate
import com.worksoc.goaicoach.shared.policy.EndgameScoreSelector
import com.worksoc.goaicoach.shared.policy.EndgameScoreSource
import com.worksoc.goaicoach.shared.scoring.BoardScorer
import kotlinx.coroutines.TimeoutCancellationException

/** 계가를 돕는 심판(엔진). ⚠️ 어느 호출이든 실패할 수 있다 — 결과를 지키는 것은 [resolveAiEndgame]이다. */
interface EndgameJudgeGateway {
    /** 심판 앞에 판을 놓는다 — 물어보기 전에, 그리고 앞 물음이 실패한 뒤에(판을 잃었을 수 있다) 다시. */
    suspend fun placeBoard(state: GameState)
    suspend fun configure(profile: EngineProfile): EngineStatus
    suspend fun deadStones(): DeadStonesResult
    suspend fun estimateScore(limit: AnalysisLimit): ScoreEstimate
    suspend fun scoreFinal(): FinalScoreResult
}

data class AiEndgameResolution(
    val cleanup: DeadStoneCleanupResult,
    val finalScore: FinalScoreResult,
    val scoreSource: EndgameScoreSource,
    val localFinalScore: FinalScoreResult,
    val deadStonesResult: DeadStonesResult?,
    val deadStonesError: String?,
    val locallyInferredDeadStones: List<BoardCoordinate>,
    val engineScoreEstimate: ScoreEstimate?,
    val engineScoreEstimateError: String?,
    val engineFinalScore: FinalScoreResult?,
    val engineFinalScoreError: String?,
    val engineFinalScoreSkippedReason: String? = null,
    val prePassCandidates: List<CandidateMove>,
    val timings: EndgameResolutionTimings = EndgameResolutionTimings(),
) {
    fun toEngineMessage(): String =
        buildString {
            if (cleanup.removedCount > 0) {
                append("Dead-stone cleanup removed ${cleanup.removedCount} stone(s). ")
            } else {
                append("Dead-stone cleanup found no stones to remove. ")
            }
            append(finalScore.status.message)
            if (scoreSource == EndgameScoreSource.UnsettledEngineEstimate) {
                append("\nShowing uncertain KataGo estimate because local area final disagrees with engine evaluation.")
            }
            if (scoreSource == EndgameScoreSource.UnsettledPrePassTopMoveEstimate) {
                append("\nShowing uncertain pre-pass Top Moves estimate because pass/pass final disagrees with the best pre-pass continuation.")
            }
            engineFinalScore?.let { append("\nDiagnostic KataGo final_score: ${it.rawScore}") }
            deadStonesError?.let { append("\nDead-stone status failed: $it") }
            engineScoreEstimateError?.let { append("\nEndgame estimate failed: $it") }
            engineFinalScoreError?.let { append("\nDiagnostic final_score failed: $it") }
        }

    fun toCandidateText(): String =
        when {
            cleanup.removedCount > 0 ->
                "Game ended after pass/pass. Removed ${cleanup.removedCount} engine-marked dead stone(s)."

            scoreSource == EndgameScoreSource.UnsettledEngineEstimate ->
                "Game ended after pass/pass, but the board looks unsettled. Showing KataGo estimate instead of raw local area."

            scoreSource == EndgameScoreSource.UnsettledPrePassTopMoveEstimate ->
                "Game ended after pass/pass, but pre-pass Top Moves indicated a better cleanup/continuation. Showing uncertain pre-pass estimate."

            else ->
                "Game ended after pass/pass. KataGo did not mark dead stones for removal."
        }

    fun toLogDetail(originalState: GameState): String =
        buildString {
            appendLine("lastMove=${originalState.moves.lastOrNull()?.describe(originalState.boardSize) ?: "None"}")
            appendLine("timingSummary=${timings.summary()}")
            appendLine("assistantJudgeDeadStonesTimeCapMs=${timings.assistantJudgeDeadStonesTimeCapMs ?: "none"}")
            appendLine("assistantJudgeFinalScoreTimeCapMs=${timings.assistantJudgeFinalScoreTimeCapMs ?: "none"}")
            appendLine("assistantJudgeTotalTimeCapMs=${timings.assistantJudgeTotalTimeCapMs ?: "none"}")
            appendLine("syncReplayMs=${timings.syncReplayMs ?: "unknown"}")
            appendLine("deadStonesMs=${timings.deadStonesMs}")
            appendLine("localDeadStoneDetectionMs=${timings.localDeadStoneDetectionMs}")
            appendLine("localCleanupScoringMs=${timings.localCleanupScoringMs}")
            appendLine("engineEstimateMs=${timings.engineEstimateMs}")
            appendLine("scoreSelectionMs=${timings.scoreSelectionMs}")
            appendLine("diagnosticFinalScoreMs=${timings.diagnosticFinalScoreMs}")
            appendLine("resolverTotalMs=${timings.resolverTotalMs}")
            appendLine("totalWithSyncReplayMs=${timings.totalWithSyncReplayMs ?: "unknown"}")
            appendLine("originalStoneCount=${originalState.stones.size}")
            appendLine("cleanedStoneCount=${cleanup.state.stones.size}")
            appendLine("deadStoneStatus=${deadStonesResult?.summary ?: "failed"}")
            appendLine("deadStoneError=${deadStonesError ?: "none"}")
            appendLine("locallyInferredDeadStones=${locallyInferredDeadStones.toCoordinateLogText(originalState.boardSize)}")
            appendLine("removedStones=${cleanup.removedStones.toLogText(originalState.boardSize)}")
            appendLine("displayScoreSource=$scoreSource")
            appendLine("localAreaAfterCleanup=${localFinalScore.rawScore}")
            appendLine("prePassTopMoves=${prePassCandidates.take(8).toCandidateLogText(originalState.boardSize)}")
            appendLine("engineEstimateWhiteLead=${engineScoreEstimate?.whiteScoreLead ?: "none"}")
            appendLine("engineEstimateWhiteWinRate=${engineScoreEstimate?.whiteWinRate ?: "none"}")
            appendLine("engineEstimateError=${engineScoreEstimateError ?: "none"}")
            appendLine("diagnosticKataGoFinalScore=${engineFinalScore?.rawScore ?: "none"}")
            appendLine("diagnosticKataGoFinalScoreError=${engineFinalScoreError ?: "none"}")
            appendLine("diagnosticKataGoFinalScoreSkipped=${engineFinalScoreSkippedReason ?: "none"}")
        }.trim()
}

data class EndgameResolutionTimings(
    val assistantJudgeDeadStonesTimeCapMs: Long? = null,
    val assistantJudgeFinalScoreTimeCapMs: Long? = null,
    val syncReplayMs: Long? = null,
    val deadStonesMs: Long = 0L,
    val localDeadStoneDetectionMs: Long = 0L,
    val localCleanupScoringMs: Long = 0L,
    val engineEstimateMs: Long = 0L,
    val scoreSelectionMs: Long = 0L,
    val diagnosticFinalScoreMs: Long = 0L,
    val resolverTotalMs: Long = 0L,
) {
    val totalWithSyncReplayMs: Long?
        get() = syncReplayMs?.let { it + resolverTotalMs }

    val assistantJudgeTotalTimeCapMs: Long?
        get() = listOfNotNull(
            assistantJudgeDeadStonesTimeCapMs,
            assistantJudgeFinalScoreTimeCapMs,
        ).takeIf { caps -> caps.isNotEmpty() }?.sum()

    fun summary(): String =
        "assistantJudgeDeadStonesTimeCapMs=${assistantJudgeDeadStonesTimeCapMs ?: "none"} " +
            "assistantJudgeFinalScoreTimeCapMs=${assistantJudgeFinalScoreTimeCapMs ?: "none"} " +
            "assistantJudgeTotalTimeCapMs=${assistantJudgeTotalTimeCapMs ?: "none"} " +
            "syncReplayMs=${syncReplayMs ?: "unknown"} " +
            "deadStonesMs=$deadStonesMs " +
            "localDetectMs=$localDeadStoneDetectionMs " +
            "localCleanupScoreMs=$localCleanupScoringMs " +
            "estimateMs=$engineEstimateMs " +
            "scoreSelectMs=$scoreSelectionMs " +
            "finalScoreMs=$diagnosticFinalScoreMs " +
            "resolverTotalMs=$resolverTotalMs " +
            "totalWithSyncMs=${totalWithSyncReplayMs ?: "unknown"}"
}

suspend fun resolveAiEndgame(
    judgeGateway: EndgameJudgeGateway,
    originalState: GameState,
    estimateLimit: AnalysisLimit,
    prePassCandidates: List<CandidateMove> = emptyList(),
    assistantJudgeDeadStonesProfile: EngineProfile? = null,
    assistantJudgeFinalScoreProfile: EngineProfile? = null,
    runDiagnosticFinalScore: Boolean = true,
    diagnosticEventLog: DiagnosticEventLogPort = NoopDiagnosticEventLog,
): AiEndgameResolution {
    // This resolver composes raw engine primitives and local scoring. It is not
    // the product SLA boundary by itself. Default pass/pass UX should call this
    // through the assistant-judge policy: short caps per raw endgame command
    // even if the user's normal search-time cap is off. Unbounded chief-judge
    // analysis is allowed only after an explicit user objection, isolated by
    // match/session generation or a separate engine worker so New Game/Undo
    // cannot receive a stale result.
    val resolverStartMillis = currentEpochMillis()
    val judge = EndgameJudge(judgeGateway, originalState)
    judge.placeBoard()
    val syncReplayMs = currentEpochMillis() - resolverStartMillis

    val deadStonesStartMillis = currentEpochMillis()
    val deadStonesAnswer = judge.ask {
        assistantJudgeDeadStonesProfile?.let { profile -> configure(profile) }
        deadStones()
    }
    val deadStonesResult = deadStonesAnswer.getOrNull()
    val deadStonesError = deadStonesAnswer.errorTextOrNull()
    val deadStonesMs = currentEpochMillis() - deadStonesStartMillis

    val localDetectStartMillis = currentEpochMillis()
    val locallyInferredDeadStones = DeadStoneDetector.capturableDeadStones(originalState)
    val localDeadStoneDetectionMs = currentEpochMillis() - localDetectStartMillis

    val localCleanupStartMillis = currentEpochMillis()
    val cleanup = DeadStoneCleaner.apply(
        state = originalState,
        deadStoneCoordinates = deadStonesResult?.coordinates.orEmpty() + locallyInferredDeadStones,
    )
    val localFinalScore = BoardScorer.score(cleanup.state)
    val localCleanupScoringMs = currentEpochMillis() - localCleanupStartMillis

    val engineEstimateStartMillis = currentEpochMillis()
    val engineScoreEstimateAnswer = judge.ask { estimateScore(estimateLimit) }
    val engineScoreEstimate = engineScoreEstimateAnswer.getOrNull()
    val engineScoreEstimateError = engineScoreEstimateAnswer.errorTextOrNull()
    val engineEstimateMs = currentEpochMillis() - engineEstimateStartMillis

    val scoreSelectionStartMillis = currentEpochMillis()
    val scoreSelection = EndgameScoreSelector.selectDisplayScore(
        cleanup = cleanup,
        isCleanupJudgedByEngine = deadStonesResult != null,
        localScore = localFinalScore,
        engineEstimate = engineScoreEstimate,
        prePassCandidates = prePassCandidates,
    )
    val scoreSelectionMs = currentEpochMillis() - scoreSelectionStartMillis

    var engineFinalScore: FinalScoreResult? = null
    var engineFinalScoreError: String? = null
    var engineFinalScoreSkippedReason: String? = null
    val finalScoreStartMillis = currentEpochMillis()
    if (!runDiagnosticFinalScore) {
        engineFinalScoreSkippedReason = "skipped-by-assistant-judge-sla"
    } else if (judge.hasFailed) {
        // 진단용이라 결과를 바꾸지 않는다 — 이미 실패한 엔진을 이것 때문에 또 기다리게 하지 않는다.
        engineFinalScoreSkippedReason = "skipped-after-judge-failure"
    } else {
        val finalScoreAnswer = judge.ask {
            assistantJudgeFinalScoreProfile?.let { profile -> configure(profile) }
            scoreFinal()
        }
        engineFinalScore = finalScoreAnswer.getOrNull()
        engineFinalScoreError = finalScoreAnswer.errorTextOrNull()
    }
    val diagnosticFinalScoreMs = currentEpochMillis() - finalScoreStartMillis

    val timings = EndgameResolutionTimings(
        assistantJudgeDeadStonesTimeCapMs = assistantJudgeDeadStonesProfile?.analysisLimit?.timeMillis,
        assistantJudgeFinalScoreTimeCapMs = assistantJudgeFinalScoreProfile?.analysisLimit?.timeMillis,
        syncReplayMs = syncReplayMs,
        deadStonesMs = deadStonesMs,
        localDeadStoneDetectionMs = localDeadStoneDetectionMs,
        localCleanupScoringMs = localCleanupScoringMs,
        engineEstimateMs = engineEstimateMs,
        scoreSelectionMs = scoreSelectionMs,
        diagnosticFinalScoreMs = diagnosticFinalScoreMs,
        resolverTotalMs = currentEpochMillis() - resolverStartMillis - syncReplayMs,
    )

    val engineScore = engineFinalScore
    if (engineScore != null) {
        if (localFinalScore.rawScore != engineScore.rawScore) {
            diagnosticEventLog.append(
                scoreDisagreementDiagnosticEvent(
                    engineFinalScore = engineScore.rawScore,
                    localScore = localFinalScore.rawScore,
                    source = scoreSelection.source.name,
                )
            )
        }
    }

    return AiEndgameResolution(
        cleanup = cleanup,
        finalScore = scoreSelection.displayScore,
        scoreSource = scoreSelection.source,
        localFinalScore = localFinalScore,
        deadStonesResult = deadStonesResult,
        deadStonesError = deadStonesError,
        locallyInferredDeadStones = locallyInferredDeadStones,
        engineScoreEstimate = engineScoreEstimate,
        engineScoreEstimateError = engineScoreEstimateError,
        engineFinalScore = engineFinalScore,
        engineFinalScoreError = engineFinalScoreError,
        engineFinalScoreSkippedReason = engineFinalScoreSkippedReason,
        prePassCandidates = prePassCandidates,
        timings = timings,
    )
}

/**
 * 심판에게 묻는 한 자리 — **실패해도 계가는 계속된다**. 결과의 바닥은 늘 로컬 계가이고 엔진은 그것을 더 낫게 할 뿐이다.
 *
 * - **엔진이 도중에 내려갔으면**(「엔진 다시 시작하기」 · OS가 죽임) 새 엔진에 판을 다시 놓고 같은 것을 **한 번 더** 묻는다. 다시
 *   시작한 엔진은 멀쩡하므로, 여기서 포기하면 사석이 그대로 선 판을 계가한다.
 * - **시간 초과면 다시 묻지 않는다** — 한 번 더 기다려도 같을 일이다. 다음 물음은 판을 다시 놓고 묻는다(시간 초과는 엔진을 내린다).
 * - **판을 놓지 못하면 더 묻지 않는다** — 없는 엔진을 물음마다 마감까지 기다리면 사용자는 결과를 몇 분 뒤에 본다.
 */
private class EndgameJudge(
    private val gateway: EndgameJudgeGateway,
    private val state: GameState,
) {
    private var isBoardPlaced = false
    private var unavailable: Throwable? = null

    var hasFailed = false
        private set

    suspend fun placeBoard() {
        onceMoreIfTheEngineWentDown { gateway.placeBoard(state) }
            .onSuccess { isBoardPlaced = true }
            .onFailure { failure -> unavailable = failure }
    }

    suspend fun <T> ask(question: suspend EndgameJudgeGateway.() -> T): Result<T> =
        onceMoreIfTheEngineWentDown {
            if (!isBoardPlaced && unavailable == null) placeBoard()
            unavailable?.let { failure -> throw failure }
            gateway.question()
        }

    private suspend fun <T> onceMoreIfTheEngineWentDown(attempt: suspend () -> T): Result<T> {
        val first = attemptOnce(attempt)
        val failure = first.exceptionOrNull()
        return if (failure == null || failure is TimeoutCancellationException || unavailable != null) first else attemptOnce(attempt)
    }

    private suspend fun <T> attemptOnce(attempt: suspend () -> T): Result<T> =
        runCatchingUnlessCancelled(attempt).onFailure {
            hasFailed = true
            isBoardPlaced = false
        }
}

private fun Result<*>.errorTextOrNull(): String? =
    exceptionOrNull()?.let { failure -> failure.message ?: "Unknown error" }
