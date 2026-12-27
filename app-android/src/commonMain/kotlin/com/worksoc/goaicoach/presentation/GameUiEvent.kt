package com.worksoc.goaicoach.presentation

import com.worksoc.goaicoach.application.premium.state.FeatureId
import com.worksoc.goaicoach.application.premium.state.PaidFeatureRequest
import com.worksoc.goaicoach.application.savedgame.SavedGameSnapshot
import com.worksoc.goaicoach.match.AutoPlayDelaySetting
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.shared.domain.BoardCoordinate
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.policy.SearchTimeSettings

/** 대국 메뉴·설정의 「매 수마다」 스위치 셋 — 저마다 유료 기능 하나에 묶인다(백로그 #313). */
internal enum class EveryMoveDisplay(val featureId: FeatureId) {
    Eval(FeatureId.Eval),
    TopMoves(FeatureId.TopMoves),
    MoveReview(FeatureId.MoveReview),
}

internal sealed interface GameUiEvent {
    data object StartConfiguredGame : GameUiEvent
    data object CopyDebugReport : GameUiEvent
    data object ShowEngineBenchmark : GameUiEvent

    /** 대국 화면의 「추천 수」 단추 — 이번 수 동안의 표시다. 상시 표시는 [ChangeEveryMoveDisplay]. */
    data object ToggleTopMoves : GameUiEvent

    /** 대국 화면의 「형세 보기」 단추 — 위와 같다. */
    data object ToggleEvalWithGradient : GameUiEvent

    /** 메뉴·설정의 「매 수마다」 스위치. 단추와 다른 이벤트인 것이 중요하다 — 값을 치르는 길이 다르다([PaidFeatureRequest]). */
    data class ChangeEveryMoveDisplay(
        val display: EveryMoveDisplay,
        val enabled: Boolean,
    ) : GameUiEvent

    data object UndoLastTurn : GameUiEvent
    data object Pass : GameUiEvent
    data object ResignCurrentGame : GameUiEvent
    data object DismissResumePrompt : GameUiEvent
    data object AcceptCacheOptimizationPrompt : GameUiEvent
    data object DismissCacheOptimizationPrompt : GameUiEvent

    /** AI의 기권 제안에 대한 답(백로그 #213) — 받아들이면 AI가 기권해 대국이 끝나고, 아니면 계속 둔다. */
    data class AnswerAiResignation(
        val accepted: Boolean,
    ) : GameUiEvent

    data class ResumeSavedSession(
        val snapshot: SavedGameSnapshot,
    ) : GameUiEvent

    data class PlayAt(
        val coordinate: BoardCoordinate,
    ) : GameUiEvent

    data class SubmitMove(
        val move: Move,
    ) : GameUiEvent

    data class ChangePlayerSetup(
        val setup: PlayerSetup,
    ) : GameUiEvent

    data class ChangeAutoPlayDelay(
        val setting: AutoPlayDelaySetting,
    ) : GameUiEvent

    data class ChangeSearchTimeSettings(
        val settings: SearchTimeSettings,
    ) : GameUiEvent

    data class ChangeBoardSize(
        val boardSize: BoardSize,
    ) : GameUiEvent

    data class ChangeScoringRule(
        val ruleset: Ruleset,
    ) : GameUiEvent

    data class ChangeKomi(
        val komi: Double,
    ) : GameUiEvent

    /** 표시 설정을 바꾼다. ⚠️ 유료 표시(「매 수마다」 형세 · 착수 평가)는 이 이벤트로 켜지지 않는다 — [ChangeEveryMoveDisplay]뿐이다. */
    data class ChangeUxOptions(
        val options: KaTrainUxOptions,
    ) : GameUiEvent

    data class ChangeHandicapCount(
        val count: Int,
    ) : GameUiEvent

    data class ReportEngineTurnWatchdogTriggered(
        val elapsedMillis: Long,
        val thresholdMillis: Long,
    ) : GameUiEvent

    data object ForceResetEngine : GameUiEvent

    /**
     * 시간 초과로 끝난 AI 차례 뒤의 「한 번 더 기다리기」(refactor backlog #74, 설계 C-10 상태 B) — 같은 국면을 같은
     * 예산으로 다시 요청한다. 탐색이 아직 도는 동안(상태 A)의 같은 버튼은 이 이벤트를 내지 않는다(팝업만 닫고
     * 와치독을 다시 건다 — 막힌 GTP 탐색은 프로세스를 죽이지 않고는 다시 요청할 수 없다).
     */
    data object RetryTimedOutAiTurn : GameUiEvent

    /** 지금 차례의 시계를 새로 연다 — 첫 판 안내가 판을 막은 시간을 둘 사람의 시간에 넣지 않는다(QA-21, 2026-11-23). 무르기와 같은 `restartCurrentTurn`. */
    data object RestartTurnClock : GameUiEvent
}

internal data class GameUiEventHandlers(
    /**
     * **유료 기능의 문**(백로그 #313) — 형세 · 추천 수 · 무르기 · 「매 수마다」는 전부 이것을 지나야 실행된다. 넘긴 동작을 부를지, 값을
     * 받고 부를지, 구매 안내를 띄울지는 문(`PaidFeatureGate`)이 정한다. ⚠️ **기본값을 두지 않는다** — 빠뜨리면 확인 없이 열린다.
     */
    val runPaidFeature: (request: PaidFeatureRequest, action: () -> Unit) -> Unit,
    val currentPlayer: () -> StoneColor,
    val isTopMovesEnabled: () -> Boolean,
    val startConfiguredGame: () -> Unit,
    val copyDebugReport: () -> Unit,
    val showEngineBenchmark: () -> Unit,
    val toggleEvalWithGradient: () -> Unit,
    /** `everyMove` — 「매 수 추천」 스위치가 켠 것인가. 참이면 지금 못 물어보는 때에도 설정은 켜진다. */
    val showTopMoves: (everyMove: Boolean) -> Unit,
    val hideTopMoves: () -> Unit,
    val undoLastTurn: () -> Unit,
    val submitMove: (Move) -> Unit,
    val resignCurrentGame: () -> Unit,
    val dismissResumePrompt: () -> Unit,
    val acceptCacheOptimizationPrompt: () -> Unit,
    val dismissCacheOptimizationPrompt: () -> Unit,
    val restoreSavedSession: (SavedGameSnapshot) -> Unit,
    val changePlayerSetup: (PlayerSetup) -> Unit,
    val changeAutoPlayDelay: (AutoPlayDelaySetting) -> Unit,
    val changeSearchTimeSettings: (SearchTimeSettings) -> Unit,
    val changeBoardSize: (BoardSize) -> Unit,
    val changeScoringRule: (Ruleset) -> Unit,
    val changeKomi: (Double) -> Unit,
    /** 표시 설정을 고쳐 쓴다 — 무엇을 고칠 수 있는지는 [dispatchGameUiEvent]가 정하고, 셸은 받은 대로 적용만 한다. */
    val updateUxOptions: ((KaTrainUxOptions) -> KaTrainUxOptions) -> Unit,
    val changeHandicapCount: (Int) -> Unit,
    val reportEngineTurnWatchdogTriggered: (elapsedMillis: Long, thresholdMillis: Long) -> Unit,
    val forceResetEngine: () -> Unit,
    val retryTimedOutAiTurn: () -> Unit,
    val answerAiResignation: (Boolean) -> Unit,
    val restartTurnClock: () -> Unit = {},
)

internal fun buildGameUiEventHandlers(
    runPaidFeature: (request: PaidFeatureRequest, action: () -> Unit) -> Unit,
    currentPlayer: () -> StoneColor,
    isTopMovesEnabled: () -> Boolean,
    startConfiguredGame: () -> Unit,
    copyDebugReport: () -> Unit,
    showEngineBenchmark: () -> Unit,
    toggleEvalWithGradient: () -> Unit,
    showTopMoves: (everyMove: Boolean) -> Unit,
    hideTopMoves: () -> Unit,
    undoLastTurn: () -> Unit,
    submitMove: (Move) -> Unit,
    resignCurrentGame: () -> Unit,
    dismissResumePrompt: () -> Unit,
    acceptCacheOptimizationPrompt: () -> Unit,
    dismissCacheOptimizationPrompt: () -> Unit,
    restoreSavedSession: (SavedGameSnapshot) -> Unit,
    changePlayerSetup: (PlayerSetup) -> Unit,
    changeAutoPlayDelay: (AutoPlayDelaySetting) -> Unit,
    changeSearchTimeSettings: (SearchTimeSettings) -> Unit,
    changeBoardSize: (BoardSize) -> Unit,
    changeScoringRule: (Ruleset) -> Unit,
    changeKomi: (Double) -> Unit,
    updateUxOptions: ((KaTrainUxOptions) -> KaTrainUxOptions) -> Unit,
    changeHandicapCount: (Int) -> Unit,
    reportEngineTurnWatchdogTriggered: (elapsedMillis: Long, thresholdMillis: Long) -> Unit,
    forceResetEngine: () -> Unit,
    retryTimedOutAiTurn: () -> Unit,
    answerAiResignation: (Boolean) -> Unit,
    restartTurnClock: () -> Unit = {},
): GameUiEventHandlers =
    GameUiEventHandlers(
        runPaidFeature = runPaidFeature,
        currentPlayer = currentPlayer,
        isTopMovesEnabled = isTopMovesEnabled,
        startConfiguredGame = startConfiguredGame,
        copyDebugReport = copyDebugReport,
        showEngineBenchmark = showEngineBenchmark,
        toggleEvalWithGradient = toggleEvalWithGradient,
        showTopMoves = showTopMoves,
        hideTopMoves = hideTopMoves,
        undoLastTurn = undoLastTurn,
        submitMove = submitMove,
        resignCurrentGame = resignCurrentGame,
        dismissResumePrompt = dismissResumePrompt,
        acceptCacheOptimizationPrompt = acceptCacheOptimizationPrompt,
        dismissCacheOptimizationPrompt = dismissCacheOptimizationPrompt,
        restoreSavedSession = restoreSavedSession,
        changePlayerSetup = changePlayerSetup,
        changeAutoPlayDelay = changeAutoPlayDelay,
        changeSearchTimeSettings = changeSearchTimeSettings,
        changeBoardSize = changeBoardSize,
        changeScoringRule = changeScoringRule,
        changeKomi = changeKomi,
        updateUxOptions = updateUxOptions,
        changeHandicapCount = changeHandicapCount,
        reportEngineTurnWatchdogTriggered = reportEngineTurnWatchdogTriggered,
        forceResetEngine = forceResetEngine,
        retryTimedOutAiTurn = retryTimedOutAiTurn,
        answerAiResignation = answerAiResignation,
        restartTurnClock = restartTurnClock,
    )

internal fun dispatchGameUiEvent(
    event: GameUiEvent,
    handlers: GameUiEventHandlers,
) {
    when (event) {
        GameUiEvent.StartConfiguredGame -> handlers.startConfiguredGame()
        GameUiEvent.CopyDebugReport -> handlers.copyDebugReport()
        GameUiEvent.ShowEngineBenchmark -> handlers.showEngineBenchmark()
        GameUiEvent.ToggleEvalWithGradient ->
            handlers.runPaidFeature(PaidFeatureRequest.ThisMove(FeatureId.Eval), handlers.toggleEvalWithGradient)
        GameUiEvent.ToggleTopMoves ->
            handlers.runPaidFeature(PaidFeatureRequest.ThisMove(FeatureId.TopMoves)) {
                if (handlers.isTopMovesEnabled()) handlers.hideTopMoves() else handlers.showTopMoves(false)
            }
        is GameUiEvent.ChangeEveryMoveDisplay ->
            handlers.runPaidFeature(PaidFeatureRequest.EveryMove(event.display.featureId, turningOn = event.enabled)) {
                when (event.display) {
                    // 추천 수는 표시 설정이 아니라 세션 설정에 있다.
                    EveryMoveDisplay.TopMoves -> if (event.enabled) handlers.showTopMoves(true) else handlers.hideTopMoves()
                    EveryMoveDisplay.Eval -> handlers.updateUxOptions { it.copy(showOwnershipOverlay = event.enabled) }
                    EveryMoveDisplay.MoveReview -> handlers.updateUxOptions { it.copy(showMoveReview = event.enabled) }
                }
            }
        GameUiEvent.UndoLastTurn -> handlers.runPaidFeature(PaidFeatureRequest.UndoOnce, handlers.undoLastTurn)
        GameUiEvent.Pass -> handlers.submitMove(Move.Pass(handlers.currentPlayer()))
        GameUiEvent.ResignCurrentGame -> handlers.resignCurrentGame()
        GameUiEvent.DismissResumePrompt -> handlers.dismissResumePrompt()
        GameUiEvent.AcceptCacheOptimizationPrompt -> handlers.acceptCacheOptimizationPrompt()
        GameUiEvent.DismissCacheOptimizationPrompt -> handlers.dismissCacheOptimizationPrompt()
        is GameUiEvent.AnswerAiResignation -> handlers.answerAiResignation(event.accepted)
        is GameUiEvent.ResumeSavedSession -> handlers.restoreSavedSession(event.snapshot)
        is GameUiEvent.PlayAt -> handlers.submitMove(Move.Play(handlers.currentPlayer(), event.coordinate))
        is GameUiEvent.SubmitMove -> handlers.submitMove(event.move)
        is GameUiEvent.ChangePlayerSetup -> handlers.changePlayerSetup(event.setup)
        is GameUiEvent.ChangeAutoPlayDelay -> handlers.changeAutoPlayDelay(event.setting)
        is GameUiEvent.ChangeSearchTimeSettings -> handlers.changeSearchTimeSettings(event.settings)
        is GameUiEvent.ChangeBoardSize -> handlers.changeBoardSize(event.boardSize)
        is GameUiEvent.ChangeScoringRule -> handlers.changeScoringRule(event.ruleset)
        is GameUiEvent.ChangeKomi -> handlers.changeKomi(event.komi)
        is GameUiEvent.ChangeUxOptions -> handlers.updateUxOptions { it.withFreeOptionsOf(event.options) }
        is GameUiEvent.ChangeHandicapCount -> handlers.changeHandicapCount(event.count)
        is GameUiEvent.ReportEngineTurnWatchdogTriggered ->
            handlers.reportEngineTurnWatchdogTriggered(event.elapsedMillis, event.thresholdMillis)
        GameUiEvent.ForceResetEngine -> handlers.forceResetEngine()
        GameUiEvent.RetryTimedOutAiTurn -> handlers.retryTimedOutAiTurn()
        GameUiEvent.RestartTurnClock -> handlers.restartTurnClock()
    }
}
