package com.worksoc.goaicoach.application.savedgame

import com.worksoc.goaicoach.application.score.FinalScoreJudgement
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.policy.PlayLevelSetting
import com.worksoc.goaicoach.shared.scoring.ScoreSnapshot

data class SavedGameSnapshot(
    val gameState: GameState,
    val playerSetup: PlayerSetup,
    val playLevel: PlayLevelSetting,
    val topMovesEnabled: Boolean,
    val savedAtMillis: Long,
    val scoreSnapshots: List<ScoreSnapshot> = emptyList(),
    val finalScoreJudgement: FinalScoreJudgement? = null,
    /**
     * 다시보기에서 이어 두는 판이 **물려받은 수순**(백로그 #320) — `GameSessionCoreState.isUntouchedContinuation`이 「한 수도 안 둔 판」을 가리는 데 쓴다.
     * ⚠️ **저장하지 않는다**(코덱에 없다) — 앱이 꺼졌다 이어하기로 돌아온 판은 여느 이어하기와 같아서, 바로 끝내면 기록에 남는다.
     */
    val inheritedMoves: List<Move>? = null,
) {
    val isResumable: Boolean =
        gameState.moves.isNotEmpty() && !gameState.hasConsecutivePasses() && !gameState.isBoardFull()
}
