package com.worksoc.goaicoach.application.gamehistory

import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameSetup
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RezenGoShareEncoderTest {

    private fun sampleEntry(
        boardSize: Int = 9,
        handicapCount: Int = 0,
        setupStones: Map<BoardCoordinate, StoneColor> = emptyMap(),
    ): GameHistoryEntry = GameHistoryEntry(
        id = "game-1",
        playedAtMillis = 1_700_000_000_000L,
        setup = GameSetup(
            boardSize = BoardSize(boardSize),
            ruleset = Ruleset.Japanese,
            handicapCount = handicapCount,
            komi = 6.5,
            setupStones = setupStones,
            firstPlayer = GameSetup.firstPlayerFor(handicapCount),
        ),
        playerSetup = PlayerSetup(),
        moveCount = 2,
        humanColor = StoneColor.Black,
        winner = StoneColor.Black,
        isResign = false,
        margin = 2.5,
        hasReplay = true,
    )

    @Test
    fun exportsValidSgfWithMovesPassAndSetupStones() {
        val entry = sampleEntry(
            boardSize = 9,
            setupStones = mapOf(
                BoardCoordinate(row = 0, column = 3) to StoneColor.Black,
                BoardCoordinate(row = 0, column = 4) to StoneColor.White,
            ),
        )
        val moves = listOf(
            Move.Play(StoneColor.Black, BoardCoordinate(row = 4, column = 4)),
            Move.Play(StoneColor.White, BoardCoordinate(row = 2, column = 2)),
            Move.Pass(StoneColor.Black),
            Move.Resign(StoneColor.White),
        )

        val sgf = exportGoGameToSgf(
            entry = entry,
            moves = moves,
            title = "9x9 [테스트] 대국",
            blackName = "사람",
            whiteName = "꼬북 3단",
            resultLabel = "흑 2.5집승",
        )

        assertTrue(sgf.startsWith("(;FF[4]GM[1]SZ[9]"))
        assertTrue(sgf.contains("GN[9x9 [테스트\\] 대국]"))
        assertTrue(sgf.contains("AB[da]AW[ea]"))
        assertTrue(sgf.contains(";B[ee];W[cc];B[])"))
        assertFalse(sgf.contains("Resign"))
    }

    @Test
    fun encodesRezenShareUrlWithBase64UrlHashAndNoPadding() {
        val entry = sampleEntry(boardSize = 9)
        val moves = listOf(
            Move.Play(StoneColor.Black, BoardCoordinate(row = 4, column = 4)),
            Move.Play(StoneColor.White, BoardCoordinate(row = 2, column = 2)),
        )
        val timeline = buildGameReplayTimeline(entry.setup, moves)

        val url = encodeRezenGoShareUrl(
            entry = entry,
            moves = moves,
            step = 2,
            currentState = timeline.stateAt(2),
            title = "포켓 바둑 코치 대국",
            blackName = "사람",
            whiteName = "돌뫼 9급",
            resultLabel = "흑 불계승",
        )

        assertTrue(url.startsWith("$RezenBoardViewerBaseUrl$RezenShareHashPrefix"))
        val hashPart = url.removePrefix(RezenBoardViewerBaseUrl)
        assertTrue(hashPart.length <= MaxRezenShareHashChars)
        assertFalse(hashPart.contains('='))
        assertFalse(hashPart.contains('+'))
        assertFalse(hashPart.contains('/'))
    }

    @Test
    fun fallsBackToSnapshotWhenGameExceedsHashLimit() {
        val entry = sampleEntry(boardSize = 19)
        val longMoves = List(1400) { idx ->
            val color = if (idx % 2 == 0) StoneColor.Black else StoneColor.White
            Move.Pass(color)
        }
        val state = GameState.withHandicap(entry.setup)

        val url = encodeRezenGoShareUrl(
            entry = entry,
            moves = longMoves,
            step = 1000,
            currentState = state,
            title = "초장기 대국",
            blackName = "흑",
            whiteName = "백",
            resultLabel = "무승부",
        )

        val hashPart = url.removePrefix(RezenBoardViewerBaseUrl)
        assertTrue(hashPart.startsWith(RezenShareHashPrefix))
        assertTrue(hashPart.length <= MaxRezenShareHashChars)
    }

    @Test
    fun findsBiggestTurningPointByAbsoluteSwing() {
        val swings = listOf(
            ScoreSwingHighlight(moveNumber = 24, swing = 7.5),
            ScoreSwingHighlight(moveNumber = 68, swing = -18.2),
            ScoreSwingHighlight(moveNumber = 112, swing = 9.1),
        )
        assertEquals(68, findBiggestScoreSwing(swings)?.moveNumber)
        assertNull(findBiggestScoreSwing(emptyList()))
    }
}
