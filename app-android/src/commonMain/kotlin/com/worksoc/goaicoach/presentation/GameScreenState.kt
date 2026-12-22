package com.worksoc.goaicoach.presentation

import com.worksoc.goaicoach.application.analysis.PositionAnalysisCacheOptimizationPrompt
import com.worksoc.goaicoach.application.analysis.translateScoreText
import com.worksoc.goaicoach.application.engine.EngineAvailability
import com.worksoc.goaicoach.application.engine.engineAvailabilityFor
import com.worksoc.goaicoach.application.engine.operation.EngineActivityIndicator
import com.worksoc.goaicoach.application.movereview.MoveReviewMarker
import com.worksoc.goaicoach.application.premium.state.PaidDisplays
import com.worksoc.goaicoach.application.prompt.decidePromptVisibility
import com.worksoc.goaicoach.application.savedgame.SavedGameSnapshot
import com.worksoc.goaicoach.application.score.FinalScoreJudgement
import com.worksoc.goaicoach.application.session.GameSessionControllerState
import com.worksoc.goaicoach.application.undo.canUndoLastTurn
import com.worksoc.goaicoach.match.AutoPlayDelaySetting
import com.worksoc.goaicoach.match.MatchMode
import com.worksoc.goaicoach.match.MatchSeatSnapshot
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.match.isRankMeasure
import com.worksoc.goaicoach.match.turnStatusText
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.enginecontract.AnalysisPreset
import com.worksoc.goaicoach.shared.enginecontract.CandidateMove
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.enginecontract.OwnershipEstimate
import com.worksoc.goaicoach.shared.enginecontract.ScoreEstimate
import com.worksoc.goaicoach.shared.policy.PlayLevelSetting
import com.worksoc.goaicoach.shared.policy.SearchTimeSettings
import com.worksoc.goaicoach.shared.scoring.ScoreSnapshot

internal data class GameScreenState(
    val gameState: GameState,
    val matchMode: MatchMode,
    val playerSetup: PlayerSetup,
    val playerSetupUi: PlayerSetupUiState,
    val autoPlayDelaySetting: AutoPlayDelaySetting,
    val searchTimeSettings: SearchTimeSettings,
    val playLevel: PlayLevelSetting,
    val matchSeats: MatchSeatSnapshot,
    val uxOptions: KaTrainUxOptions,
    val engine: EngineUiState,
    val analysis: AnalysisUiState,
    val score: ScoreUiState,
    val turnStatusText: String,
    val turnTimeText: String,
    val actionButtons: List<GameActionButtonState>,
    val resumePrompt: ResumePromptState?,
    val cacheOptimizationPrompt: PositionAnalysisCacheOptimizationPrompt?,
    val isGameEnded: Boolean,
    /**
     * 새 판을 준비하는 중(QA-06, 2026-11-23) — 판은 엔진이 답한 뒤에 갈려(`runStartEngineBackedGameApplication`) 그동안
     * [isGameEnded]·판정·수순은 앞 판의 것이다. 앱 시작의 엔진 기동(같은 「준비 중」)은 아니다 — 되살린 끝난 판은 끝난 판 그대로.
     */
    val isPreparingNewGame: Boolean = false,
    val endgameLog: String,
    val finalScoreJudgement: FinalScoreJudgement?,
    /**
     * **다음 대국**의 접바둑·판 크기·덤·계가 규칙 — 넷 다 설정 상태에서 온다(refactor backlog #94, 룰은 #22). 로비와 설정 화면이
     * 그린다. **지금 판**의 값은 [gameState]에 있고, 이어하기·분기 대국이면 둘이 다르다 — 한 패널에서 둘을
     * 섞어 읽으면 어느 판에도 없는 조합이 보인다(`MatchSetupSourceContractTest`).
     */
    val handicapCount: Int = 0,
    val setupBoardSize: BoardSize,
    val setupKomi: Double,
    val setupRuleset: Ruleset,
    /**
     * 이 국면의 AI 탐색이 시간 초과로 끝나 사용자의 선택(「한 번 더 기다리기」/「엔진 다시 시작하기」)을 기다리는
     * 중인가(refactor backlog #74, 설계 C-8 상태 B). `GamePlaySection`의 「엔진 응답 지연」 팝업이 이것으로도 뜬다 —
     * ⚠️ 이 값이 `true`인 동안 AI 차례의 조용한 재시도가 막혀 있으므로, 팝업이 안 뜨면 AI가 멈춘다.
     */
    val isAwaitingEngineTimeoutChoice: Boolean = false,
    /**
     * AI가 기권을 제안해 사용자의 답을 기다리는 중인가(백로그 #213). 제안 팝업(`AiResignationOfferHost`)이 이것으로 뜬다 —
     * ⚠️ 이 값이 `true`인 동안 AI는 두지 않으므로, 팝업이 안 뜨면 AI가 멈춘다.
     */
    val isAwaitingAiResignationChoice: Boolean = false,
) {
    val nextPlayer: StoneColor
        get() = gameState.nextPlayer

    /** 끝난 판의 것(결과 배지 · 재대국/복기하기/대국 설정 · 「← 홈」 · 복기 말풍선)을 그릴 때 — 새 판 준비 중에는 아니다(QA-06). */
    val showsFinishedGame: Boolean get() = isGameEnded && !isPreparingNewGame

    /**
     * AI 좌석이 있는 판은 엔진이 준비된 뒤 시작한다. 사람끼리는 기다리지 않는다(#101 · 2026-09-23).
     * 로비 「대국 시작하기」와 끝난 판 「재대국」이 같이 쓴다 — 콜드 스타트 기동 중 「재대국」이 이 문을 건너뛰어
     * 판은 죽은 채 시계만 흘렀다(QA-21, 2026-11-23).
     */
    val canStartMatch: Boolean get() = engine.isReady || matchMode == MatchMode.LocalTwoPlayer
}

internal data class GameScreenStateInput(
    val gameState: GameState,
    val matchMode: MatchMode,
    val playerSetup: PlayerSetup,
    val autoPlayDelaySetting: AutoPlayDelaySetting,
    val searchTimeSettings: SearchTimeSettings,
    val playLevel: PlayLevelSetting,
    val matchSeats: MatchSeatSnapshot,
    val uxOptions: KaTrainUxOptions,
    /** 유료 표시 셋을 지금 내보내도 되는가(백로그 #313) — ⚠️ 기본값을 두지 않는다. 빠뜨리면 잠긴 값이 화면 상태에 실린다. */
    val paidDisplays: PaidDisplays,
    val engineName: String,
    val engineDiagnostic: String,
    val engineProfile: EngineProfile,
    val isEngineReady: Boolean,
    val isEngineBusy: Boolean,
    val engineMessage: String,
    val analysisPreset: AnalysisPreset,
    val analysisCacheStats: String,
    val topMovesEnabled: Boolean,
    val candidateMoves: List<CandidateMove>,
    val moveReviews: List<MoveReviewMarker>,
    val scoreText: String,
    val scoreEstimate: ScoreEstimate?,
    val scoreSnapshots: List<ScoreSnapshot>,
    val isScoreGraphExpanded: Boolean,
    val turnTimeText: String,
    val pendingSavedSession: SavedGameSnapshot?,
    val shouldShowResumePrompt: Boolean,
    val cacheOptimizationPrompt: PositionAnalysisCacheOptimizationPrompt?,
    val hasCompletedEngineStartup: Boolean,
    val isGameEnded: Boolean,
    val endgameLog: String,
    val finalScoreJudgement: FinalScoreJudgement? = null,
    val handicapCount: Int = 0,
    val setupBoardSize: BoardSize,
    val setupKomi: Double,
    val setupRuleset: Ruleset,
    val isEngineBlockingBusy: Boolean = false,
    val engineActivityIndicator: EngineActivityIndicator? = null,
    val engineTurnWaitCompletionSeq: Int = 0,
    val isAwaitingEngineTimeoutChoice: Boolean = false,
    val isAwaitingAiResignationChoice: Boolean = false,
)

internal fun buildGameScreenStateInput(
    controller: GameSessionControllerState,
    uxOptions: KaTrainUxOptions,
    paidDisplays: PaidDisplays,
    engineName: String,
    engineDiagnostic: String,
    isEngineReady: Boolean,
    isEngineBusy: Boolean,
    isEngineBlockingBusy: Boolean,
    engineActivityIndicator: EngineActivityIndicator? = null,
    engineTurnWaitCompletionSeq: Int = 0,
    analysisCacheStats: String,
    isScoreGraphExpanded: Boolean,
    turnTimeText: String,
    hasCompletedEngineStartup: Boolean,
): GameScreenStateInput =
    GameScreenStateInput(
        gameState = controller.gameState,
        matchMode = controller.matchMode,
        playerSetup = controller.playerSetup,
        autoPlayDelaySetting = controller.settings.autoPlayDelaySetting,
        searchTimeSettings = controller.settings.searchTimeSettings,
        playLevel = controller.core.runtimeState.playLevel,
        matchSeats = controller.playerSetup.seatSnapshot(
            nextPlayer = controller.gameState.nextPlayer,
            isEngineReady = isEngineReady,
            isEngineBlockingBusy = isEngineBlockingBusy,
        ),
        uxOptions = uxOptions,
        paidDisplays = paidDisplays,
        engineName = engineName,
        engineDiagnostic = engineDiagnostic,
        engineProfile = controller.core.runtimeState.engineProfile,
        isEngineReady = isEngineReady,
        isEngineBusy = isEngineBusy,
        engineMessage = controller.engineMessage,
        analysisPreset = controller.core.runtimeState.analysisPreset,
        analysisCacheStats = analysisCacheStats,
        topMovesEnabled = controller.settings.topMovesEnabled,
        candidateMoves = controller.core.analysisState.candidateMoves,
        moveReviews = controller.core.moveReviewState.moveReviews,
        scoreText = controller.core.scoreState.scoreText,
        scoreEstimate = controller.core.scoreState.scoreEstimate,
        scoreSnapshots = controller.core.scoreState.scoreSnapshots,
        isScoreGraphExpanded = isScoreGraphExpanded,
        turnTimeText = turnTimeText,
        pendingSavedSession = controller.savedSession.pendingSavedSession,
        shouldShowResumePrompt = controller.savedSession.shouldShowResumePrompt,
        cacheOptimizationPrompt = controller.positionCacheOptimization.prompt,
        hasCompletedEngineStartup = hasCompletedEngineStartup,
        isGameEnded = controller.isGameEnded,
        endgameLog = controller.core.scoreState.endgameLog,
        finalScoreJudgement = controller.core.scoreState.finalScoreJudgement,
        handicapCount = controller.settings.handicapCount,
        setupBoardSize = controller.settings.boardSize,
        setupKomi = controller.settings.komi,
        setupRuleset = controller.settings.ruleset,
        isEngineBlockingBusy = isEngineBlockingBusy,
        engineActivityIndicator = engineActivityIndicator,
        engineTurnWaitCompletionSeq = engineTurnWaitCompletionSeq,
        isAwaitingEngineTimeoutChoice = controller.isAwaitingAutoAiTurnTimeoutChoice,
        isAwaitingAiResignationChoice = controller.isAwaitingAiResignationChoice,
    )

internal fun buildGameScreenState(input: GameScreenStateInput): GameScreenState {
    val promptVisibility = decidePromptVisibility(
        hasCompletedEngineStartup = input.hasCompletedEngineStartup,
        isEngineBusy = input.isEngineBusy,
        hasPendingSavedSession = input.pendingSavedSession != null,
        shouldShowResumePrompt = input.shouldShowResumePrompt,
        hasCacheOptimizationPrompt = input.cacheOptimizationPrompt != null,
    )
    val actionButtons = buildGameActionButtonStates(input)
    val isEvalShownAsOn = actionButtons.any { it.role == GameActionButtonRole.Eval && it.isFilled }
    return GameScreenState(
        gameState = input.gameState,
        matchMode = input.matchMode,
        playerSetup = input.playerSetup,
        playerSetupUi = buildPlayerSetupUiState(
            setup = input.playerSetup,
            engineName = input.engineName,
        ),
        autoPlayDelaySetting = input.autoPlayDelaySetting,
        searchTimeSettings = input.searchTimeSettings,
        playLevel = input.playLevel,
        matchSeats = input.matchSeats,
        uxOptions = input.uxOptions,
        engine = EngineUiState(
            name = input.engineName,
            diagnostic = input.engineDiagnostic,
            profile = input.engineProfile,
            isReady = input.isEngineReady,
            isBusy = input.isEngineBusy,
            isBlockingBusy = input.isEngineBlockingBusy,
            activityIndicator = input.engineActivityIndicator,
            engineTurnWaitCompletionSeq = input.engineTurnWaitCompletionSeq,
            message = input.engineMessage,
        ),
        analysis = AnalysisUiState(
            preset = input.analysisPreset,
            cacheStats = input.analysisCacheStats,
            topMovesEnabled = input.topMovesEnabled,
            candidateMoves = if (input.paidDisplays.topMoves) input.candidateMoves else emptyList(),
            moveReviews = if (input.paidDisplays.moveReview) input.moveReviews else emptyList(),
            showsMoveReview = input.uxOptions.showMoveReview && input.paidDisplays.moveReview,
        ),
        score = ScoreUiState(
            text = translateScoreText(input.scoreText),
            whiteWinRate = input.scoreEstimate?.whiteWinRate,
            ownership = input.scoreEstimate?.ownership
                ?.takeIf { input.paidDisplays.eval && (isEvalShownAsOn || input.isGameEnded) },
            whiteScoreLead = input.scoreEstimate?.whiteScoreLead
                ?.takeIf { input.paidDisplays.eval && isEvalShownAsOn },
            snapshots = input.scoreSnapshots,
            isGraphExpanded = input.isScoreGraphExpanded,
        ),
        turnStatusText = input.matchSeats.turnStatusText(input.isEngineBlockingBusy),
        turnTimeText = input.turnTimeText,
        actionButtons = actionButtons,
        resumePrompt = input.pendingSavedSession
            ?.takeIf { promptVisibility.showResumePrompt }
            ?.let(::ResumePromptState),
        cacheOptimizationPrompt = input.cacheOptimizationPrompt
            ?.takeIf { promptVisibility.showCacheOptimizationPrompt },
        isGameEnded = input.isGameEnded,
        // 기동을 마친 뒤의 「준비 중」만 센다 — 콜드 스타트의 기동(EngineStartup)도 Preparing이지만 그때 되살린 끝난 판은 끝난 판이다.
        isPreparingNewGame = input.isGameEnded && input.hasCompletedEngineStartup &&
            input.engineActivityIndicator == EngineActivityIndicator.Preparing,
        endgameLog = input.endgameLog,
        finalScoreJudgement = input.finalScoreJudgement,
        handicapCount = input.handicapCount,
        setupBoardSize = input.setupBoardSize,
        setupKomi = input.setupKomi,
        setupRuleset = input.setupRuleset,
        isAwaitingEngineTimeoutChoice = input.isAwaitingEngineTimeoutChoice,
        isAwaitingAiResignationChoice = input.isAwaitingAiResignationChoice,
    )
}

internal data class EngineUiState(
    val name: String,
    val diagnostic: String,
    val profile: EngineProfile,
    val isReady: Boolean,
    val isBusy: Boolean,
    val isBlockingBusy: Boolean,
    val activityIndicator: EngineActivityIndicator?,
    val engineTurnWaitCompletionSeq: Int,
    val message: String,
) {
    /**
     * 엔진의 세 상태(백로그 「핵심 동작 기조」 1ⓒ). ⚠️ **[isReady]와 다른 것을 잰다** —
     * [isReady]는 *"기동이 끝났는가"* 이고 이쪽은 *"무엇이 떴는가"* 다. 스텁도 기동은
     * 성공하므로 **스텁일 때 [isReady]는 `true`** 이고, 그 차이가 정확히 #101 ④가 깬 침묵이다.
     *
     * ⚠️ 판정을 여기서 다시 쓰지 말 것 — `engineAvailabilityFor`가 유일한 정본이다.
     */
    val availability: EngineAvailability
        get() = engineAvailabilityFor(profile.mode)
}

/**
 * ⚠️ **유료 표시는 여기 담기기 전에 걸러졌다**([PaidDisplays], 백로그 #313) — 잠긴 사용자의 값은 비어 있다. 화면은 권한을 다시 묻지
 * 않고 받은 대로 그린다. 새 화면·새 배치가 확인을 빠뜨려도 새어 나갈 것이 없다. 분석 글을 새로 실으려거든 같은 곳에서 거른다.
 */
internal data class AnalysisUiState(
    val preset: AnalysisPreset,
    val cacheStats: String,
    val topMovesEnabled: Boolean,
    val candidateMoves: List<CandidateMove>,
    val moveReviews: List<MoveReviewMarker>,
    /** 둔 돌에 품질 색을 칠하는 중인가 — 색의 범례가 판과 같은 때에 보이게 한다. */
    val showsMoveReview: Boolean,
)

/** 형세 값([ownership] · [whiteScoreLead])은 [AnalysisUiState]와 같이 이미 걸러졌다. */
internal data class ScoreUiState(
    val text: String,
    /** 점수 그래프의 승률 — 그래프는 유료가 아니라 누구에게나 실린다. */
    val whiteWinRate: Double?,
    /** 판에 그릴 영역. 끝난 판이면 「형세 보기」를 켜지 않았어도, 누구에게나 있다. 승급 대국은 끝날 때까지 없다(#219). */
    val ownership: OwnershipEstimate?,
    /** 「형세 보기」가 켜져 있는 동안 그 단추가 말하는 점수 차. */
    val whiteScoreLead: Double?,
    val snapshots: List<ScoreSnapshot>,
    val isGraphExpanded: Boolean,
)

internal data class ResumePromptState(
    val snapshot: SavedGameSnapshot,
)

internal enum class GameActionButtonRole {
    Pass,
    Undo,
    TopMoves,
    Eval,
}

internal data class GameActionButtonState(
    val role: GameActionButtonRole,
    val label: String,
    val event: GameUiEvent,
    val enabled: Boolean,
    val isFilled: Boolean,
)

internal fun buildGameActionButtonStates(input: GameScreenStateInput): List<GameActionButtonState> {
    val canPlayOnBoard = !input.isGameEnded &&
        input.matchSeats.current.canAcceptBoardInput

    /**
     * **승급 대국에서는 대국 중 도움이 전부 꺼진다**(백로그 #219, 사용자 2026-10-06) — 형세 보기 · 추천 수 · 무르기.
     * 재는 것은 스스로 둔 수여야 한다. 켜 둔 「매 수 형세」·「매 수 추천」도 이 판에서는 **꺼진 것으로 보이고 눌리지 않는다**
     * (설정은 그대로 남아 다음 일반 대국에서 다시 켜져 있다). 판이 끝나면 풀린다 — 종국의 영역 표시는 누구에게나 보인다.
     */
    val isRankMeasureGame = input.playerSetup.isRankMeasure() && !input.isGameEnded

    /**
     * 코칭 버튼(형세 판단·추천 수)이 지금 눌릴 수 있는가.
     *
     * **두 버튼이 같은 조건을 쓰는 것이 핵심이다**(2026-08-30). 예전에는 추천 수만
     * `!isGameEnded && isEngineReady`였고 형세는 `isEngineReady || LocalTwoPlayer`라 갈라져 있었다.
     * 그래서 대국이 끝났거나 새 대국을 준비하는 동안 **형세 버튼만 눌렸고, 누르면 1회권이 실제로
     * 차감됐다**(실기 확인: 9 → 8 → 7). 확인 팝업 없이 바로 쓰는 설계라(`PaidFeatureGate`) 사용자는
     * 아무것도 못 본 채 표만 잃는다.
     *
     * `isEngineBusy`까지 보는 이유: AI가 생각하는 중에는 분석을 요청해 봐야 지금 국면의 답이
     * 아니다. `isEngineReady`는 "엔진이 떴는가"일 뿐 "지금 한가한가"가 아니다.
     *
     * ⚠️ **`isEngineBlockingBusy`가 아니라 `isEngineBusy`를 본다.** 느슨하게 잡으면 안 된다 —
     * 요청을 실제로 받아 주는 쪽(`buildScoreEstimateRequestPlan`, `shouldRequestTopMoveAnalysis`)이
     * **`isEngineBusy`에서 거절**하기 때문이다. 버튼이 그보다 넓게 열려 있으면 그 틈에서 표만
     * 나가고 아무것도 안 나온다. 규칙은 하나다: **버튼은 요청이 받아들여질 때만 눌린다.**
     *
     * 그래서 배경 분석이 도는 짧은 창에서도 잠긴다. 이는 의도된 후퇴다 — 잠깐 못 누르는 불편이
     * 표를 잃는 것보다 낫다.
     *
     * 사람끼리 두는 대국([MatchMode.LocalTwoPlayer])은 엔진 없이도 형세를 볼 수 있어야 하므로
     * 그 예외는 남긴다 — 다만 대국이 끝난 뒤에는 마찬가지로 막는다. 종국 후에는 형세가 이미
     * 무료로 그려지므로(`GamePlaySection`) 그때 눌러 봐야 표만 닳는다.
     *
     * ⚠️ **수순 0수 조건은 여기 없다 — 형세 쪽으로 옮겼다**([canRequestEval], 2026-09-18).
     *
     * 무르기 직후 두 버튼이 잠깐 꺼지는 것도 이 조건이다 — 의도된 동작(refactor backlog #104,
     * `EngineOperationKind.isBlocking` 위 주석).
     */
    val coachingGateOpen = !input.isGameEnded && !input.isEngineBusy && !isRankMeasureGame

    /**
     * **빈 판에서는 형세를 볼 것이 없다**(백로그 #43, 2026-08-30 사용자 제보). 덤만 반영된
     * 자명한 값인데 1회권만 나갔다. 접바둑도 함께 덮인다 — 배석 돌은 [GameState.moves]에
     * 들어가지 않아 수순 0수이고, 정해진 배석 그대로라 역시 볼 것이 없다.
     *
     * ## ⚠️ 2026-09-18: 이 조건이 **추천 수까지 덮던 것을 사용자가 되돌렸다**
     * #43은 *"추천 수는 정석 첫수라 판단할 것이 없다"* 며 두 버튼을 함께 막았다. 사용자 제보로
     * 그 전제가 뒤집혔다 — *"첫수를 둬야 하는 상황에서도 어디다 둘지 추천받을 수 있어야 한다."*
     * 형세와 추천 수는 **빈 판에서 성질이 다르다**: 형세는 아직 **답이 없고**(둔 돌이 없다),
     * 추천 수는 **답이 있다**(첫 수를 어디 둘지). 그래서 조건을 둘로 갈랐다.
     *
     * ⚠️ **다시 묶지 말 것** — 묶는 순간 첫 수를 두려는 사람이 코치를 못 부른다.
     */
    val hasPlayedMove = input.gameState.moves.isNotEmpty()

    /**
     * 형세 판단은 사람 차례가 아니어도 요청할 수 있다 — `buildScoreEstimateRequestPlan`이 좌석을
     * 보지 않기 때문이다. 사람끼리 두는 대국은 엔진 없이도 국소 계가로 답을 주므로 그 예외를 남긴다.
     */
    val canRequestEval = coachingGateOpen &&
        hasPlayedMove &&
        (input.isEngineReady || input.matchMode == MatchMode.LocalTwoPlayer)

    /**
     * 추천 수는 **사람 차례에만** 요청할 수 있다 — `shouldRequestTopMoveAnalysis`가 좌석까지 본다
     * (`playerSetup.seatFor(nextPlayer).isHuman`). 그 조건을 여기서 빠뜨리면 AI 차례에 버튼이
     * 살아 있고, 눌러도 요청이 거절되며 표만 나간다.
     *
     * ⚠️ **[hasPlayedMove]를 보지 않는다 — 일부러다**(2026-09-18 사용자 제보). 첫 수를 두려는
     * 사람이야말로 *"어디다 둘지"* 를 묻는다. 요청을 받아 주는 쪽(`shouldRequestTopMoveAnalysis`)도
     * 수순을 보지 않으므로, 버튼이 열려 있어도 **표만 나가고 아무것도 안 나오는 일은 없다**
     * (이 파일이 지키는 규칙: *"버튼은 요청이 받아들여질 때만 눌린다"*).
     */
    val canRequestTopMoves = coachingGateOpen &&
        input.isEngineReady &&
        input.matchSeats.current.isHuman

    /**
     * **이미 켜 둔 토글은 언제나 끌 수 있어야 한다.** 게이트가 닫혔다고 켜진 표시까지 잠그면
     * 사용자가 그것을 끄지 못한 채 갇힌다(`buildGameScreenStateKeepsTopMovesButtonActiveWhileBusyWhenToggleIsOn`이
     * 고정한 기존 결정). 끄는 탭은 표를 쓰지도 않는다(`decidePaidFeatureUse`).
     */
    fun coachingButtonEnabled(isFilled: Boolean, canRequest: Boolean): Boolean = isFilled || canRequest

    // 승급 대국에서는 켜 둔 토글도 꺼진 것으로 그린다 — 켜진 채 잠기면 "끌 수 있어야 한다"는 위 규칙과 부딪히고, 실제로도 아무것도 안 나온다.
    val topMovesShownAsOn = input.topMovesEnabled && !isRankMeasureGame
    val evalShownAsOn = input.uxOptions.showOwnershipOverlay && !isRankMeasureGame

    return listOf(
        GameActionButtonState(
            role = GameActionButtonRole.Pass,
            label = "Pass",
            event = GameUiEvent.Pass,
            enabled = canPlayOnBoard,
            isFilled = true,
        ),
        GameActionButtonState(
            role = GameActionButtonRole.Undo,
            label = "Undo",
            event = GameUiEvent.UndoLastTurn,
            // Always enabled regardless of engine-busy state -- undoLastTurn()
            // (application/undo/UndoController.kt) applies locally immediately
            // and safely, no matter what the engine is doing.
            // 켜짐의 조건은 "누르면 실제로 물러나는가"다(`canUndoLastTurn`, 백로그 #242) — 무를 수가 없는데 눌리면
            // 이 판의 무료 무르기가 헛되이 닳는다(백을 잡고 AI의 첫 수만 놓인 때가 그 자리였다).
            // `!isGameEnded`(QA-06, 2026-11-23) — 끝난 판엔 무르기가 안 그려지지만(#185), 새 판 준비 중엔 이 칸이 무르기로 돌아오고
            //   `canUndoLastTurn`은 종국을 보지 않아 앞 판의 수순을 무를 수 있었다.
            enabled = !input.isGameEnded && canUndoLastTurn(input.gameState, input.matchMode, input.playerSetup) && !isRankMeasureGame,
            isFilled = false,
        ),
        GameActionButtonState(
            role = GameActionButtonRole.TopMoves,
            label = "Best",
            event = GameUiEvent.ToggleTopMoves,
            enabled = coachingButtonEnabled(topMovesShownAsOn, canRequestTopMoves),
            isFilled = topMovesShownAsOn,
        ),
        GameActionButtonState(
            role = GameActionButtonRole.Eval,
            label = "Eval",
            event = GameUiEvent.ToggleEvalWithGradient,
            enabled = coachingButtonEnabled(evalShownAsOn, canRequestEval),
            isFilled = evalShownAsOn,
        ),
    )
}
