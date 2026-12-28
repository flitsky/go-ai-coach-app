package com.worksoc.goaicoach.application.savedgame

import com.worksoc.goaicoach.application.contract.RuntimePlayLevelSelection
import com.worksoc.goaicoach.application.contract.selectRuntimePlayLevel
import com.worksoc.goaicoach.application.engine.localScoreSnapshot
import com.worksoc.goaicoach.application.score.FinalScoreDisplayPlan
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.describe
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.policy.MoveAnalysisSnapshot
import com.worksoc.goaicoach.shared.policy.PlayLevelSetting
import com.worksoc.goaicoach.shared.policy.SearchTimeSettings
import com.worksoc.goaicoach.shared.scoring.ScoreSnapshot

data class SavedGameRestorePlan(
    val gameState: GameState,
    val playerSetup: PlayerSetup,
    val runtime: RuntimePlayLevelSelection,
    val topMovesEnabled: Boolean,
    val candidateText: String,
    val reviewAnalysis: MoveAnalysisSnapshot,
    val scoreText: String,
    val scoreSnapshots: List<ScoreSnapshot>,
    val moveReviewText: String,
    val lastMoveText: String,
    val endgameLog: String,
    val engineMessage: String,
    /** [SavedGameSnapshot.inheritedMoves] 그대로. */
    val inheritedMoves: List<Move>? = null,
)

internal sealed class SavedGameRestoreRequestPlan {
    data class ShowMessage(val message: String) : SavedGameRestoreRequestPlan()
    data class Restore(
        val restore: SavedGameRestorePlan,
        val syncEngineAfterRestore: Boolean,
    ) : SavedGameRestoreRequestPlan()
}

internal fun buildSavedGameRestorePlan(
    snapshot: SavedGameSnapshot,
    currentProfile: EngineProfile,
    defaultPlayLevel: PlayLevelSetting,
    searchTimeSettings: SearchTimeSettings = SearchTimeSettings(),
): SavedGameRestorePlan {
    val state = snapshot.gameState
    val runtime = selectRuntimePlayLevel(
        setup = snapshot.playerSetup,
        nextPlayer = state.nextPlayer,
        currentProfile = currentProfile,
        defaultPlayLevel = defaultPlayLevel,
        searchTimeSettings = searchTimeSettings,
    )
    return SavedGameRestorePlan(
        gameState = state,
        playerSetup = snapshot.playerSetup,
        runtime = runtime,
        topMovesEnabled = snapshot.topMovesEnabled,
        candidateText = "Restored previous game. Analysis cache will rebuild.",
        reviewAnalysis = MoveAnalysisSnapshot.empty(state),
        scoreText = "Score estimate not current.",
        scoreSnapshots = snapshot.scoreSnapshots.takeIf { it.isNotEmpty() } ?: listOf(localScoreSnapshot(state)),
        moveReviewText = "Move review restored after app restart; pre-move analysis cache will rebuild.",
        lastMoveText = state.moves.lastOrNull()?.describe(state.boardSize) ?: "None",
        endgameLog = "No endgame result recorded after restore.",
        engineMessage = "Previous game restored at move ${state.moves.size}.",
        inheritedMoves = snapshot.inheritedMoves,
    )
}

/**
 * A snapshot saved right after a game ended (see [planSavedGamePersistence]) carries the
 * [com.worksoc.goaicoach.application.score.FinalScoreJudgement] the result popup needs, but
 * none of the live in-progress fields (engine sync, candidate text) that a resumed game needs.
 * Returns null when the snapshot has no judgement, i.e. it is an in-progress-game snapshot.
 */
fun buildEndedGameRestoreDisplayPlan(
    snapshot: SavedGameSnapshot,
): FinalScoreDisplayPlan? {
    val judgement = snapshot.finalScoreJudgement ?: return null
    return FinalScoreDisplayPlan(
        gameState = snapshot.gameState,
        scoreText = "Score estimate not current.",
        scoreEstimate = null,
        scoreSnapshots = snapshot.scoreSnapshots.takeIf { it.isNotEmpty() }
            ?: listOf(localScoreSnapshot(snapshot.gameState)),
        endgameLog = "Previous game result restored after app restart.",
        engineMessage = "Previous game result restored after app restart.",
        candidateText = "Restored previous game result. Analysis cache will rebuild.",
        judgement = judgement,
    )
}

internal fun buildSavedGameRestoreRequestPlan(
    snapshot: SavedGameSnapshot,
    currentProfile: EngineProfile,
    defaultPlayLevel: PlayLevelSetting,
    isEngineBusy: Boolean,
    isEngineReady: Boolean,
    searchTimeSettings: SearchTimeSettings = SearchTimeSettings(),
): SavedGameRestoreRequestPlan {
    // 준비 전의 바쁨은 엔진이 켜지는 중이라는 뜻이다 — 미루지 않고 판만 되살린다. 미루던 때는 앱을 켜자마자 누른
    // 「이어하기」가 거절됐다. 엔진과는 켜진 뒤의 첫 수가 판 전체를 맞춘다.
    if (isEngineBusy && isEngineReady) {
        return SavedGameRestoreRequestPlan.ShowMessage(
            "Engine is busy. Restore the saved game after the current action.",
        )
    }

    return SavedGameRestoreRequestPlan.Restore(
        restore = buildSavedGameRestorePlan(
            snapshot = snapshot,
            currentProfile = currentProfile,
            defaultPlayLevel = defaultPlayLevel,
            searchTimeSettings = searchTimeSettings,
        ),
        syncEngineAfterRestore = isEngineReady,
    )
}
