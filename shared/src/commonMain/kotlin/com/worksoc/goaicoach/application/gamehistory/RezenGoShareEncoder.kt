package com.worksoc.goaicoach.application.gamehistory

import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.StoneColor
import kotlin.math.abs

/** 서버리스 웹 기보 뷰어 기본 주소(rezen.dev/g/). */
const val RezenBoardViewerBaseUrl: String = "https://rezen.dev/g/"

/** rezen.dev/g/ URL 해시 포맷 접두사. */
const val RezenShareHashPrefix: String = "#v1:"

/** rezen.dev/g/ decodeShareHash()가 허용하는 해시 최대 길이. */
const val MaxRezenShareHashChars: Int = 8192

private const val SgfMaxTitleLength: Int = 80
private const val SgfMaxNameLength: Int = 40
private const val Base64UrlAlphabet: String =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

/**
 * [GameHistoryEntry]와 수순 목록을 표준 FF[4] SGF 문자열로 직렬화한다.
 * 접바둑과 바둑판 사진 초기 배치([GameState.withHandicap])도 `AB`/`AW`로 보존한다.
 */
fun exportGoGameToSgf(
    entry: GameHistoryEntry,
    moves: List<Move>,
    title: String,
    blackName: String,
    whiteName: String,
    resultLabel: String,
): String {
    val initial = GameState.withHandicap(entry.setup)
    val builder = StringBuilder()
    builder.append("(;FF[4]GM[1]SZ[").append(entry.boardSize).append(']')
    builder.append("GN[").append(escapeSgfText(title.trim().take(SgfMaxTitleLength))).append(']')
    builder.append("PB[").append(escapeSgfText(blackName.trim().take(SgfMaxNameLength))).append(']')
    builder.append("PW[").append(escapeSgfText(whiteName.trim().take(SgfMaxNameLength))).append(']')
    builder.append("KM[").append(formatSgfKomi(entry.komi)).append(']')
    if (resultLabel.isNotBlank()) {
        builder.append("RE[").append(escapeSgfText(resultLabel.trim().take(SgfMaxNameLength))).append(']')
    }
    appendSetupStones(builder, initial.stones)

    for (move in moves) {
        when (move) {
            is Move.Play -> {
                val colorTag = if (move.player == StoneColor.Black) "B" else "W"
                builder.append(';').append(colorTag).append('[')
                    .append(coordinateToSgf(move.coordinate)).append(']')
            }
            is Move.Pass -> {
                val colorTag = if (move.player == StoneColor.Black) "B" else "W"
                builder.append(';').append(colorTag).append("[]")
            }
            is Move.Resign -> Unit
        }
    }
    builder.append(')')
    return builder.toString()
}

/**
 * 현재 보고 있는 단일 국면([state])만 `AB`/`AW` 스냅샷 SGF로 만든다.
 * 350수 이상 초장기 대국이 URL 해시 한도([MaxRezenShareHashChars])를 넘길 때 안전 폴백으로 사용한다.
 */
fun exportGoSnapshotToSgf(
    entry: GameHistoryEntry,
    state: GameState,
    title: String,
    blackName: String,
    whiteName: String,
    resultLabel: String,
): String {
    val builder = StringBuilder()
    builder.append("(;FF[4]GM[1]SZ[").append(entry.boardSize).append(']')
    builder.append("GN[").append(escapeSgfText(title.trim().take(SgfMaxTitleLength))).append(']')
    builder.append("PB[").append(escapeSgfText(blackName.trim().take(SgfMaxNameLength))).append(']')
    builder.append("PW[").append(escapeSgfText(whiteName.trim().take(SgfMaxNameLength))).append(']')
    builder.append("KM[").append(formatSgfKomi(entry.komi)).append(']')
    if (resultLabel.isNotBlank()) {
        builder.append("RE[").append(escapeSgfText(resultLabel.trim().take(SgfMaxNameLength))).append(']')
    }
    appendSetupStones(builder, state.stones)
    builder.append(')')
    return builder.toString()
}

/**
 * 바둑 기보를 `https://rezen.dev/g/#v1:<base64url>` 서버리스 웹 뷰어 공유 URL로 인코딩한다.
 * 전체 수순이 [MaxRezenShareHashChars]를 초과하면 [currentState] 스냅샷으로 안전하게 축약한다.
 */
fun encodeRezenGoShareUrl(
    entry: GameHistoryEntry,
    moves: List<Move>,
    step: Int,
    currentState: GameState,
    title: String,
    blackName: String,
    whiteName: String,
    resultLabel: String,
): String {
    val playableMoves = moves.filterNot { it is Move.Resign }
    val clampedStep = step.coerceIn(0, playableMoves.size)
    val fullSgf = exportGoGameToSgf(
        entry = entry,
        moves = playableMoves,
        title = title,
        blackName = blackName,
        whiteName = whiteName,
        resultLabel = resultLabel,
    )
    val fullHash = encodeGoPayloadHash(sgf = fullSgf, step = clampedStep)
    if (fullHash.length <= MaxRezenShareHashChars) {
        return "$RezenBoardViewerBaseUrl$fullHash"
    }

    val snapshotSgf = exportGoSnapshotToSgf(
        entry = entry,
        state = currentState,
        title = title,
        blackName = blackName,
        whiteName = whiteName,
        resultLabel = resultLabel,
    )
    val snapshotHash = encodeGoPayloadHash(sgf = snapshotSgf, step = 0)
    return if (snapshotHash.length <= MaxRezenShareHashChars) {
        "$RezenBoardViewerBaseUrl$snapshotHash"
    } else {
        RezenBoardViewerBaseUrl
    }
}

/** 자랑 카드에 강조할 최대 변곡점 1개를 고른다. */
fun findBiggestScoreSwing(swings: List<ScoreSwingHighlight>): ScoreSwingHighlight? =
    swings.maxByOrNull { abs(it.swing) }

private fun encodeGoPayloadHash(sgf: String, step: Int): String {
    val json = """{"mode":"go","sgf":"${escapeJsonString(sgf)}","step":$step}"""
    return "$RezenShareHashPrefix${encodeBase64Url(json.encodeToByteArray())}"
}

private fun appendSetupStones(
    builder: StringBuilder,
    stones: Map<BoardCoordinate, StoneColor>,
) {
    val sorted = stones.entries.sortedWith(compareBy({ it.key.row }, { it.key.column }))
    val black = sorted.filter { it.value == StoneColor.Black }
    val white = sorted.filter { it.value == StoneColor.White }
    if (black.isNotEmpty()) {
        builder.append("AB")
        black.forEach { builder.append('[').append(coordinateToSgf(it.key)).append(']') }
    }
    if (white.isNotEmpty()) {
        builder.append("AW")
        white.forEach { builder.append('[').append(coordinateToSgf(it.key)).append(']') }
    }
}

private fun coordinateToSgf(coordinate: BoardCoordinate): String {
    val colChar = ('a'.code + coordinate.column).toChar()
    val rowChar = ('a'.code + coordinate.row).toChar()
    return "$colChar$rowChar"
}

private fun escapeSgfText(text: String): String =
    buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '\\', ']' -> append('\\').append(ch)
                '\r', '\n' -> append(' ')
                else -> append(ch)
            }
        }
    }

private fun escapeJsonString(text: String): String =
    buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

private fun formatSgfKomi(komi: Double): String {
    val whole = komi.toLong()
    return if (komi == whole.toDouble()) whole.toString() else komi.toString()
}

internal fun encodeBase64Url(bytes: ByteArray): String {
    val out = StringBuilder((bytes.size * 4 + 2) / 3)
    var index = 0
    while (index < bytes.size) {
        val b0 = bytes[index].toInt() and 0xFF
        val hasB1 = index + 1 < bytes.size
        val hasB2 = index + 2 < bytes.size
        val b1 = if (hasB1) bytes[index + 1].toInt() and 0xFF else 0
        val b2 = if (hasB2) bytes[index + 2].toInt() and 0xFF else 0

        out.append(Base64UrlAlphabet[b0 ushr 2])
        out.append(Base64UrlAlphabet[((b0 and 0x03) shl 4) or (b1 ushr 4)])
        if (hasB1) {
            out.append(Base64UrlAlphabet[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
        }
        if (hasB2) {
            out.append(Base64UrlAlphabet[b2 and 0x3F])
        }
        index += 3
    }
    return out.toString()
}
