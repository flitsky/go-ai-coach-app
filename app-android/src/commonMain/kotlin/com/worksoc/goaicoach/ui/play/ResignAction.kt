package com.worksoc.goaicoach.ui.play

import com.worksoc.goaicoach.match.MatchReferee
import com.worksoc.goaicoach.shared.domain.GameState

/**
 * 기권한다. 받을지는 [resign](`HumanMoveController.resign`)이 정하고, **받아들여졌을 때만** 판을 끝낸다 — 거절됐는데 끝난
 * 판으로 적으면 결과 없는 끝난 판에 갇히고, 나갈 때 저장된 판이 기록 없이 지워진다.
 */
internal fun resignCurrentGameIfAllowed(
    isGameEnded: Boolean,
    resign: () -> Boolean,
    markGameEnded: () -> Unit,
) {
    if (!isGameEnded && resign()) markGameEnded()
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

    /** 끝난 판, 또는 다시보기에서 이어 두기만 하고 한 수도 두지 않은 판(기록할 것이 없다 — #320) — 바로 나간다. */
    Leave,
}

internal fun leaveGameStepFor(
    isGameEnded: Boolean,
    gameState: GameState,
    isEngineBlockingBusy: Boolean,
    isUntouchedContinuation: Boolean,
): LeaveGameStep =
    when {
        isGameEnded -> LeaveGameStep.Leave
        isEngineBlockingBusy && MatchReferee.shouldResolveEndgame(gameState) -> LeaveGameStep.WaitForScore
        isUntouchedContinuation -> LeaveGameStep.Leave
        else -> LeaveGameStep.AskToResign
    }
