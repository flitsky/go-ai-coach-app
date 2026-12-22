package com.worksoc.goaicoach.presentation

import com.worksoc.goaicoach.application.engine.operation.EngineActivityIndicator
import com.worksoc.goaicoach.application.premium.state.PaidDisplays
import com.worksoc.goaicoach.application.session.GameSessionControllerState

internal object GoCoachScreenStateAssembler {
    data class Input(
        val controller: GameSessionControllerState,
        val uxOptions: KaTrainUxOptions,
        val paidDisplays: PaidDisplays,
        val engineRuntime: EngineRuntime,
        val displayRuntime: DisplayRuntime,
    )

    data class EngineRuntime(
        val name: String,
        val diagnostic: String,
        val isReady: Boolean,
        val isBusy: Boolean,
        val isBlockingBusy: Boolean,
        val activityIndicator: EngineActivityIndicator? = null,
        val engineTurnWaitCompletionSeq: Int = 0,
        val hasCompletedStartup: Boolean,
    )

    data class DisplayRuntime(
        val analysisCacheStats: String,
        val isScoreGraphExpanded: Boolean,
        val turnTimeText: String,
    )

    fun assemble(input: Input): GameScreenState =
        buildGameScreenState(
            buildGameScreenStateInput(
                controller = input.controller,
                uxOptions = input.uxOptions,
                paidDisplays = input.paidDisplays,
                engineName = input.engineRuntime.name,
                engineDiagnostic = input.engineRuntime.diagnostic,
                isEngineReady = input.engineRuntime.isReady,
                isEngineBusy = input.engineRuntime.isBusy,
                isEngineBlockingBusy = input.engineRuntime.isBlockingBusy,
                engineActivityIndicator = input.engineRuntime.activityIndicator,
                engineTurnWaitCompletionSeq = input.engineRuntime.engineTurnWaitCompletionSeq,
                analysisCacheStats = input.displayRuntime.analysisCacheStats,
                isScoreGraphExpanded = input.displayRuntime.isScoreGraphExpanded,
                turnTimeText = input.displayRuntime.turnTimeText,
                hasCompletedEngineStartup = input.engineRuntime.hasCompletedStartup,
            ),
        )
}
