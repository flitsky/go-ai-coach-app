package com.worksoc.goaicoach.ui.play

import com.worksoc.goaicoach.match.MatchReferee
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.StoneColor

/**
 * 기권한다. 받을지는 착수와 같은 문([submitMove])이 정하고, **받아들여졌을 때만** 판을 끝낸다 — 거절됐는데 끝난 판으로 적으면
 * 결과 없는 끝난 판에 갇히고, 나갈 때 저장된 판이 기록 없이 지워진다.
 */
internal fun resignCurrentGameIfAllowed(
    isGameEnded: Boolean,
    currentPlayer: StoneColor,
    submitMove: (Move) -> Boolean,
    markGameEnded: () -> Unit,
) {
    if (!isGameEnded && submitMove(Move.Resign(currentPlayer))) markGameEnded()
}

/** 대국 화면에서 나가려 할 때 할 일 — 뒤로 가기와 메뉴의 「대국 나가기」가 같은 답을 쓴다. */
internal enum class LeaveGameStep {
    /** 대국 중 — 기권할지 묻는다. */
    AskToResign,

    /**
     * 둘 다 통과해 **계가하는 중** — 판의 「계가를 준비하고 있습니다」대로 결과를 기다린다. 여기서 기권을 받으면 다 둔 판이 패로
     * 적히고, 그냥 나가면 그 판이 기록도 저장분도 없이 사라진다.
     */
    WaitForScore,

    /** 끝난 판 — 바로 나간다. */
    Leave,
}

internal fun leaveGameStepFor(isGameEnded: Boolean, gameState: GameState, isEngineBlockingBusy: Boolean): LeaveGameStep =
    when {
        isGameEnded -> LeaveGameStep.Leave
        isEngineBlockingBusy && MatchReferee.shouldResolveEndgame(gameState) -> LeaveGameStep.WaitForScore
        else -> LeaveGameStep.AskToResign
    }
