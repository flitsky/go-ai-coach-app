package com.worksoc.goaicoach.engine.android

import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.DefaultKomi
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.HandicapBonusRule
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.enginecontract.AnalysisLimit

internal object KataGoProtocolCommands {
    fun boardSize(boardSize: BoardSize): String = "boardsize ${boardSize.value}"

    fun komi(komi: Double = DefaultKomi): String = "komi $komi"

    /**
     * 대국 시작 때 보내는 룰 명령 — `kata-set-rules <이름>`에, [Ruleset.handicapBonusRule]이 그 이름 룰의
     * 기본값과 다를 때만 `kata-set-rule whiteHandicapBonus <N|N-1|0>`을 잇는다(refactor backlog #106).
     * 지금 룰셋은 전부 기본값과 같아 `kata-set-rules <이름>` 한 줄만 나간다(#106 이전과 같은 명령).
     */
    fun ruleCommands(ruleset: Ruleset): List<String> = ruleCommands(ruleset.katagoName, ruleset.handicapBonusRule)

    /** [ruleCommands]의 본체 — 테스트가 기본값과 다른 조합(지금 룰셋에는 없다)을 넣어 보려고 따로 둔다. */
    fun ruleCommands(
        katagoName: String,
        handicapBonusRule: HandicapBonusRule,
    ): List<String> =
        listOfNotNull(
            "kata-set-rules $katagoName",
            KataGoNamedRules.handicapBonusOverride(katagoName, handicapBonusRule)
                ?.let { override -> "kata-set-rule whiteHandicapBonus ${override.katagoValue}" },
        )

    fun clearBoard(): String = "clear_board"

    /** [path]의 SGF를 판으로 읽는다 — 정적 국면을 세우는 데 쓴다([staticPositionSgf]). ⚠️ 경로에 빈칸이 없어야 한다(GTP는 빈칸으로 가른다). */
    fun loadSgf(path: String): String {
        require(path.none { it.isWhitespace() }) { "GTP loadsgf path must not contain whitespace: $path" }
        return "loadsgf $path"
    }

    /**
     * 밖에서 받은 국면(사진으로 읽은 판 — 수순 없이 돌만)을 KataGo가 그대로 읽을 SGF로(백로그 #264).
     * `set_position`이 아니라 SGF인 이유: `set_position`은 둘 차례를 늘 흑으로 둔다. 형세 평가(`kata-raw-nn`)는 차례를 받지 않으므로
     * 백 차례 국면을 흑 차례로 재게 된다. SGF의 `PL`은 기록을 남기지 않고 차례를 세운다(`play B pass`로 바꾸면 기록에 통과가 남는다).
     * 규칙은 싣지 않는다 — 부르는 쪽이 먼저 `kata-set-rules`로 걸고, `loadsgf`는 `RU`가 없으면 지금 규칙을 쓴다.
     */
    fun staticPositionSgf(state: GameState): String = buildString {
        append("(;GM[1]FF[4]SZ[").append(state.boardSize.value).append(']')
        append("KM[").append(state.komi).append(']')
        append("PL[").append(state.nextPlayer.toGtpColor()).append(']')
        for (color in listOf(StoneColor.Black, StoneColor.White)) {
            val points = state.stones.filterValues { it == color }.keys.sortedWith(compareBy({ it.row }, { it.column }))
            if (points.isEmpty()) continue
            append(if (color == StoneColor.Black) "AB" else "AW")
            // SGF 좌표: 첫 글자가 열(a = 왼쪽), 둘째가 행(a = 맨 위) — 앱의 BoardCoordinate(row 0 = 맨 위)와 같은 방향이다.
            points.forEach { p -> append('[').append('a' + p.column).append('a' + p.row).append(']') }
        }
        append(')')
    }

    fun setFreeHandicap(positions: List<BoardCoordinate>, boardSize: BoardSize): String {
        val vertices = positions.joinToString(" ") { it.label(boardSize) }
        return "set_free_handicap $vertices"
    }

    fun play(move: Move, boardSize: BoardSize): String =
        "play ${move.player.toGtpColor()} ${move.toGtpVertex(boardSize)}"

    fun genMove(player: StoneColor): String = "genmove ${player.toGtpColor()}"

    fun undo(): String = "undo"

    fun clearSearchCache(): String = "clear_cache"

    fun rawNn(): String = "kata-raw-nn 0"

    /**
     * 사람 모델의 프로필을 바꾼다(백로그 #215) — 재시작 없이 다음 평가부터 그 급수로 답한다.
     * ⚠️ 프로필 이름은 KataGo가 아는 꼴(`rank_15k`·`preaz_9d`·`proyear_2023`)만 받는다 — 줄바꿈이 섞이면 명령이 둘이 된다.
     */
    fun humanProfile(profile: String): String {
        require(HumanProfilePattern.matches(profile)) { "Not a KataGo human profile name: $profile" }
        return "kata-set-param humanSLProfile $profile"
    }

    private val HumanProfilePattern = Regex("[a-z0-9_]{1,32}")

    /**
     * 두지 않고 탐색만 한다. `_cancellable`은 같은 탐색인데(같은 방문 수·같은 답) 도중에 **아무 줄이나** 받으면 멈춘다 —
     * `KataGoProcessEngineAdapter.sendSearch`가 빈 줄로 끊는다. 둘째 인자는 중간 보고 간격이지 시간 상한이 아니다(상한은 [setMaxTime]).
     */
    fun searchAnalyze(player: StoneColor, limit: AnalysisLimit): String {
        val timeMillis = limit.timeMillis ?: return "$SearchAnalyze ${player.toGtpColor()}"
        val centiseconds = ((timeMillis + 9) / 10).coerceAtLeast(1)
        return "$SearchAnalyze ${player.toGtpColor()} $centiseconds"
    }

    private const val SearchAnalyze = "kata-search_analyze_cancellable"

    fun setMaxVisits(visits: Int): String = "kata-set-param maxVisits $visits"

    fun setMaxTime(timeMillis: Long): String {
        val seconds = (timeMillis / 1_000.0).coerceAtLeast(0.001)
        return "kata-set-param maxTime $seconds"
    }

    /** KataGo clears a dynamic config override when kata-set-param has no value. */
    fun clearMaxTime(): String = "kata-set-param maxTime"

    fun finalScore(): String = "final_score"

    fun finalStatusList(status: String): String = "final_status_list $status"

    fun quit(): String = "quit"
}

internal fun KataGoProtocolCommands.searchLimitCommands(limit: AnalysisLimit): List<String> =
    listOf(
        setMaxVisits(limit.visits),
        limit.timeMillis?.let(::setMaxTime) ?: clearMaxTime(),
    )

internal fun StoneColor.toGtpColor(): String =
    when (this) {
        StoneColor.Black -> "B"
        StoneColor.White -> "W"
    }

internal fun Move.toGtpVertex(boardSize: BoardSize): String =
    when (this) {
        is Move.Play -> coordinate.label(boardSize)
        is Move.Pass -> "pass"
        is Move.Resign -> "resign"
    }

/**
 * [toGtpVertex]의 역함수 — GTP 수 토큰(`D4`·`pass`·`resign`)을 [Move]로 읽고, 못 읽으면 `null`(refactor backlog #36).
 *
 * `pass`/`resign`을 대소문자 없이 먼저 보고, 나머지는 [BoardCoordinate.fromLabelOrNull]에 넘긴다 —
 * 좌표 규칙을 여기서 새로 쓰지 않는다. 분석 응답(`KataGoAnalysisParser`·`KataGoJsonAnalysisParser`)처럼
 * 못 읽는 후보 하나만 버리면 되는 자리에서 쓴다. 던지는 짝은 [toGtpMove]다.
 */
internal fun String.toGtpMoveOrNull(
    player: StoneColor,
    boardSize: BoardSize,
): Move? =
    toGtpPassOrResignOrNull(player)
        ?: BoardCoordinate.fromLabelOrNull(this, boardSize)?.let { coordinate -> Move.Play(player, coordinate) }

/**
 * [toGtpMoveOrNull]의 던지는 짝 — 좌표를 못 읽으면 [BoardCoordinate.fromLabel]의 [IllegalArgumentException]을
 * **그 문구 그대로** 던진다(refactor backlog #36).
 *
 * `genmove` 응답처럼 못 읽는 것이 곧 엔진 이상인 자리에서 쓴다. ⚠️ 여기를 `null`·패스로 "관대하게"
 * 바꾸지 마라 — KataGo가 둔 수를 모른 채 대국이 이어진다(`GtpMoveTokenCallSiteFailureTest`가 고정한다).
 */
internal fun String.toGtpMove(
    player: StoneColor,
    boardSize: BoardSize,
): Move =
    toGtpPassOrResignOrNull(player)
        ?: Move.Play(player, BoardCoordinate.fromLabel(this, boardSize))

/** 두 읽기가 함께 쓰는 비착수 토큰 판정 — 대소문자를 가리지 않는다. 착수 토큰이면 `null`. */
private fun String.toGtpPassOrResignOrNull(player: StoneColor): Move? =
    when (lowercase()) {
        "pass" -> Move.Pass(player)
        "resign" -> Move.Resign(player)
        else -> null
    }

/**
 * 새 프로세스의 **첫 답**에 명령 마감과 따로 더 주는 기동 예산 — 프로세스가 뜬 때부터 잰다(refactor backlog #17).
 * KataGo는 모델을 다 올린 뒤에야 stdin을 읽는다(에뮬레이터에서 8~33초). 이것이 없으면 적재가 첫 명령의 마감을
 * 먹어, 재시작 뒤의 `configure`가 적재 중에 시간 초과로 SIGKILL되기를 되풀이할 수 있다.
 */
internal const val EngineStartupBudgetMillis: Long = 60_000L
