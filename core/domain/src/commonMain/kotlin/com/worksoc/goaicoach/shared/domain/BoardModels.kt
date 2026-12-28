package com.worksoc.goaicoach.shared.domain

const val DefaultKomi = 6.5

/**
 * 접바둑 덤 — 접바둑(2점 이상)을 고르면 덤이 이 값으로 바뀐다(refactor backlog #93, 2026-09-24 사용자 결정).
 * 한국 관습(접바둑 덤 0 또는 0.5)을 따른다. ⚠️ [KomiOptions]에 들어 있어야 드롭다운이 이 값을 보인다.
 */
const val HandicapKomi = 0.5

val KomiOptions = listOf(HandicapKomi, DefaultKomi, 7.5)

data class BoardSize(val value: Int) {
    init {
        require(value in SUPPORTED_SIZES) { "Unsupported board size: $value" }
    }

    /** 이 바둑판에서 접바둑으로 설정 가능한 최대 돌 개수 */
    val maxHandicapCount: Int
        get() = when (value) {
            19 -> 9
            else -> 5 // 9x9, 13x13
        }

    /**
     * 접바둑 돌을 화점 기준으로 배치할 좌표 목록을 반환합니다.
     * 순서: 우상귀 → 좌하귀 → 우하귀 → 좌상귀 → 천원 → (19x19) 좌변 → 우변 → 하변 → 상변
     *
     * @param count 접바둑 돌 개수 (2~maxHandicapCount)
     */
    fun handicapStonePositions(count: Int): List<BoardCoordinate> {
        require(count in 0..maxHandicapCount) {
            "접바둑 개수 $count 은 이 바둑판(${value}x${value})에서 지원하지 않습니다."
        }
        if (count == 0) return emptyList()

        // 화점의 오프셋: 9x9=2, 13x13=3, 19x19=3
        val near = when (value) {
            9 -> 2
            else -> 3
        }
        val far = value - 1 - near
        val mid = value / 2

        // 19x19 변 가운데 좌표 (6~9점용)
        val sidePositions: List<BoardCoordinate> = if (value == 19) {
            listOf(
                BoardCoordinate(mid, near),  // 좌변 가운데
                BoardCoordinate(mid, far),   // 우변 가운데
                BoardCoordinate(far, mid),   // 하변 가운데
                BoardCoordinate(near, mid),  // 상변 가운데
            )
        } else {
            emptyList()
        }

        // 순서: 우상귀, 좌하귀, 우하귀, 좌상귀, 천원, 변 가운데들
        val allPositions = listOf(
            BoardCoordinate(near, far),  // 우상귀
            BoardCoordinate(far, near),  // 좌하귀
            BoardCoordinate(far, far),   // 우하귀
            BoardCoordinate(near, near), // 좌상귀
            BoardCoordinate(mid, mid),   // 천원 (정 가운데)
        ) + sidePositions

        return allPositions.take(count)
    }

    companion object {
        private val SUPPORTED_SIZES = setOf(9, 13, 19)

        val Nine = BoardSize(9)
        val Thirteen = BoardSize(13)
        val Nineteen = BoardSize(19)

        fun supported(): List<BoardSize> = listOf(Nine, Thirteen, Nineteen)
    }
}

/**
 * 접바둑에서 백이 받는 보정의 **방식** — KataGo `whiteHandicapBonus`와 같은 셋(refactor backlog #106).
 *
 * 참고: 중국 N, AGA·영국·프랑스 N−1, 뉴질랜드·Tromp-Taylor·Ing 0, 일본·한국 0(집계가는 돌을 세지 않아
 * 보정이 필요 없다) — KataGo `cpp/game/rules.cpp`. 어느 룰셋이 어느 방식인지는 [Ruleset.handicapBonusRule]
 * 한 곳에서만 정한다.
 */
enum class HandicapBonusRule {
    N,
    NMinusOne,
    Zero,
    ;

    /**
     * 접바둑 돌 [handicapCount]개일 때 백이 받는 점수. 1개 이하는 접바둑이 아니라 방식과 무관하게 0이다
     * (KataGo도 1 이하를 0으로 센다). 앱 설정은 0 또는 2 이상만 고를 수 있지만 규칙은 여기서 직접 막는다.
     */
    fun whiteHandicapBonus(handicapCount: Int): Double =
        if (handicapCount < 2) {
            0.0
        } else {
            when (this) {
                N -> handicapCount.toDouble()
                NMinusOne -> (handicapCount - 1).toDouble()
                Zero -> 0.0
            }
        }
}

/**
 * ⚠️ 상수 이름이 저장 형식이다(세이브·설정·원격 요청이 `name`으로 적는다) — 이름을 바꾸지 마라.
 *
 * [handicapBonusRule]은 접바둑 보정의 **단일 출처**다(refactor backlog #106). 앱 계가(`BoardAreaScorer`·
 * `BoardTerritoryScorer`)와 엔진 명령(`kata-set-rules` + 필요할 때 `kata-set-rule whiteHandicapBonus`)이
 * 둘 다 이 값을 읽는다. 예전에는 앱 계가와 [katagoName]이 암시하는 KataGo 기본값이 따로 정해,
 * 앱 쪽만 바꾸면 #89(AI·그래프는 N, 최종 승패는 0)가 돌아올 수 있었다.
 */
enum class Ruleset(
    val scoringLabel: String,
    val katagoName: String,
    val handicapBonusRule: HandicapBonusRule,
) {
    Chinese(scoringLabel = "Area", katagoName = "chinese", handicapBonusRule = HandicapBonusRule.N),
    Japanese(scoringLabel = "Territory", katagoName = "japanese", handicapBonusRule = HandicapBonusRule.Zero),
    ;

    fun toggled(): Ruleset =
        when (this) {
            Chinese -> Japanese
            Japanese -> Chinese
        }
}

enum class StoneColor(val label: String) {
    Black("Black"),
    White("White"),
    ;

    val opponent: StoneColor
        get() = when (this) {
            Black -> White
            White -> Black
        }
}

data class BoardCoordinate(
    val row: Int,
    val column: Int,
) {
    init {
        require(row >= 0) { "row must be zero or greater" }
        require(column >= 0) { "column must be zero or greater" }
    }

    fun isInside(boardSize: BoardSize): Boolean =
        row < boardSize.value && column < boardSize.value

    fun label(boardSize: BoardSize): String {
        require(isInside(boardSize)) { "Coordinate is outside ${boardSize.value}x${boardSize.value}" }
        return "${GTP_COLUMNS[column]}${boardSize.value - row}"
    }

    companion object {
        private const val GTP_COLUMNS = "ABCDEFGHJKLMNOPQRSTUVWXYZ"

        fun fromLabel(
            label: String,
            boardSize: BoardSize,
        ): BoardCoordinate {
            require(label.length >= 2) { "Invalid coordinate label: $label" }

            val column = GTP_COLUMNS.indexOf(label.first().uppercaseChar())
            require(column >= 0) { "Invalid coordinate column: $label" }

            val rowNumber = label.drop(1).toIntOrNull()
            require(rowNumber != null) { "Invalid coordinate row: $label" }

            val coordinate = BoardCoordinate(
                row = boardSize.value - rowNumber,
                column = column,
            )
            require(coordinate.isInside(boardSize)) {
                "Coordinate $label is outside ${boardSize.value}x${boardSize.value}"
            }
            return coordinate
        }

        /**
         * [fromLabel]의 실패를 예외 대신 `null`로 돌려준다(refactor backlog #36).
         *
         * ⚠️ **규칙을 새로 쓰지 않는다 — [fromLabel]을 감싸기만 한다.** 받아들이는 표기(소문자 `e5`,
         * 앞자리 0 `E05`, 부호 `E+5`)와 거부하는 표기가 [fromLabel]과 정확히 같아야 한다. 저장된
         * 이어하기·대국 기록·번들 기보가 [fromLabel]로 읽히므로, 여기서 관대성을 "정리"하면 옛 저장분이
         * 조용히 사라진다(`GameSessionStore`의 `runCatching`이 `null`을 돌려준다).
         * [fromLabel]이 실패하는 길은 `require`, 곧 [IllegalArgumentException] 하나뿐이라 그것만 잡는다.
         */
        fun fromLabelOrNull(
            label: String,
            boardSize: BoardSize,
        ): BoardCoordinate? =
            try {
                fromLabel(label, boardSize)
            } catch (invalid: IllegalArgumentException) {
                null
            }

        /**
         * GTP 열 알파벳 — `I`를 건너뛴다(refactor backlog #36). [label]이 쓰고 [fromLabel]이 읽는 바로 그
         * 한 벌에 위임한다(새 리터럴이 아니다). 열 이름이 필요하면 새 리터럴을 두지 말고 [BoardSize.columnLabels]를
         * 쓴다 — 판 그림(`boardColumnLabels`)과 진단 리포트의 `[Board]`가 그렇게 받는다.
         *
         * ⚠️ 이 알파벳은 저장 포맷이다 — 이어하기·대국 기록·번들 기보의 좌표 문자열과 분석 캐시 키가
         * 이것으로 쓰였다. 바꾸면 옛 저장분이 다른 점으로 읽히거나 조용히 버려진다.
         * `BoardCoordinateNotationGoldenTest`가 글자 그대로 고정한다.
         */
        const val ColumnLetters: String = GTP_COLUMNS
    }
}

fun BoardSize.allCoordinates(): Sequence<BoardCoordinate> =
    sequence {
        for (row in 0 until value) {
            for (column in 0 until value) {
                yield(BoardCoordinate(row, column))
            }
        }
    }

/**
 * 이 판의 열 이름 — [BoardCoordinate.ColumnLetters]의 앞 [BoardSize.value]글자(refactor backlog #36).
 * 9x9는 `A`~`J`, 13x13은 `A`~`N`, 19x19는 `A`~`T`이고 `I`는 없다. [BoardCoordinate.label]의 첫 글자와 같다.
 */
fun BoardSize.columnLabels(): List<Char> = BoardCoordinate.ColumnLetters.take(value).toList()

sealed interface Move {
    val player: StoneColor

    data class Play(
        override val player: StoneColor,
        val coordinate: BoardCoordinate,
    ) : Move

    data class Pass(
        override val player: StoneColor,
    ) : Move

    data class Resign(
        override val player: StoneColor,
    ) : Move
}

data class GameState(
    val boardSize: BoardSize,
    val ruleset: Ruleset,
    val nextPlayer: StoneColor,
    val stones: Map<BoardCoordinate, StoneColor>,
    val moves: List<Move>,
    val capturedByBlack: Int = 0,
    val capturedByWhite: Int = 0,
    val koPoint: BoardCoordinate? = null,
    val koForbiddenFor: StoneColor? = null,
    val handicapCount: Int = 0,
    val komi: Double = DefaultKomi,
    /**
     * 첫 수 전에 판에 놓여 있던 돌(백로그 #266) — 바둑판 사진에서 「이 국면부터 대국」한 판만 있다. 수를 두면 그대로 따라간다(`copy`).
     * 판을 수순으로 다시 세우는 모든 자리가 [setup]을 거쳐 이것부터 놓는다 — [stones](지금 판)와 다르다.
     */
    val setupStones: Map<BoardCoordinate, StoneColor> = emptyMap(),
) {
    /**
     * 이 판의 정체성 네 값([boardSize]·[ruleset]·[handicapCount]·[komi])을 한 값으로(refactor backlog #22).
     * 저장·원격 코덱은 네 값을 따로 고르지 않고 이것 하나를 싣는다 — 되살릴 때는 [GameStateReplayer.replay]에 그대로 준다.
     *
     * 네 값은 생성자 프로퍼티로 그대로 둔다 — `copy(komi = …)`·판 규칙의 상태 갱신·`equals`/`toString`이 전부
     * 지금 모양을 쓰고 있어서, 이것을 저장 필드로 바꾸면 호출부가 전부 흔들린다. 이것은 **파생**이라 따로 어긋날 수 없다.
     */
    val setup: GameSetup
        get() = GameSetup(
            boardSize = boardSize,
            ruleset = ruleset,
            handicapCount = handicapCount,
            komi = komi,
            setupStones = setupStones,
            // 둔 수가 있으면 첫 수의 색이 첫 차례다 — 없으면 지금 차례가 곧 첫 차례. 기권은 차례와 무관하게 들어오고 차례를
            // 넘기지도 않으므로 세지 않는다 — 상대의 첫 수를 기다리다 기권한 판의 첫 차례는 상대다(백로그 #319).
            firstPlayer = moves.firstOrNull { it !is Move.Resign }?.player ?: nextPlayer,
        )

    fun stoneAt(coordinate: BoardCoordinate): StoneColor? = stones[coordinate]

    fun isBoardFull(): Boolean = stones.size >= boardSize.value * boardSize.value

    fun hasConsecutivePasses(): Boolean =
        moves.takeLast(2).let { lastMoves ->
            lastMoves.size == 2 && lastMoves.all { it is Move.Pass }
        }

    fun capturedBy(player: StoneColor): Int =
        when (player) {
            StoneColor.Black -> capturedByBlack
            StoneColor.White -> capturedByWhite
        }

    fun play(move: Move): GameState = BoardRules.play(this, move)

    companion object {
        fun empty(
            boardSize: BoardSize = BoardSize.Nine,
            ruleset: Ruleset = Ruleset.Japanese,
            nextPlayer: StoneColor = StoneColor.Black,
            komi: Double = DefaultKomi,
        ): GameState =
            GameState(
                boardSize = boardSize,
                ruleset = ruleset,
                nextPlayer = nextPlayer,
                stones = emptyMap(),
                moves = emptyList(),
                handicapCount = 0,
                komi = komi,
            )

        /**
         * [setup]의 첫 국면(refactor backlog #22) — 시작 배치가 있으면 그 돌과 그 차례(백로그 #266), 접바둑이면 흑돌을 화점에 놓고 백부터,
         * 아니면 빈 판에 흑부터. 판을 수순으로 다시 세우는 자리(이어하기 · 무르기 · 대국 기록 · 엔진)는 모두 여기서 시작한다.
         */
        fun withHandicap(setup: GameSetup): GameState =
            if (setup.setupStones.isNotEmpty()) {
                GameState(
                    boardSize = setup.boardSize,
                    ruleset = setup.ruleset,
                    nextPlayer = setup.firstPlayer,
                    stones = setup.setupStones,
                    moves = emptyList(),
                    handicapCount = setup.handicapCount,
                    komi = setup.komi,
                    setupStones = setup.setupStones,
                )
            } else {
                withHandicap(
                    boardSize = setup.boardSize,
                    ruleset = setup.ruleset,
                    handicapCount = setup.handicapCount,
                    komi = setup.komi,
                )
            }

        /**
         * 접바둑 초기 상태를 생성합니다.
         * - handicapCount == 0: 일반 대국 (흑 선착)
         * - handicapCount >= 2: 흑돌을 화점에 미리 배치하고 백이 먼저 둠
         *
         * @param handicapCount 접바둑 돌 개수 (0 또는 2~maxHandicapCount)
         */
        fun withHandicap(
            boardSize: BoardSize,
            ruleset: Ruleset,
            handicapCount: Int,
            komi: Double = DefaultKomi,
        ): GameState {
            if (handicapCount <= 0) return empty(boardSize, ruleset, komi = komi)

            val positions = boardSize.handicapStonePositions(handicapCount)
            val stones = positions.associateWith { StoneColor.Black }
            // 접바둑에서는 흑이 미리 놓고 백이 먼저 둠
            return GameState(
                boardSize = boardSize,
                ruleset = ruleset,
                nextPlayer = StoneColor.White,
                stones = stones,
                moves = emptyList(),
                handicapCount = handicapCount,
                komi = komi,
            )
        }
    }
}

fun Move.describe(boardSize: BoardSize): String =
    when (this) {
        is Move.Play -> "${player.label} ${coordinate.label(boardSize)}"
        is Move.Pass -> "${player.label} pass"
        is Move.Resign -> "${player.label} resign"
    }
