package com.worksoc.goaicoach.match

import com.worksoc.goaicoach.shared.domain.StoneColor
import kotlin.test.Test
import kotlin.test.assertEquals

class ResigningPlayerTest {
    /** 기권하는 쪽은 차례가 아니라 **사람의 자리**가 정한다(백로그 #319). 둘 다 사람이면 둘 차례인 쪽, AI끼리면 아무도 아니다. */
    @Test
    fun thePersonResignsWhoeverIsToMove() {
        val human = SidePlayerSetup(controller = SeatController.Human)
        val ai = SidePlayerSetup(controller = SeatController.Ai)
        for (turn in StoneColor.entries) {
            assertEquals(StoneColor.Black, PlayerSetup(black = human, white = ai).resigningPlayer(turn))
            assertEquals(StoneColor.White, PlayerSetup(black = ai, white = human).resigningPlayer(turn))
            assertEquals(turn, PlayerSetup(black = human, white = human).resigningPlayer(turn))
            assertEquals(null, PlayerSetup(black = ai, white = ai).resigningPlayer(turn))
        }
    }
}
