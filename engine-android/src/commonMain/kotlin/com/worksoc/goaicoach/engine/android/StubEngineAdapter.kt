package com.worksoc.goaicoach.engine.android

import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.domain.allCoordinates
import com.worksoc.goaicoach.shared.domain.describe
import com.worksoc.goaicoach.shared.enginecontract.AnalysisLimit
import com.worksoc.goaicoach.shared.enginecontract.AnalysisResult
import com.worksoc.goaicoach.shared.enginecontract.CandidateMove
import com.worksoc.goaicoach.shared.enginecontract.CandidateMoveSource
import com.worksoc.goaicoach.shared.enginecontract.DeadStonesResult
import com.worksoc.goaicoach.shared.enginecontract.EngineCoreApi
import com.worksoc.goaicoach.shared.enginecontract.EngineMode
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.enginecontract.EngineStatus
import com.worksoc.goaicoach.shared.enginecontract.FinalScoreResult
import com.worksoc.goaicoach.shared.enginecontract.MoveResult
import com.worksoc.goaicoach.shared.enginecontract.OwnershipEstimate
import com.worksoc.goaicoach.shared.enginecontract.ScoreEstimate
import com.worksoc.goaicoach.shared.scoring.BoardScorer

internal class StubEngineAdapter : EngineCoreApi {
    private var boardSize: BoardSize = BoardSize.Nine
    private var ruleset: Ruleset = Ruleset.Japanese
    private var initialized: Boolean = false
    private var handicapCount: Int = 0
    private var komi: Double = 6.5
    private var nextPlayer: StoneColor = StoneColor.Black
    // 기본값이 Unknown이 됐으므로 스텁임을 **명시**한다 — 예전에는 기본값에 기대고 있었다.
    private var profile: EngineProfile = EngineProfile(mode = EngineMode.Stub, name = "stub")
    private val occupied = linkedSetOf<BoardCoordinate>()
    private val playedMoves = mutableListOf<Move>()

    // newGame() 또는 syncStaticPosition()이 세운 "이 시점의 시작 국면". playedMoves는 그 위에
    // 쌓인 수다. 정적 국면은 수순이 없으므로 이 base 없이는 재현할 방법이 아예 없다.
    private var baseState: GameState = GameState.empty()

    override suspend fun initialize(profile: EngineProfile): EngineStatus {
        initialized = true
        this.profile = profile
        return EngineStatus.ready(
            "Stub engine ready: ${profile.describe()}",
        )
    }

    override suspend fun configure(profile: EngineProfile): EngineStatus {
        ensureInitialized()
        this.profile = profile
        return EngineStatus.ready("Stub engine configured: ${profile.describe()}")
    }

    override suspend fun newGame(
        boardSize: BoardSize,
        ruleset: Ruleset,
        handicapCount: Int,
        komi: Double,
    ): EngineStatus {
        ensureInitialized()
        this.boardSize = boardSize
        this.ruleset = ruleset
        this.handicapCount = handicapCount
        this.komi = komi
        nextPlayer = if (handicapCount > 0) StoneColor.White else StoneColor.Black
        baseState = GameState.withHandicap(boardSize, ruleset, handicapCount, komi)
        playedMoves.clear()
        rebuildOccupiedFromHistory()
        return EngineStatus.ready("New ${boardSize.value}x${boardSize.value} ${ruleset.scoringLabel} game")
    }

    /**
     * 스텁도 **정적 국면을 진짜로 받아들인다** — 예전에는 [EngineCoreApi]의 기본 구현에 기대
     * "동기화했다"고 대답만 하고 판은 빈 채로 뒀다(refactor backlog #20). 그 상태로
     * [genMove]를 부르면 **이미 돌이 놓인 자리를 골라 돌려줬다.**
     */
    override suspend fun syncStaticPosition(state: GameState): EngineStatus {
        ensureInitialized()
        boardSize = state.boardSize
        ruleset = state.ruleset
        handicapCount = state.handicapCount
        komi = state.komi
        nextPlayer = state.nextPlayer
        // 넘어온 국면 자체가 새 시작점이다. 수순은 이미 stones에 반영돼 있으므로 다시 두지 않는다.
        baseState = state.copy(moves = emptyList())
        playedMoves.clear()
        rebuildOccupiedFromHistory()
        return EngineStatus.ready(
            "Stub static position synced: ${state.stones.size} stone(s), ${state.nextPlayer.label} to play",
        )
    }

    override suspend fun playMove(move: Move): EngineStatus {
        ensureInitialized()
        if (move is Move.Play) {
            occupied += move.coordinate
        }
        playedMoves += move
        if (move is Move.Play || move is Move.Pass) {
            nextPlayer = move.player.opponent
        }
        return EngineStatus.ready("Accepted ${move.describe(boardSize)}")
    }

    override suspend fun genMove(player: StoneColor): MoveResult {
        ensureInitialized()
        check(player == nextPlayer) { "Expected ${nextPlayer.label}, got ${player.label}" }
        val coordinate = chooseCoordinate()
        occupied += coordinate
        val move = Move.Play(player, coordinate)
        playedMoves += move
        nextPlayer = player.opponent
        return MoveResult(
            status = EngineStatus.ready("Generated ${move.describe(boardSize)}"),
            move = move,
            summary = "Deterministic stub move using ${profile.difficulty.label}; no KataGo analysis has run yet.",
        )
    }

    override suspend fun undoMove(): EngineStatus {
        ensureInitialized()
        val removed = playedMoves.removeLastOrNull()
            ?: return EngineStatus.ready("Stub engine has no move to undo.")
        rebuildOccupiedFromHistory()
        nextPlayer = removed.player
        return EngineStatus.ready("Stub engine undid ${removed.describe(boardSize)}")
    }

    override suspend fun analyze(limit: AnalysisLimit): AnalysisResult {
        ensureInitialized()
        val candidates = priorityCoordinates()
            .asSequence()
            .filter { it !in occupied }
            .take(limit.candidateCount)
            .mapIndexed { index, coordinate ->
                CandidateMove(
                    move = Move.Play(nextPlayer, coordinate),
                    winRate = 0.51 - index * 0.02,
                    scoreLead = (0.8 - index * 0.3).let { lead -> if (nextPlayer == StoneColor.White) lead else -lead },
                    pointLoss = index * 0.3,
                    visits = (limit.visits / (index + 1)).coerceAtLeast(1),
                    engineOrder = index,
                    source = CandidateMoveSource.Stub,
                    note = if (index == 0) "Stub best candidate" else "Stub candidate ${index + 1}",
                )
            }
            .toList()

        return AnalysisResult(
            status = EngineStatus.ready("Analysis stub complete with ${limit.visits} visits"),
            candidates = candidates,
            summary = "Stub analysis response shaped like a future KataGo result. Profile=${profile.difficulty.label}, candidates=${candidates.size}.",
        )
    }

    override suspend fun estimateScore(limit: AnalysisLimit): ScoreEstimate {
        ensureInitialized()
        val score = localScore()
        val blackArea = score.blackArea ?: 0.0
        // 합계에서 덤과 접바둑 보정(#89)을 빼야 판 위 백 영역만 남는다.
        val whiteArea = (score.whiteAreaWithKomi ?: 0.0) - (score.komi ?: 0.0) - score.whiteHandicapBonus
        val whiteLead = (score.whiteAreaWithKomi ?: 0.0) - blackArea
        val boardPoints = boardSize.value * boardSize.value
        val unclear = (boardPoints - blackArea.toInt() - whiteArea.toInt()).coerceAtLeast(0)
        return ScoreEstimate(
            status = EngineStatus.ready("Stub local score estimate complete."),
            whiteWinRate = if (whiteLead >= 0.0) 0.55 else 0.45,
            whiteScoreLead = whiteLead,
            ownership = OwnershipEstimate(
                blackLikelyPoints = blackArea.toInt(),
                whiteLikelyPoints = whiteArea.toInt(),
                neutralOrUnclearPoints = unclear,
                threshold = 1.0,
            ),
            summary = "Stub estimate uses local area projection; it is not engine analysis.",
        )
    }

    override suspend fun scoreFinal(): FinalScoreResult {
        ensureInitialized()
        return localScore()
    }

    override suspend fun deadStones(): DeadStonesResult {
        ensureInitialized()
        return DeadStonesResult(
            status = EngineStatus.ready("Stub engine has no dead-stone status."),
            coordinates = emptyList(),
            summary = "Stub engine does not infer dead stones.",
        )
    }

    override suspend fun stop(): EngineStatus {
        initialized = false
        occupied.clear()
        playedMoves.clear()
        return EngineStatus.stopped("Stub engine stopped")
    }

    // Purely in-memory and single-threaded — there is no process/transport that
    // can wedge, so manual recovery has nothing to do here.
    override fun forceReset() = Unit

    private fun ensureInitialized() {
        check(initialized) { "EngineCoreApi must be initialized before use" }
    }

    private fun chooseCoordinate(): BoardCoordinate {
        return priorityCoordinates().firstOrNull { it !in occupied }
            ?: error("No open coordinates remain on ${boardSize.value}x${boardSize.value}")
    }

    private fun rebuildOccupiedFromHistory() {
        occupied.clear()
        occupied += baseState.stones.keys
        for (move in playedMoves) {
            if (move is Move.Play) {
                occupied += move.coordinate
            }
        }
    }

    // playedMoves를 baseState 위에 쌓아 현재 국면을 만든다 — 정적 국면으로 동기화된 뒤에는
    // 수순만으로 판을 재현할 수 없기 때문이다(돌은 있는데 수순이 없다).
    private fun localScore(): FinalScoreResult =
        BoardScorer.score(playedMoves.fold(baseState) { state, move -> state.play(move) })

    private fun priorityCoordinates(): List<BoardCoordinate> {
        val last = boardSize.value - 1
        val center = boardSize.value / 2
        val star = when (boardSize.value) {
            9 -> listOf(
                BoardCoordinate(4, 4),
                BoardCoordinate(2, 2),
                BoardCoordinate(2, 6),
                BoardCoordinate(6, 2),
                BoardCoordinate(6, 6),
            )

            13 -> listOf(
                BoardCoordinate(6, 6),
                BoardCoordinate(3, 3),
                BoardCoordinate(3, 9),
                BoardCoordinate(9, 3),
                BoardCoordinate(9, 9),
            )

            19 -> listOf(
                BoardCoordinate(9, 9),
                BoardCoordinate(3, 3),
                BoardCoordinate(3, 9),
                BoardCoordinate(3, 15),
                BoardCoordinate(9, 3),
                BoardCoordinate(9, 15),
                BoardCoordinate(15, 3),
                BoardCoordinate(15, 9),
                BoardCoordinate(15, 15),
            )

            else -> listOf(BoardCoordinate(center, center))
        }
        val corners = listOf(
            BoardCoordinate(0, 0),
            BoardCoordinate(0, last),
            BoardCoordinate(last, 0),
            BoardCoordinate(last, last),
        )
        val sideCenters = listOf(
            BoardCoordinate(0, center),
            BoardCoordinate(center, 0),
            BoardCoordinate(center, last),
            BoardCoordinate(last, center),
        )
        val remaining = boardSize.allCoordinates().toList()
        val profileOrdered = when (profile.difficulty) {
            com.worksoc.goaicoach.shared.enginecontract.DifficultyProfile.Beginner -> corners + sideCenters + star + remaining
            com.worksoc.goaicoach.shared.enginecontract.DifficultyProfile.Casual -> sideCenters + star + corners + remaining
            com.worksoc.goaicoach.shared.enginecontract.DifficultyProfile.Intermediate -> star + sideCenters + corners + remaining
            com.worksoc.goaicoach.shared.enginecontract.DifficultyProfile.Strong -> star + corners + sideCenters + remaining
            com.worksoc.goaicoach.shared.enginecontract.DifficultyProfile.FullAnalysis -> star + corners + sideCenters + remaining
        }
        return profileOrdered.distinct()
    }

    private fun EngineProfile.describe(): String =
        "${difficulty.label}, visits=${analysisLimit.visits}, time=${analysisLimit.timeMillis ?: "none"}ms, mode=$mode"
}
