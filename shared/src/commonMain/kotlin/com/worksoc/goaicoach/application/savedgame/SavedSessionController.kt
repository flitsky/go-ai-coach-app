package com.worksoc.goaicoach.application.savedgame

import com.worksoc.goaicoach.application.diagnostic.DiagnosticEventLogPort
import com.worksoc.goaicoach.application.engine.EngineScoringClient
import com.worksoc.goaicoach.application.score.RestoredGameSyncRunRequest
import com.worksoc.goaicoach.application.score.ScoreSyncCompletionApplyPlan
import com.worksoc.goaicoach.application.score.runRestoredGameSyncApplication
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.policy.EngineOperationRequest
import com.worksoc.goaicoach.shared.policy.EngineTimeoutPolicy
import com.worksoc.goaicoach.shared.policy.PlayLevelSetting
import com.worksoc.goaicoach.shared.policy.SearchTimeSettings

class SavedSessionController(
    private val engineClient: EngineScoringClient,
    private val diagnosticEventLog: DiagnosticEventLogPort,
    private val defaultPlayLevel: PlayLevelSetting,
    private val isEngineBusy: () -> Boolean,
    private val isEngineReady: () -> Boolean,
    private val currentSearchTimeSettings: () -> SearchTimeSettings,
    private val currentEngineProfile: () -> EngineProfile,
    private val currentSessionGeneration: () -> Long,
    private val timeoutPolicy: (EngineProfile) -> EngineTimeoutPolicy,
    private val currentGameState: () -> GameState,
    private val onEngineMessage: (String) -> Unit,
    private val applySavedGameRestorePlan: (SavedGameRestorePlan) -> Unit,
    private val launchEngineOperation: (EngineOperationRequest, suspend () -> Unit) -> Unit,
    private val applyScoreSyncCompletion: (ScoreSyncCompletionApplyPlan) -> GameState?,
    private val requestFollowUpAnalysis: (GameState) -> Unit,
) {
    /**
     * 저장된 판을 되살린다. 되살렸으면 참 — 거짓이면(엔진이 다른 일을 하는 중) 아무것도 바뀌지 않았으니, 부른 쪽도 화면을
     * 옮기거나 저장분을 지우면 안 된다. 결과를 안 보고 넘어가던 때는 빈 판이 열리고 저장된 판이 사라졌다.
     */
    fun restore(snapshot: SavedGameSnapshot): Boolean {
        val result = runSavedGameRestoreApplication(
            SavedGameRestoreRunRequest(
                snapshot = snapshot,
                currentProfile = currentEngineProfile(),
                defaultPlayLevel = defaultPlayLevel,
                isEngineBusy = isEngineBusy(),
                isEngineReady = isEngineReady(),
                searchTimeSettings = currentSearchTimeSettings(),
                showMessage = onEngineMessage,
                applyRestore = applySavedGameRestorePlan,
            ),
        )
        if (result !is SavedGameRestoreRunResult.Restored) return false
        if (!result.syncEngineAfterRestore) return true

        runRestoredGameSyncApplication(
            RestoredGameSyncRunRequest(
                engineClient = engineClient,
                state = result.gameState,
                profile = result.engineProfile,
                sessionGeneration = currentSessionGeneration(),
                timeoutPolicy = timeoutPolicy(result.engineProfile),
                diagnosticEventLog = diagnosticEventLog,
                currentState = currentGameState,
                currentSessionGeneration = currentSessionGeneration,
                runEngineOperation = launchEngineOperation,
                applyCompletion = applyScoreSyncCompletion,
                requestFollowUpAnalysis = requestFollowUpAnalysis,
                scoreSnapshots = result.scoreSnapshots,
            ),
        )
        return true
    }
}
