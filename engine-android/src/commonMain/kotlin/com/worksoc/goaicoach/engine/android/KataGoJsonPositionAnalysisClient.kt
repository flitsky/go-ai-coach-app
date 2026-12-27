package com.worksoc.goaicoach.engine.android

import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.LegalMoveGenerator
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.allCoordinates
import com.worksoc.goaicoach.shared.enginecontract.AnalysisLimit
import com.worksoc.goaicoach.shared.enginecontract.AnalysisResult
import com.worksoc.goaicoach.shared.enginecontract.CandidateMove
import com.worksoc.goaicoach.shared.enginecontract.EngineStatus
import com.worksoc.goaicoach.shared.enginecontract.searchTimeoutMillisFor
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject

internal class KataGoJsonPositionAnalysisClient(
    private val sendAnalysisQuery: suspend (query: JsonObject, timeoutMillis: Long) -> String,
    private val buildAnalysisQuery: (
        limit: AnalysisLimit,
        refineMove: Move.Play?,
        includePolicyOverride: Boolean?,
    ) -> JsonObject,
    private val contextProvider: () -> KataGoAnalysisContext,
) {
    suspend fun analyze(
        effectiveLimit: AnalysisLimit,
        candidateCount: Int,
    ): AnalysisResult {
        val context = contextProvider()
        val startedAt = TimeSource.Monotonic.markNow()
        val response = sendAnalysisQuery(
            buildAnalysisQuery(effectiveLimit, null, null),
            searchTimeoutMillisFor(effectiveLimit.timeMillis),
        )
        val elapsedMs = startedAt.elapsedNow().inWholeMilliseconds
        val rootVisits = KataGoJsonAnalysisParser.parseRootVisits(response)
        val searchedCandidates = KataGoJsonAnalysisParser.parseCandidates(
            response = response,
            player = context.nextPlayer,
            boardSize = context.boardSize,
            maxCandidates = candidateCount,
        )
        val currentState = context.replayState()
        val legalCoordinates = LegalMoveGenerator
            .legalPlayCoordinates(currentState, context.nextPlayer)
            .toSet()
        val illegalCoordinates = context.boardSize.allCoordinates().toSet() - legalCoordinates
        val searchedCoordinates = searchedCandidates.playCoordinates()
        val policyCandidates = if (effectiveLimit.includePolicy) {
            KataGoJsonAnalysisParser.parsePolicyCandidates(
                response = response,
                player = context.nextPlayer,
                boardSize = context.boardSize,
                maxCandidates = candidateCount,
                excludedCoordinates = searchedCoordinates + illegalCoordinates,
            )
        } else {
            emptyList()
        }
        val referenceScoreLead = KataGoJsonAnalysisParser.parseRootWhiteScoreLead(response)
        // 탐색 후보만으로 칸이 다 찼으면 보충 후보를 재지 않는다 — 재 봐야 아래 `take`가 버리고, 사용자는 쿼리 하나를 더 기다린다.
        val refinedCandidates = if (
            referenceScoreLead == null || effectiveLimit.refinePolicyMoves <= 0 || searchedCandidates.size >= candidateCount
        ) {
            emptyList()
        } else {
            refineJsonPolicyCandidates(
                policyCandidates = policyCandidates,
                referenceScoreLead = referenceScoreLead,
                maxCandidates = candidateCount,
                refineBudget = effectiveLimit.refinePolicyMoves,
            )
        }
        val refinedCoordinates = refinedCandidates.playCoordinates()
        val candidates = (
            searchedCandidates +
                refinedCandidates +
                policyCandidates.filterNot { candidate ->
                    (candidate.move as? Move.Play)?.coordinate in refinedCoordinates
                }
            )
            .take(candidateCount)
        val scoredCount = candidates.count { it.pointLoss != null }
        val policyOnlyCount = candidates.count { it.pointLoss == null && it.policyPrior != null }
        return AnalysisResult(
            status = EngineStatus.ready(
                "KataGo JSON analysis complete for ${context.nextPlayer.label}: $scoredCount/$candidateCount scored candidate(s)",
            ),
            candidates = candidates,
            summary = buildJsonAnalysisSummary(
                effectiveLimit = effectiveLimit,
                rootVisits = rootVisits,
                elapsedMs = elapsedMs,
                scoredCount = scoredCount,
                policyOnlyCount = policyOnlyCount,
                refinedCount = refinedCandidates.size,
            ),
            rootVisits = rootVisits,
            elapsedMillis = elapsedMs,
        )
    }

    private suspend fun refineJsonPolicyCandidates(
        policyCandidates: List<CandidateMove>,
        referenceScoreLead: Double,
        maxCandidates: Int,
        refineBudget: Int,
    ): List<CandidateMove> {
        val refineCount = (maxCandidates / JsonRefineCandidateDivisor)
            .coerceIn(0, refineBudget)
        if (refineCount <= 0) {
            return emptyList()
        }

        val context = contextProvider()
        return policyCandidates
            .asSequence()
            .mapNotNull { candidate ->
                val move = candidate.move as? Move.Play ?: return@mapNotNull null
                move to candidate.policyPrior
            }
            .take(refineCount)
            .toList()
            .mapNotNull { (move, policyPrior) ->
                try {
                    val response = sendAnalysisQuery(
                        buildAnalysisQuery(JsonRefineLimit, move, false),
                        searchTimeoutMillisFor(JsonRefineLimit.timeMillis),
                    )
                    KataGoJsonAnalysisParser.parseRefinedCandidate(
                        response = response,
                        player = context.nextPlayer,
                        move = move,
                        referenceScoreLead = referenceScoreLead,
                        policyPrior = policyPrior,
                    )
                } catch (stopped: CancellationException) {
                    // 부른 쪽이 취소했으면 그대로 멈춘다. 이 쿼리만 시간 초과한 것이면 보충 후보 하나를 못 잰 것뿐이다.
                    currentCoroutineContext().ensureActive()
                    null
                } catch (_: Exception) {
                    null
                }
            }
    }

    private fun List<CandidateMove>.playCoordinates(): Set<BoardCoordinate> =
        mapNotNull { candidate -> (candidate.move as? Move.Play)?.coordinate }
            .toSet()

    private fun buildJsonAnalysisSummary(
        effectiveLimit: AnalysisLimit,
        rootVisits: Int?,
        elapsedMs: Long,
        scoredCount: Int,
        policyOnlyCount: Int,
        refinedCount: Int,
    ): String {
        val fillStatus = when {
            rootVisits == null -> "UNKNOWN"
            rootVisits < effectiveLimit.visits -> "SHORT"
            else -> "OK"
        }
        return buildString {
            append("KataGo JSON analysis with ${effectiveLimit.visits} visits / ${effectiveLimit.timeMillis ?: 0}ms.")
            append(" Visit diagnostics: request=${effectiveLimit.visits}, root=${rootVisits ?: "none"}, elapsedMs=$elapsedMs, timeCapMs=${effectiveLimit.timeMillis ?: "none"}, fill=$fillStatus.")
            append(" Returned $scoredCount scored, $policyOnlyCount policy-only candidate(s); refined $refinedCount/${effectiveLimit.refinePolicyMoves} policy move(s).")
        }
    }

    private companion object {
        private const val JsonRefineCandidateDivisor = 4
        private val JsonRefineLimit = AnalysisLimit(
            visits = 8,
            includePolicy = false,
            refinePolicyMoves = 0,
            minVisitsPerCandidate = 0,
            minTimeMillis = null,
        )
    }
}
