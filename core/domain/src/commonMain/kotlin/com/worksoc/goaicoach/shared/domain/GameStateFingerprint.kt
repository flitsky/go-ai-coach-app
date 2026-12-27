package com.worksoc.goaicoach.shared.domain

fun GameState.analysisFingerprint(): String =
    buildString {
        append("size=").append(boardSize.value)
        append("|rules=").append(ruleset.name)
        // 덤이 다르면 집 차·승률이 다르다 — 빠져 있어서, 사진 분석에서 덤을 바꾸고 다시 물어도 옛 덤의 분석이 나왔다.
        append("|komi=").append(komi)
        append("|next=").append(nextPlayer.name)
        append("|capturedB=").append(capturedByBlack)
        append("|capturedW=").append(capturedByWhite)
        append("|ko=").append(koPoint?.label(boardSize) ?: "none")
        append("|koFor=").append(koForbiddenFor?.name ?: "none")
        append("|stones=")
        stones.entries
            .sortedWith(compareBy({ it.key.row }, { it.key.column }))
            .forEach { (coordinate, color) ->
                append(coordinate.label(boardSize)).append(':').append(color.name.first()).append(',')
            }
        append("|moves=")
        moves.forEach { move ->
            append(move.describe(boardSize)).append(';')
        }
    }
