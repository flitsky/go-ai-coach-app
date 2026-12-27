package com.worksoc.goaicoach.application.engine

import com.worksoc.goaicoach.application.concurrency.runCatchingUnlessCancelled
import com.worksoc.goaicoach.application.diagnostic.DiagnosticEventLogPort
import com.worksoc.goaicoach.application.diagnostic.NoopDiagnosticEventLog
import com.worksoc.goaicoach.application.endgame.AiEndgameResolution
import com.worksoc.goaicoach.application.endgame.resolveAiEndgame
import com.worksoc.goaicoach.match.MatchReferee
import com.worksoc.goaicoach.match.TurnOutcome
import com.worksoc.goaicoach.match.applyAiTurn
import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.domain.describe
import com.worksoc.goaicoach.shared.enginecontract.AnalysisLimit
import com.worksoc.goaicoach.shared.enginecontract.AnalysisResult
import com.worksoc.goaicoach.shared.enginecontract.CandidateMove
import com.worksoc.goaicoach.shared.enginecontract.EngineCoreApi
import com.worksoc.goaicoach.shared.enginecontract.EngineNetwork
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.enginecontract.EngineSearchMode
import com.worksoc.goaicoach.shared.enginecontract.HumanNetworkJudgeProfile
import com.worksoc.goaicoach.shared.enginecontract.HumanPolicy
import com.worksoc.goaicoach.shared.enginecontract.ScoreEstimate
import com.worksoc.goaicoach.shared.playstyle.HumanMoveSampler
import com.worksoc.goaicoach.shared.playstyle.HumanPlayStyle
import com.worksoc.goaicoach.shared.playstyle.LosingStreak
import com.worksoc.goaicoach.shared.playstyle.humanPlayStyle
import com.worksoc.goaicoach.shared.policy.PlayLevelSetting
import com.worksoc.goaicoach.shared.policy.SearchTimeSettings
import com.worksoc.goaicoach.shared.scoring.ScoreTimeline
import kotlin.random.Random

/**
 * 3계층 오퍼레이션 하나하나의 명령 묶음 — [LocalEngineSessionClient]가 락을 쥔 채 부른다.
 *
 * ## 판을 읽는 오퍼레이션은 언제나 제 판부터 세운다
 * 엔진은 하나이고 화면은 여럿이라(대국·다시보기·바둑판 사진), 앞 오퍼레이션이 판을 어디에 두고 갔는지는 아무도 믿지 않는다.
 * 예전에는 「판이 이미 이 국면」이라고 믿고 건너뛰는 길이 둘 있었고(형세 보기·AI가 통과한 판의 계가), 그 믿음이 깨지는 경우를 —
 * 다시보기가 다른 국면을 분석했다, 신경망을 갈아 올렸다, 수순을 두다 끊겼다 — 하나 찾을 때마다 표시를 하나씩 더 달았다. 그래도
 * **엔진 다시 시작하기·시간 초과·OS가 엔진을 죽인 뒤**는 표시가 못 잡아, 형세 보기가 빈 판의 형세를 답했다.
 * 맞추는 값은 40수에 0.05초쯤이다(S23, 실험실 E5) — 신경망 평가 한 번(0.3~0.5초)보다 훨씬 싸다.
 * 맞춘 뒤 도중에 판을 잃은 것은 2계층이 알아본다(`EngineBoardLostException`).
 */
internal class LocalEngineCoreSessionDelegate(
    private val coreApi: EngineCoreApi,
    /** 사람 정책에서 수를 뽑는 주사위 — 테스트가 고정한다. */
    private val random: Random = Random.Default,
) {
    private val benchmarkDelegate = LocalEngineBenchmarkDelegate(coreApi)

    /**
     * 진영마다 **진 판이 이어진 차례 수**(백로그 #213, [LosingStreak]) — 종반의 통과가 이것을 본다(기권 제안은 대국 세션이 형세 기록에서 읽는다).
     * 진영마다 따로 센다: AI끼리 두는 판에서 한 진영의 기록이 다른 진영의 차례에 읽히면 이기는 쪽이 통과한다.
     */
    private val losingStreaks = mutableMapOf<StoneColor, LosingStreak>()

    suspend fun startSession(
        profile: EngineProfile,
        state: GameState,
    ): EngineStartupResult {
        // 띄우기 **전에** 판 크기를 알린다(백로그 #215) — 모르고 띄우면 19줄로 떠서 첫 `boardsize`에 약 1.2초를 더 쓴다.
        coreApi.expectBoardSize(state.boardSize)
        val init = coreApi.initialize(profile)
        return EngineStartupResult(
            // 앱 시작은 엔진 준비만 수행한다. 실제 대국 보드 초기화는 사용자가
            // "새 게임"을 누른 뒤 startNewGame에서 실행한다.
            message = "Engine initialized. Select settings, then start a new game.\n${init.message}",
            scoreSnapshot = null,
        )
    }

    suspend fun startNewGame(
        profile: EngineProfile,
        boardSize: BoardSize,
        ruleset: Ruleset,
        handicapCount: Int,
        komi: Double,
    ): EngineStartupResult {
        // 새 대국은 프로세스를 새로 띄운다. `clear_board`는 탐색 트리만 버리고 신경망 평가 캐시는 남겨, 같은 초반을 되풀이하면
        // 앞 판의 계산을 물려받아 거의 곧바로 둔다.
        coreApi.stop()
        // 새 대국마다 프로세스를 새로 띄우므로, 이 판의 크기로 띄운다(백로그 #215 — S23에서 13줄 새 대국의 준비가 약 1.2초 준다).
        coreApi.expectBoardSize(boardSize)
        coreApi.initialize(profile)
        val status = coreApi.newGame(boardSize, ruleset, handicapCount, komi)
        val estimate = runCatchingUnlessCancelled { coreApi.estimateScore(scoreGraphAnalysisLimit(profile)) }.getOrNull()
        return EngineStartupResult(
            message = status.message,
            scoreSnapshot = estimate?.let { ScoreTimeline.fromEstimate(0, it) },
        )
    }

    /**
     * 사용자가 **물어본** 분석은 주 모델이 답한다(백로그 #215 보강 ②) — 급수 캐릭터와 두는 동안 올라가 있는 사람 모델은
     * 그 급수처럼 두려고 올린 것이지 판을 읽으려고 올린 것이 아니다(형세 오차 0.5 → 2.5집, 실험실 E6).
     * 다음 AI 차례가 제게 필요한 망을 다시 올린다([runAutoAiTurn]).
     *
     * 망을 먼저, 판을 나중에 — 갈아 올린 새 프로세스의 판은 비어 있다. 사람 모델이 없는 기기에서는 망을 건드리지 않는다.
     */
    private suspend fun placeOnMainNetwork(state: GameState) {
        bringMainNetwork()
        coreApi.syncToGameState(state)
    }

    private suspend fun bringMainNetwork() {
        if (coreApi.supportsHumanNetwork) coreApi.useNetwork(EngineNetwork.Main)
    }

    /** 추천 수 분석 — **늘 주 모델로** 한다([placeOnMainNetwork]). */
    suspend fun syncAndAnalyzePosition(
        state: GameState,
        limit: AnalysisLimit,
    ): AnalysisResult {
        placeOnMainNetwork(state)
        return coreApi.analyze(limit)
    }

    suspend fun syncAndEstimateGraphScore(
        state: GameState,
        profile: EngineProfile,
    ): ScoreEstimate {
        coreApi.syncToGameState(state)
        return coreApi.estimateScore(scoreGraphAnalysisLimit(profile))
    }

    suspend fun configureSyncAndEstimateGraphScore(
        state: GameState,
        profile: EngineProfile,
    ): ScoreEstimate {
        coreApi.configure(profile)
        return syncAndEstimateGraphScore(state, profile)
    }

    suspend fun runAutoAiTurn(
        currentState: GameState,
        playLevel: PlayLevelSetting,
        currentProfile: EngineProfile,
        searchTimeSettings: SearchTimeSettings,
        searchMode: EngineSearchMode,
        isolateSearchCache: Boolean,
        analysisProvider: suspend (AnalysisLimit) -> AnalysisResult,
    ): AutoAiTurnResult {
        val aiPlayer = currentState.nextPlayer
        val turnProfile = playLevel.toEngineProfile(currentProfile, searchTimeSettings)
        // 엔진에는 **이 단계의 방문 수**로 건다(초고수는 더 깊이 읽는다 — `PlayLevelGroup.aiMoveVisits`). 세션에 돌려주는 프로필은
        // [turnProfile] 그대로다: 돌려준 것이 공용 프로필이 되어 추천 수·형세가 쓰므로, 상대의 방문 수가 거기 새면 안 된다.
        val aiSearchProfile = playLevel.toAiTurnEngineProfile(currentProfile, searchTimeSettings)
        // 급수 캐릭터는 사람 모델로 둔다(백로그 #215).
        // ⚠️ **실패하면 주 모델로 바꿔 두지 않는다**(U-80, 사용자 2026-10-11) — 주 모델 탐색은 그 급수의 세기가 아니다(9단 프로필도
        //   전승한다, 실험실 E2b). 두 모델은 역할이 다르다: 사람 모델 = 실제 대국, 주 모델 = 정교한 분석. 서로의 폴백이 아니다.
        //   실패는 그대로 올려 AI 차례의 실패 경로를 탄다(refactor backlog #109) — 같은 국면에서 한 번 조용히 다시 시도하고,
        //   또 실패하면 「엔진 응답 지연」 창이 「엔진 다시 시작하기」를 묻는다. 다시 띄운 엔진은 두 모델을 새로 올린다.
        val humanStyle = playLevel.humanPlayStyle()?.takeIf { coreApi.supportsHumanNetwork }
        if (humanStyle != null) {
            return runHumanStyleTurn(currentState, aiPlayer, playLevel, turnProfile, humanStyle)
        }
        // 그 밖의 AI 차례는 주 모델로 둔다 — 급수 캐릭터와 두던 엔진이면 여기서 갈아 올린다. 판은 바로 아래에서 맞춘다.
        bringMainNetwork()
        coreApi.configure(aiSearchProfile)
        coreApi.syncToGameState(currentState)
        val aiMoveGateway = LocalAiMoveEngineGateway(coreApi)
        val outcome = applyAiTurn(
            engineAdapter = aiMoveGateway,
            currentState = currentState,
            aiPlayer = aiPlayer,
            playLevel = playLevel,
            searchTimeSettings = searchTimeSettings,
            searchMode = searchMode,
            isolateSearchCache = isolateSearchCache,
            analysisProvider = analysisProvider,
            // 진짜 실패로 genMove에 떨어지기 전에 엔진을 다시 맞춘다(refactor backlog #74, 설계 F2) — 실패한
            // GTP 요청은 프로세스를 내린 뒤라, 그대로 genMove하면 새 프로세스가 빈 판의 수를 낸다.
            prepareFallback = {
                coreApi.configure(aiSearchProfile)
                coreApi.syncToGameState(currentState)
            },
        )
        // 형세 추정이 실패·시간 초과해도 AI의 수는 막지 않는다.
        val estimate = runCatchingUnlessCancelled { coreApi.estimateScore(scoreGraphAnalysisLimit(turnProfile)) }.getOrNull()
        return AutoAiTurnResult(
            turnOutcome = outcome,
            scoreEstimate = estimate,
            profile = turnProfile,
            playLevel = playLevel,
        )
    }

    /**
     * 급수 캐릭터의 한 수 — **사람 모델만 올린 채** 그 급수의 사람이 둘 법한 수를 뽑는다(백로그 #215).
     *
     * 탐색이 없다. 신경망 평가 1회로 정책을 받고([EngineCoreApi.humanPolicy]) 꼬리 누르기로 뽑는다([HumanMoveSampler]) —
     * S23에서 13줄 0.3초(지금 방식 16방문 4.3초). 통과는 그 급수가 아니라 가장 센 프로필이 정한다(약한 프로필은 너무 일찍 통과한다).
     * 둔 뒤의 형세도 사람 모델이 가장 센 프로필로 본 **임시 값**이다(`ScoreEstimate.network`).
     *
     * 갈아 올린 직후의 프로세스는 판이 비어 있다 — 그래서 늘 판부터 맞춘다(주 모델 쪽 AI 차례와 같은 순서).
     */
    private suspend fun runHumanStyleTurn(
        currentState: GameState,
        aiPlayer: StoneColor,
        playLevel: PlayLevelSetting,
        turnProfile: EngineProfile,
        style: HumanPlayStyle,
    ): AutoAiTurnResult {
        coreApi.useNetwork(EngineNetwork.Human)
        coreApi.configure(turnProfile)
        coreApi.syncToGameState(currentState)
        // **통과는 종국에서만** 한다(사용자 2026-10-07) — 진 판이 이어졌고 판의 80%를 뒀으면 상대 집 안에 뜻 없는 수를 잇지 않고 통과한다.
        // 종반 전에는 통과하지 않는다: 중반·후반에 가망이 없으면 통과가 아니라 기권을 제안한다 — 그것은 대국 세션이 형세 기록을 보고 묻는다(`HopelessPosition.resignationGrounds`).
        val streak = losingStreaks[aiPlayer]?.takeIf { it.continuesAt(currentState) } ?: LosingStreak()
        val move = if (streak.passesAt(currentState)) Move.Pass(aiPlayer) else chooseHumanStyleMove(currentState, aiPlayer, coreApi.humanPolicy(style.profile))
        val afterAi = MatchReferee.playOrThrow(currentState, move)
        val status = coreApi.playMove(move)
        val moveText = move.describe(currentState.boardSize)
        // 형세 추정이 실패해도 수는 막지 않는다 — 주 모델 쪽 AI 차례와 같다.
        val estimate = runCatchingUnlessCancelled { coreApi.estimateScore(scoreGraphAnalysisLimit(turnProfile)) }.getOrNull()
        losingStreaks[aiPlayer] = streak.after(aiPlayer, estimate, afterAi)
        return AutoAiTurnResult(
            turnOutcome = TurnOutcome(
                gameState = afterAi,
                engineMessage = "${status.message}\nAI selected $moveText as ${style.profile}.",
                candidateText = "Human-style move ($moveText) sampled from the ${style.profile} policy.",
                lastMoveText = moveText,
            ),
            scoreEstimate = estimate,
            profile = turnProfile,
            playLevel = playLevel,
            // 가망이 없으면 **기권을 제안한다**(사용자 2026-10-07) — 다음 AI 차례에 세션이 사용자에게 묻는다. 한 판에 한 번만 묻는 것은 세션이 지킨다.
        )
    }

    /**
     * 사람 정책에서 둘 수 하나를 고른다. 뽑힌 자리가 이 판에서 둘 수 없는 자리면(패 — KataGo의 정책은 대개 걸러 주지만 앱의 규칙이
     * 마지막 판정이다) 그 자리를 빼고 다시 뽑는다. 끝내 둘 자리가 없으면 통과한다.
     */
    private suspend fun chooseHumanStyleMove(
        state: GameState,
        aiPlayer: StoneColor,
        own: HumanPolicy,
    ): Move {
        // **상대가 통과했으면 심판에게 묻는다**(사용자 2026-10-07) — 약한 프로필은 통과를 떠올리지 않아서, 사람이 「끝났다」고 통과해도
        // 묻지도 않고 계속 뒀다(폰: 사용자가 열다섯 번 통과하는 동안 AI는 매번 뒀고, 심판은 첫 통과 직후에 이미 통과를 권했다 — E10).
        // 심판이 아직 둘 곳이 있다고 보면 그대로 둔다 — 이른 통과를 봐주지 않는다.
        val opponentPassed = state.moves.lastOrNull() is Move.Pass
        if ((HumanMoveSampler.shouldAskJudgeAboutPass(own) || opponentPassed) &&
            HumanMoveSampler.shouldPass(coreApi.humanPolicy(HumanNetworkJudgeProfile))
        ) {
            return Move.Pass(aiPlayer)
        }
        val rejected = mutableSetOf<BoardCoordinate>()
        repeat(MaxHumanStyleDraws) {
            val coordinate = HumanMoveSampler.sample(own, state.moves.size, state.boardSize, random, rejected)
                ?: return Move.Pass(aiPlayer)
            val move = Move.Play(aiPlayer, coordinate)
            if (MatchReferee.play(state, move).isSuccess) return move
            rejected += coordinate
        }
        return Move.Pass(aiPlayer)
    }

    suspend fun syncAfterHumanMove(
        afterMove: GameState,
        profile: EngineProfile,
        move: Move,
        previousReviewCandidates: List<CandidateMove>,
        diagnosticEventLog: DiagnosticEventLogPort = NoopDiagnosticEventLog,
    ): LocalEngineMoveResult {
        if (MatchReferee.shouldResolveEndgame(afterMove)) {
            return LocalEngineMoveResult(
                endgame = resolveEndgameForState(
                    state = afterMove,
                    profile = profile,
                    prePassCandidates = if (move is Move.Pass) previousReviewCandidates else emptyList(),
                    diagnosticEventLog = diagnosticEventLog,
                ),
            )
        }
        // 대국 중의 형세 기록은 지금 올라가 있는 망으로 잰다 — 급수 캐릭터와 두는 동안은 사람 모델의 임시 값이고, 대국 뒤에 다시 잰다.
        coreApi.syncToGameState(afterMove)
        return LocalEngineMoveResult(
            estimate = coreApi.estimateScore(scoreGraphAnalysisLimit(profile)),
        )
    }

    /** 누른 형세 보기 — 주 모델이 답한다(백로그 #215 보강 ②). */
    suspend fun estimateScoreForState(
        state: GameState,
        profile: EngineProfile,
    ): ScoreEstimate {
        placeOnMainNetwork(state)
        return coreApi.estimateScore(profile.analysisLimit)
    }

    /** 지나간 국면의 형세를 주 모델로, 매 수 형세 기록과 같은 깊이로 — `EngineScoringClient.remeasureGraphScore`. */
    suspend fun remeasureGraphScore(
        state: GameState,
        profile: EngineProfile,
    ): ScoreEstimate {
        placeOnMainNetwork(state)
        return coreApi.estimateScore(scoreGraphAnalysisLimit(profile))
    }

    /**
     * 계가 — 사람의 통과로 끝났든 AI의 통과로 끝났든 **이 하나**다. 주 모델이 한다(백로그 #215 보강 ①).
     *
     * 엔진이 도와주지 못해도 결과는 나온다: 망을 올리다·판을 맞추다·사석을 묻다 실패해도 로컬 계가가 남는다([resolveAiEndgame]).
     * 예전에는 그중 앞의 둘이 실패하면 결과 없이 끝나, AI가 통과한 판은 기록도 이어하기도 없이 사라졌다.
     */
    suspend fun resolveEndgameForState(
        state: GameState,
        profile: EngineProfile,
        prePassCandidates: List<CandidateMove>,
        diagnosticEventLog: DiagnosticEventLogPort = NoopDiagnosticEventLog,
    ): AiEndgameResolution {
        val deadStonesProfile = profile.withAssistantJudgeDeadStonesTimeCap()
        return resolveAiEndgame(
            judgeGateway = LocalEndgameJudgeGateway(coreApi, placeBoardOnJudge = ::placeOnMainNetwork),
            originalState = state,
            estimateLimit = scoreGraphAnalysisLimit(deadStonesProfile),
            prePassCandidates = prePassCandidates,
            assistantJudgeDeadStonesProfile = deadStonesProfile,
            assistantJudgeFinalScoreProfile = profile.withAssistantJudgeFinalScoreTimeCap(),
            diagnosticEventLog = diagnosticEventLog,
        )
    }

    suspend fun runStartupBenchmark(
        restoreState: GameState,
        nowMillis: Long,
        onProgress: suspend (EngineBenchmarkProgress) -> Unit,
    ): EngineBenchmarkProfile {
        // 기기 측정은 주 모델의 속도다 — 급수 캐릭터와 둔 뒤에는 사람 모델이 올라가 있다.
        bringMainNetwork()
        return benchmarkDelegate.runStartupBenchmark(
            restoreState = restoreState,
            nowMillis = nowMillis,
            onProgress = onProgress,
        )
    }
}

/** 사람 정책에서 뽑은 자리가 둘 수 없는 자리일 때 다시 뽑는 횟수 — 넘으면 통과한다. */
private const val MaxHumanStyleDraws = 8
