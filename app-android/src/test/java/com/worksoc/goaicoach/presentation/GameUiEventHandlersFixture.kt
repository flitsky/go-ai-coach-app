package com.worksoc.goaicoach.presentation

import com.worksoc.goaicoach.application.premium.state.PaidFeatureRequest
import com.worksoc.goaicoach.application.savedgame.SavedGameSnapshot
import com.worksoc.goaicoach.match.AutoPlayDelaySetting
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.shared.domain.BoardSize
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.domain.Ruleset
import com.worksoc.goaicoach.shared.domain.StoneColor
import com.worksoc.goaicoach.shared.policy.SearchTimeSettings

/** 관심 있는 손잡이만 적는 시험용 묶음 — 나머지는 아무 일도 하지 않는다. 유료 기능의 문은 기본이 「열림」이다. */
internal fun gameUiEventHandlers(
    runPaidFeature: (PaidFeatureRequest, () -> Unit) -> Unit = { _, action -> action() },
    currentPlayer: () -> StoneColor = { StoneColor.Black },
    isTopMovesEnabled: () -> Boolean = { false },
    startConfiguredGame: () -> Unit = {},
    copyDebugReport: () -> Unit = {},
    showEngineBenchmark: () -> Unit = {},
    toggleEvalWithGradient: () -> Unit = {},
    showTopMoves: (everyMove: Boolean) -> Unit = {},
    hideTopMoves: () -> Unit = {},
    undoLastTurn: () -> Unit = {},
    submitMove: (Move) -> Unit = {},
    resignCurrentGame: () -> Unit = {},
    dismissResumePrompt: () -> Unit = {},
    acceptCacheOptimizationPrompt: () -> Unit = {},
    dismissCacheOptimizationPrompt: () -> Unit = {},
    restoreSavedSession: (SavedGameSnapshot) -> Unit = {},
    changePlayerSetup: (PlayerSetup) -> Unit = {},
    changeAutoPlayDelay: (AutoPlayDelaySetting) -> Unit = {},
    changeSearchTimeSettings: (SearchTimeSettings) -> Unit = {},
    changeBoardSize: (BoardSize) -> Unit = {},
    changeScoringRule: (Ruleset) -> Unit = {},
    changeKomi: (Double) -> Unit = {},
    updateUxOptions: ((KaTrainUxOptions) -> KaTrainUxOptions) -> Unit = {},
    changeHandicapCount: (Int) -> Unit = {},
    forceResetEngine: () -> Unit = {},
    retryTimedOutAiTurn: () -> Unit = {},
    answerAiResignation: (Boolean) -> Unit = {},
    restartTurnClock: () -> Unit = {},
): GameUiEventHandlers =
    buildGameUiEventHandlers(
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
        reportEngineTurnWatchdogTriggered = { _, _ -> },
        forceResetEngine = forceResetEngine,
        retryTimedOutAiTurn = retryTimedOutAiTurn,
        answerAiResignation = answerAiResignation,
        restartTurnClock = restartTurnClock,
    )
