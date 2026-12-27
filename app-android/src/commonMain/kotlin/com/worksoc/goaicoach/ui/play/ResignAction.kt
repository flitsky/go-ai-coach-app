package com.worksoc.goaicoach.ui.play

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
