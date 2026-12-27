package com.worksoc.goaicoach.shared.enginecontract

import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.DefaultKomi
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor

/**
 * Core boundary for all Go engine implementations.
 *
 * The app owns canonical game state and replays it into this adapter. Setting a
 * board always drops KataGo's search tree (`clear_board`), so no search
 * continues an earlier one. Only the neural-net evaluation cache survives, which
 * makes a repeated search of the same position fast. `clearSearchCache()` drops
 * that cache too — AI-vs-AI uses it so one seat cannot profit from the other's work.
 *
 * Every member maps to one engine primitive. Which primitives are left out, and
 * why, is the table in `docs/architecture/LAYER_2_MIDDLEWARE_BRIDGE.md`.
 *
 * ## 판에 대한 약속
 * - 판을 세우는 것은 [newGame]·[syncStaticPosition] 둘이고, 그 위에 [playMove]·[genMove]·[undoMove]가 쌓는다.
 * - **판을 읽거나 바꾸는 호출은 그 판이 그대로 있을 때만 답한다.** 판을 세운 엔진이 그사이 내려갔거나(시간 초과·강제
 *   재시작·신경망 교체·OS가 죽임) 판을 세우다 끊겼으면 [EngineBoardLostException]이다. 새로 뜬 엔진의 **빈 판**으로 답하면
 *   멀쩡한 숫자처럼 보여, 이긴 판이 진 판으로 기록된다.
 * - 되살리는 것은 부르는 쪽이다 — 판부터 다시 세우고 처음부터 묻는다. 3계층은 오퍼레이션마다 늘 그렇게 한다.
 */
interface EngineCoreApi {
    suspend fun initialize(profile: EngineProfile): EngineStatus

    /**
     * Applies runtime engine profile settings.
     *
     * KataGo GTP maps `analysisLimit.timeMillis` to process-global `maxTime`,
     * not just to a single analysis call. Treat `timeMillis = null` as a
     * policy decision that requires explicit implementation review: it may
     * leave prior engine-global time settings in place unless the concrete
     * adapter actively resets them.
     */
    suspend fun configure(profile: EngineProfile): EngineStatus
    suspend fun newGame(
        boardSize: BoardSize,
        ruleset: Ruleset,
        handicapCount: Int = 0,
        komi: Double = DefaultKomi,
    ): EngineStatus
    suspend fun playMove(move: Move): EngineStatus
    suspend fun genMove(player: StoneColor): MoveResult
    suspend fun undoMove(): EngineStatus

    /**
     * Synchronizes a static board position (such as a position detected from a camera or manual setup)
     * where stones are already placed without a historical move sequence.
     *
     * ⚠️ **기본 구현을 다시 넣지 마라(refactor backlog #20).** 예전에는 `EngineStatus.ready("Static
     * position synced: ...")`를 돌려주는 기본 구현이 있었고, 그 탓에 **스텁과 원격 구현체가
     * 둘 다 이 메서드를 조용히 빠뜨린 채 "동기화했다"라고 대답하고 있었다.** 보드가 빈
     * 채로 준비됐다고 말하는 것이 아무 응답도 안 하는 것보다 나쁘다 — 호출자가 성공으로 읽는다.
     *
     * 새 구현체는 반드시 명시적으로 구현해야 한다. **일부러 아무것도 안 하는 구현체라면 빈
     * 본문 + "왜 아무것도 안 하는가"를 적은 KDoc으로 밝혀라** — 조용한 누락과 명시적 무동작은 다르다.
     *
     * 지켜야 하는 약속은 `engine-android`의
     * `EngineCoreApiStaticPositionContract`가 구현체별로 같은 시나리오를 돌려 고정한다:
     * 동기화 뒤에는 그 국면이 엔진의 현재 국면이어야 하며(놓인 돌과 차례가 둘 다 반영된다),
     * 이후의 착수는 그 위에 쌓인다.
     */
    suspend fun syncStaticPosition(state: GameState): EngineStatus

    /**
     * Clears engine-side search state without changing the board.
     *
     * This is intentionally separate from app-level analysis caching. The search
     * tree is already gone whenever the board is set, so what this drops is the
     * neural-net evaluation cache. The app calls it for AI-vs-AI shared-process
     * play only; everywhere else the cache is kept because it only saves time.
     */
    suspend fun clearSearchCache(): EngineStatus =
        EngineStatus.ready("Engine search cache unchanged.")
    suspend fun analyze(limit: AnalysisLimit): AnalysisResult

    /**
     * 지금 국면의 형세와 영역. ⚠️ 로컬 KataGo는 **신경망 평가 1회**(`kata-raw-nn`)로 답한다 — 탐색하지 않으므로 [limit]의
     * 방문 수·시간을 올려도 답이 달라지지 않는다. 탐색한 점수가 필요하면 [analyze]의 후보를 본다.
     */
    suspend fun estimateScore(limit: AnalysisLimit): ScoreEstimate

    /**
     * Raw engine dead-stone primitive.
     *
     * Product UX must not call this as an unbounded blocking operation during
     * default pass/pass scoring. The current endgame policy is:
     *
     * - assistant judge: apply short per-command caps, currently 2s for
     *   dead-stone status and 1s for diagnostic final score, even when the
     *   normal search-time cap is off;
     * - chief judge: run unbounded or long analysis only after an explicit user
     *   objection, isolated by match/session generation or a separate worker.
     *
     * If a GTP command is timed out, restart or resync the process before
     * reusing it because a late response can corrupt the command stream.
     */
    suspend fun deadStones(): DeadStonesResult

    /**
     * Raw engine final-score primitive.
     *
     * Keep this as diagnostic/core API, but apply the same assistant/chief
     * judge policy described on [deadStones] before using it in user-facing
     * pass/pass scoring.
     */
    suspend fun scoreFinal(): FinalScoreResult
    suspend fun stop(): EngineStatus

    /**
     * Forcibly abandons the current engine process/connection without waiting
     * for any in-flight command to finish, for manual last-resort recovery
     * (e.g. an engine-turn watchdog fires because a command appears
     * permanently stuck). This is deliberately not a graceful [stop] — it
     * does not send a quit command, since a wedged transport cannot be
     * trusted to accept one — and it must not suspend or block. The next
     * call automatically starts a fresh process; callers are responsible for
     * resyncing game state onto it (existing turn/analysis call paths already
     * do this unconditionally).
     */
    fun forceReset()

    /**
     * 곧 둘 판의 크기를 미리 알린다(백로그 #215) — 엔진을 **띄우기 전에** 부르면 그 크기로 띄운다.
     *
     * KataGo는 19줄로 떠서, 다른 크기의 첫 `boardsize`에서 약 1.2초를 더 쓴다(S23 실측 — 13줄 판의 첫 평가까지 2.98 → 1.64초).
     * 알려 주지 않아도 동작은 같다 — 그 1.2초를 낼 뿐이다. 이미 떠 있는 엔진에는 아무 일도 하지 않는다.
     */
    suspend fun expectBoardSize(boardSize: BoardSize) {}

    /**
     * 사람 모델([EngineNetwork.Human])을 올릴 수 있는가(백로그 #215) — 그 신경망 파일이 있고 이 백엔드가 갈아 올리기를
     * 아는가. 거짓이면 급수 캐릭터는 지금 방식(주 모델 탐색 뒤 후보에서 고르기)으로 둔다 — 원격·스텁이 그렇다.
     */
    val supportsHumanNetwork: Boolean
        get() = false

    /**
     * 엔진이 올릴 신경망을 고른다. **한 번에 하나만** 올린다 — 신경망 하나가 메모리 약 500MB라서다(실험실 E5).
     *
     * 지금 것과 다르면 프로세스를 내리고, 다음 명령이 [network]로 새로 띄운다(S23에서 약 1.4초). 그때 **엔진의 판은 비어
     * 있다** — 부르는 쪽이 판을 다시 맞춘다(`forceReset` 뒤와 같다). 돌려주는 값은 **실제로 바뀌었는가**다.
     *
     * 기본 구현은 망이 하나뿐인 백엔드다 — 주 모델이면 그대로(거짓), 사람 모델이면 못 한다고 던진다.
     * 부르기 전에 [supportsHumanNetwork]를 볼 것.
     */
    suspend fun useNetwork(network: EngineNetwork): Boolean {
        check(network == EngineNetwork.Main) { "This engine cannot load the $network network." }
        return false
    }

    /**
     * 지금 국면에서 [profile](`rank_15k` 같은 사람 모델 프로필)의 사람이 **둘 법한 수**의 분포 — 신경망 평가 1회.
     * [EngineNetwork.Human]이 올라가 있어야 한다([useNetwork]). 뽑는 일(꼬리 누르기)은 부르는 쪽이 한다.
     */
    suspend fun humanPolicy(profile: String): HumanPolicy =
        throw UnsupportedOperationException("This engine has no human network.")
}

/**
 * 물어보려던 판이 엔진에 없다 — 판을 세운 엔진이 내려갔거나, 판을 세우다 끊겼다([EngineCoreApi]의 「판에 대한 약속」).
 * 엔진이 고장 났다는 뜻이 아니다: 판을 다시 세우면(`newGame`·`syncStaticPosition`) 곧바로 이어 쓸 수 있다.
 */
class EngineBoardLostException(message: String) : IllegalStateException(message)

/**
 * 엔진이 올리는 신경망(백로그 #215). 폰에서는 한 번에 하나만 올린다.
 *
 * - [Main]: 가장 센 망. 형세 판단·계가·추천 수, 그리고 단 구간 캐릭터의 착수.
 * - [Human]: 사람 기보로 배운 망(KataGo Human SL). 급수 프로필을 입력으로 받아 그 급수의 사람처럼 둔다 — **급수 캐릭터의 착수**에 쓴다.
 *   이 망만 올라가 있는 동안의 형세·영역은 가장 센 프로필([HumanNetworkJudgeProfile])로 낸 **임시 값**이다
 *   (주 모델보다 점수 오차가 크다 — 실험실 E6: 중앙값 0.5 → 2.5집).
 */
enum class EngineNetwork {
    Main,
    Human,
}

/**
 * 사람 모델만 올라가 있을 때 형세·영역을 내는 프로필. 9단 · 알파고 이전 9단 · 프로 기보 프로필의 정확도가 같아서
 * (실험실 E6: 평균 오차 4.1 · 4.5 · 4.8집) 가장 단순한 것을 쓴다. 프로세스를 띄울 때의 기본 프로필이기도 하다.
 */
const val HumanNetworkJudgeProfile: String = "rank_9d"

/** [EngineCoreApi.humanPolicy]의 답 — 둘 수 있는 자리마다의 확률과 통과 확률. 합은 1에 가깝다. */
data class HumanPolicy(
    val profile: String,
    val moves: Map<BoardCoordinate, Double>,
    val passProbability: Double?,
)

/**
 * ⚠️ **기본값이 [EngineMode.Stub]이면 안 된다.** 예전에는 그랬는데, 실제 백엔드를 채워 넣지
 * 못한 프로필이 디버그 리포트에 `stub/Stub/Beginner`로 찍혀 **"이 빌드는 스텁 엔진이다"라는
 * 오독**을 낳았다(2026-08-30). 진짜 KataGo가 돌고 있는데도 그렇게 보였다.
 *
 * 그래서 기본값을 [EngineMode.Unknown]으로 두어, 채워지지 않은 프로필이 **스텁을 사칭하는
 * 대신 "아직 모른다"고 말하게** 했다. 스텁을 뜻하려면 [EngineMode.Stub]을 명시할 것.
 */
data class EngineProfile(
    val mode: EngineMode = EngineMode.Unknown,
    val difficulty: DifficultyProfile = DifficultyProfile.Beginner,
    val analysisLimit: AnalysisLimit = difficulty.defaultAnalysisLimit(),
    val name: String = "unknown",
)

enum class EngineMode {
    /**
     * 아직 실제 백엔드가 정해지지 않았다는 표시 — **엔진의 종류가 아니다.**
     * 리포트에 이 값이 보이면 "백엔드를 못 알아냈다"가 아니라 "이 프로필에 백엔드를 안 넣었다"는
     * 뜻이므로, 채워 넣는 배선을 찾아야 한다.
     */
    Unknown,
    Stub,
    LocalProcess,
    JniNative,
    RemoteServer,
}

enum class DifficultyProfile(
    val label: String,
    val defaultVisits: Int,
    val defaultTimeMillis: Long,
) {
    Beginner("Beginner", defaultVisits = 16, defaultTimeMillis = 250),
    Casual("Casual", defaultVisits = 64, defaultTimeMillis = 500),
    Intermediate("Intermediate", defaultVisits = 160, defaultTimeMillis = 1_000),
    Strong("Strong", defaultVisits = 400, defaultTimeMillis = 2_000),
    FullAnalysis("Full Analysis", defaultVisits = 1_000, defaultTimeMillis = 5_000),
    ;

    fun defaultAnalysisLimit(): AnalysisLimit =
        AnalysisLimit(
            visits = defaultVisits,
            timeMillis = defaultTimeMillis,
        )

    fun previous(): DifficultyProfile {
        val all = entries
        return all[(ordinal - 1).coerceAtLeast(0)]
    }

    fun next(): DifficultyProfile {
        val all = entries
        return all[(ordinal + 1).coerceAtMost(all.lastIndex)]
    }
}

data class EngineStatus(
    val state: EngineState,
    val message: String,
) {
    companion object {
        fun idle(message: String): EngineStatus = EngineStatus(EngineState.Idle, message)
        fun ready(message: String): EngineStatus = EngineStatus(EngineState.Ready, message)
        fun busy(message: String): EngineStatus = EngineStatus(EngineState.Busy, message)
        fun error(message: String): EngineStatus = EngineStatus(EngineState.Error, message)
        fun stopped(message: String): EngineStatus = EngineStatus(EngineState.Stopped, message)
    }
}

enum class EngineState {
    Idle,
    Ready,
    Busy,
    Error,
    Stopped,
}

data class AnalysisLimit(
    val visits: Int = 64,
    /**
     * Maximum search time in milliseconds.
     *
     * This is a cap, not a minimum thinking-time guarantee. `null` means the
     * app policy is requesting no cap for the analysis operation, but stateful
     * engines may also have process-global time settings that must be reset or
     * documented explicitly.
     */
    val timeMillis: Long? = null,
    val candidateCount: Int = 5,
    val includePolicy: Boolean = true,
    val refinePolicyMoves: Int = 12,
    val minVisitsPerCandidate: Int = 20,
    val minTimeMillis: Long? = 2_000L,
) {
    init {
        require(visits > 0) { "visits must be positive" }
        require(timeMillis == null || timeMillis > 0) { "timeMillis must be positive when set" }
        require(candidateCount > 0) { "candidateCount must be positive" }
        require(refinePolicyMoves >= 0) { "refinePolicyMoves must be non-negative" }
        require(minVisitsPerCandidate >= 0) { "minVisitsPerCandidate must be non-negative" }
        require(minTimeMillis == null || minTimeMillis > 0) { "minTimeMillis must be positive when set" }
    }
}

enum class AnalysisPreset(
    val label: String,
    val description: String,
    val candidateCap: Int,
    val promoteTopMovesDifficulty: Boolean,
    val includePolicy: Boolean,
    val refinePolicyMoves: Int,
    val minVisitsPerCandidate: Int,
    val minTimeMillis: Long?,
    val allowManualDeepFallback: Boolean,
) {
    Lite(
        label = "Lite",
        description = "Fast play on slower devices",
        candidateCap = 8,
        promoteTopMovesDifficulty = false,
        includePolicy = false,
        refinePolicyMoves = 0,
        minVisitsPerCandidate = 0,
        minTimeMillis = null,
        allowManualDeepFallback = false,
    ),
    Learning(
        label = "Learning",
        description = "Beginner candidate coverage with low latency",
        candidateCap = 16,
        promoteTopMovesDifficulty = false,
        includePolicy = true,
        refinePolicyMoves = 0,
        minVisitsPerCandidate = 0,
        minTimeMillis = null,
        allowManualDeepFallback = false,
    ),
    Balanced(
        label = "Balanced",
        description = "Moderate hints with limited policy refinement",
        candidateCap = 20,
        promoteTopMovesDifficulty = true,
        includePolicy = true,
        refinePolicyMoves = 4,
        minVisitsPerCandidate = 4,
        minTimeMillis = 800L,
        allowManualDeepFallback = false,
    ),
    Deep(
        label = "Deep",
        description = "Study mode with broad legal-move coverage",
        candidateCap = 81,
        promoteTopMovesDifficulty = true,
        includePolicy = true,
        refinePolicyMoves = 12,
        minVisitsPerCandidate = 20,
        minTimeMillis = 2_000L,
        allowManualDeepFallback = true,
    ),
}

/**
 * 후보 수 하나. ⚠️ **누구 편에서 본 값인가**가 칸마다 다르다 — 엔진 경로(GTP·JSON·원격)와 상관없이 아래로 통일해 싣는다.
 *
 * @property winRate **둘 쪽**([Move.player])의 승률.
 * @property scoreLead **백 기준** 집 차 — 백이 앞서면 양수, 흑이 앞서면 음수. `ScoreEstimate.whiteScoreLead`와 같은 방향이다.
 * @property pointLoss 둘 쪽이 잃는 집, 0 이상. 견주는 기준은 경로마다 다르다 — GTP는 첫 후보, JSON은 루트 평가.
 */
data class CandidateMove(
    val move: Move,
    val winRate: Double? = null,
    val scoreLead: Double? = null,
    val pointLoss: Double? = null,
    val visits: Int? = null,
    val policyPrior: Double? = null,
    val engineOrder: Int? = null,
    val source: CandidateMoveSource = CandidateMoveSource.Unknown,
    val note: String? = null,
)

enum class CandidateMoveSource {
    EngineSearch,
    PolicyRefine,
    PolicyOnly,
    LegalFallback,
    Stub,
    Unknown,
}

/**
 * 분석이 **원래 경로 대신 폴백 경로로 내려갔다는 사실** 한 줄.
 *
 * ⚠️ 폴백 자체는 기능이지만, **무음인 폴백은 기능이 아니다**(refactor backlog #16ⓐ).
 * 예전에는 JSON 분석이 실패하면 `runCatching`이 전부 삼키고 GTP로 조용히 내려갔다 —
 * 매번 일어나고 있어도 앱에도 로그에도 흔적이 없었다. 그래서 그 사실을 계약에 **데이터로**
 * 싣는다. 진단 이벤트로 바꾸는 것은 3계층(`EngineAnalysisDiagnosticRecorder`)의 몫이다:
 * 2계층 엔진 구현체가 진단 로그 포트를 알 필요는 없다.
 *
 * ⚠️ **취소/타임아웃은 여기에 담기지 않는다.** 예산을 다 써서 끊긴 요청을 같은 예산으로
 * 한 번 더 태우는 것이 문제의 핵심이므로, 그 둘은 폴백하지 않고 그대로 던진다.
 */
data class AnalysisFallbackRecord(
    val fromPath: String,
    val toPath: String,
    val reason: String,
)

data class AnalysisResult(
    val status: EngineStatus,
    val candidates: List<CandidateMove>,
    val summary: String,
    val rootVisits: Int? = null,
    val elapsedMillis: Long? = null,
    /** 이 결과가 폴백 경로에서 나왔다면 그 사실. 정상 경로면 `null`. */
    val fallback: AnalysisFallbackRecord? = null,
)

data class OwnershipEstimate(
    val blackLikelyPoints: Int,
    val whiteLikelyPoints: Int,
    val neutralOrUnclearPoints: Int,
    val threshold: Double,
    val points: List<OwnershipPoint> = emptyList(),
)

data class OwnershipPoint(
    val coordinate: BoardCoordinate,
    val value: Double,
)

/** 영역을 셀 때의 기본 문턱 — 이 값 이상이면 백의 자리, 음수 쪽으로 이 값 이하면 흑의 자리, 그 사이는 미정. */
const val DefaultOwnershipThreshold: Double = 0.15

/**
 * 신경망의 영역 격자(백 기준 −1~1, 맨 윗줄이 판의 맨 위) → [OwnershipEstimate]. 엔진 응답을 읽는 파서와 미리 계산해 실은 기보의 형세
 * (백로그 #269)가 **이 한 곳**으로 센다 — 문턱이나 세는 법이 두 벌이 되면 같은 국면이 화면마다 다른 숫자를 말한다.
 */
fun ownershipEstimateOf(rows: List<List<Double>>, threshold: Double = DefaultOwnershipThreshold): OwnershipEstimate {
    val absoluteThreshold = kotlin.math.abs(threshold)
    var blackLikely = 0
    var whiteLikely = 0
    var unclear = 0
    val points = ArrayList<OwnershipPoint>(rows.sumOf { it.size })
    rows.forEachIndexed { row, values ->
        values.forEachIndexed { column, value ->
            when {
                value <= -absoluteThreshold -> blackLikely += 1
                value >= absoluteThreshold -> whiteLikely += 1
                else -> unclear += 1
            }
            points += OwnershipPoint(coordinate = BoardCoordinate(row, column), value = value)
        }
    }
    return OwnershipEstimate(
        blackLikelyPoints = blackLikely,
        whiteLikelyPoints = whiteLikely,
        neutralOrUnclearPoints = unclear,
        threshold = absoluteThreshold,
        points = points,
    )
}

data class ScoreEstimate(
    val status: EngineStatus,
    val whiteWinRate: Double? = null,
    val whiteScoreLead: Double? = null,
    val ownership: OwnershipEstimate? = null,
    val summary: String,
    /**
     * 이 값을 낸 신경망(백로그 #215). [EngineNetwork.Human]이면 급수 캐릭터 대국 중의 **임시 값**이다 —
     * 대국이 끝나면 주 모델로 다시 잰다.
     */
    val network: EngineNetwork = EngineNetwork.Main,
)

data class FinalScoreResult(
    val status: EngineStatus,
    val rawScore: String,
    val winner: StoneColor? = null,
    val margin: Double? = null,
    val blackArea: Double? = null,
    /**
     * 백의 **합계** — 영역(또는 집+사석) + 덤 + [whiteHandicapBonus].
     *
     * ⚠️ 이름은 "with komi"지만 면적계가 접바둑에서는 **접바둑 보정까지 들어 있다**(refactor
     * backlog #89). 백 우세(`whiteAreaWithKomi - blackArea`)를 이 값 하나로 구하는 소비자
     * (`EndgameScoreSelector`·`ScoreTimeline`)가 보정을 따로 더하지 않아도 되게 하려는 것이다.
     * 덤 앞의 순수 영역이 필요하면 `whiteAreaWithKomi - komi - whiteHandicapBonus`로 되짚는다.
     */
    val whiteAreaWithKomi: Double? = null,
    val komi: Double? = null,
    val summary: String,
    /**
     * [whiteAreaWithKomi]에 들어 있는 **접바둑 보정** — 접바둑에서 백이 룰셋의 보정 방식대로 받는 점수(refactor backlog #89).
     *
     * 얼마인지는 `Ruleset.handicapBonusRule` 한 곳이 정한다(refactor backlog #106) — 로컬 계가와 엔진
     * 명령(`kata-set-rules` + 필요할 때 `kata-set-rule whiteHandicapBonus`)이 같은 값을 읽는다. 지금은
     * 면적계가 N(KataGo `chinese`의 `"N"`), 집계가 0(`japanese`의 `"0"`)이고, 접바둑이 아니면 0이다.
     * 엔진이 만든 결과(`final_score` 등)는 보정이 이미 점수에 녹아 있어 따로 밝히지 않으므로 역시 0이다.
     */
    val whiteHandicapBonus: Double = 0.0,
)

data class DeadStonesResult(
    val status: EngineStatus,
    val coordinates: List<BoardCoordinate>,
    val summary: String,
)

data class MoveResult(
    val status: EngineStatus,
    val move: Move,
    val summary: String,
)
