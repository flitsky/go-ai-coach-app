package com.worksoc.goaicoach.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.worksoc.goaicoach.GoCoachAppWiringContext
import com.worksoc.goaicoach.application.analysis.AnalysisResultCache
import com.worksoc.goaicoach.application.analysis.PositionAnalysisCacheOptimizationUiState
import com.worksoc.goaicoach.application.analysis.UndoAnalysisRestoreCache
import com.worksoc.goaicoach.application.auth.port.AuthClientPort
import com.worksoc.goaicoach.application.botcharacter.isBotCharacterPerkActive
import com.worksoc.goaicoach.application.botcharacter.isFreeUseMatch
import com.worksoc.goaicoach.application.botcharacter.matchOpponentCharacter
import com.worksoc.goaicoach.application.contract.GameSessionRuntimeState
import com.worksoc.goaicoach.application.debugreport.ClipboardPort
import com.worksoc.goaicoach.application.debugreport.DebugReportMirrorPort
import com.worksoc.goaicoach.application.debugreport.UserNoticePort
import com.worksoc.goaicoach.application.device.DeviceIdentityStorePort
import com.worksoc.goaicoach.application.diagnostic.DiagnosticEventLogPort
import com.worksoc.goaicoach.application.engine.EngineBenchmarkStorePort
import com.worksoc.goaicoach.application.engine.EngineBenchmarkUiState
import com.worksoc.goaicoach.application.engine.EngineSessionClient
import com.worksoc.goaicoach.application.engine.EngineStartupRunRequest
import com.worksoc.goaicoach.application.engine.operation.EngineActivityIndicator
import com.worksoc.goaicoach.application.engine.operation.EngineOperationLifecycleController
import com.worksoc.goaicoach.application.engine.runEngineStartupApplication
import com.worksoc.goaicoach.application.gamehistory.adoptRemeasuredScores
import com.worksoc.goaicoach.application.gamehistory.runGameHistoryAppendIfCompleted
import com.worksoc.goaicoach.application.orchestration.GameSessionDisplayStateApplier
import com.worksoc.goaicoach.application.preferences.UserPreferencesAutosaveRequest
import com.worksoc.goaicoach.application.preferences.UserPreferencesStorePort
import com.worksoc.goaicoach.application.preferences.buildInitialUserPreferencesPlan
import com.worksoc.goaicoach.application.preferences.runUserPreferencesAutosave
import com.worksoc.goaicoach.application.premium.app.saveMergingClaimedFeatures
import com.worksoc.goaicoach.application.premium.port.PremiumStateStorePort
import com.worksoc.goaicoach.application.premium.state.FeatureAccess
import com.worksoc.goaicoach.application.premium.state.FeatureAccessPolicy
import com.worksoc.goaicoach.application.premium.state.FeatureId
import com.worksoc.goaicoach.application.premium.state.MatchInPlay
import com.worksoc.goaicoach.application.rankmeasure.rankMeasureMatchup
import com.worksoc.goaicoach.application.rankmeasure.withBoardOfRestoredGame
import com.worksoc.goaicoach.application.rankmeasure.withEndedRankMeasureGame
import com.worksoc.goaicoach.application.runtime.RuntimeEventLogPort
import com.worksoc.goaicoach.application.runtime.RuntimeLogContext
import com.worksoc.goaicoach.application.runtime.runtimeAppStartLog
import com.worksoc.goaicoach.application.runtime.runtimeScoreSnapshotsChangedLog
import com.worksoc.goaicoach.application.savedgame.SavedGamePersistenceRunRequest
import com.worksoc.goaicoach.application.savedgame.SavedSessionPromptRunRequest
import com.worksoc.goaicoach.application.savedgame.SavedSessionUiState
import com.worksoc.goaicoach.application.savedgame.buildEndedGameRestoreDisplayPlan
import com.worksoc.goaicoach.application.savedgame.runSavedGamePersistenceApplication
import com.worksoc.goaicoach.application.savedgame.runSavedSessionPromptApplication
import com.worksoc.goaicoach.application.score.FinalScoreDisplayPlan
import com.worksoc.goaicoach.application.score.ProvisionalScoreRefineAttempt
import com.worksoc.goaicoach.application.score.ProvisionalScoreRefineInput
import com.worksoc.goaicoach.application.session.AutoAiTurnUiState
import com.worksoc.goaicoach.application.session.GameSessionAnalysisState
import com.worksoc.goaicoach.application.session.GameSessionControllerState
import com.worksoc.goaicoach.application.session.GameSessionCoreState
import com.worksoc.goaicoach.application.session.GameSessionMoveReviewState
import com.worksoc.goaicoach.application.session.GameSessionScoreState
import com.worksoc.goaicoach.application.session.GameSessionSettingsState
import com.worksoc.goaicoach.application.session.GameSessionStateHolder
import com.worksoc.goaicoach.application.session.GameSessionTurnTimeState
import com.worksoc.goaicoach.application.session.runTurnAutomationTriggerEffect
import com.worksoc.goaicoach.application.session.toRuntimeLogContext
import com.worksoc.goaicoach.application.time.currentEpochMillis
import com.worksoc.goaicoach.application.topmoves.TopMoveAnalysisDeferral
import com.worksoc.goaicoach.application.undo.PostUndoSyncSlot
import com.worksoc.goaicoach.engine.EngineIdentity
import com.worksoc.goaicoach.engine.SessionGenerationRelay
import com.worksoc.goaicoach.match.MatchMode
import com.worksoc.goaicoach.match.PlayerSetup
import com.worksoc.goaicoach.match.isRankMeasure
import com.worksoc.goaicoach.platform.DebugReportPlatformInfo
import com.worksoc.goaicoach.presentation.GameUiEvent
import com.worksoc.goaicoach.presentation.GoCoachScreenStateAssembler
import com.worksoc.goaicoach.presentation.applyEvalActivation
import com.worksoc.goaicoach.presentation.buildGameUiEventHandlers
import com.worksoc.goaicoach.presentation.dispatchGameUiEvent
import com.worksoc.goaicoach.presentation.toKaTrainUxOptions
import com.worksoc.goaicoach.recordFinishedGameOnExit
import com.worksoc.goaicoach.shared.diagnostic.DiagnosticEvent
import com.worksoc.goaicoach.shared.diagnostic.DiagnosticSeverity
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.shared.domain.Move
import com.worksoc.goaicoach.shared.enginecontract.EngineProfile
import com.worksoc.goaicoach.shared.policy.EngineTimeoutPolicy
import com.worksoc.goaicoach.shared.policy.PlayLevelSetting
import com.worksoc.goaicoach.ui.account.MyPageScreen
import com.worksoc.goaicoach.ui.foundation.FeatureFlags
import com.worksoc.goaicoach.ui.foundation.LocalAppPlatform
import com.worksoc.goaicoach.ui.foundation.PlatformBackHandler
import com.worksoc.goaicoach.ui.foundation.withPlayConfirmModeGate
import com.worksoc.goaicoach.ui.gamerecord.GameRecordsScreen
import com.worksoc.goaicoach.ui.history.GameHistoryScreen
import com.worksoc.goaicoach.ui.home.GoCoachHomeScreen
import com.worksoc.goaicoach.ui.home.LocalRankMeasureUiState
import com.worksoc.goaicoach.ui.home.RankMeasureChangeDialog
import com.worksoc.goaicoach.ui.home.RankMeasureRecordedEffect
import com.worksoc.goaicoach.ui.home.beginRankMeasureGame
import com.worksoc.goaicoach.ui.home.buildRankMeasureUiState
import com.worksoc.goaicoach.ui.home.leaveRankMeasureGame
import com.worksoc.goaicoach.ui.home.prepareNextRankMeasureGame
import com.worksoc.goaicoach.ui.l10n.LocalUiStrings
import com.worksoc.goaicoach.ui.l10n.ProvideUiLanguage
import com.worksoc.goaicoach.ui.l10n.UiLanguage
import com.worksoc.goaicoach.ui.l10n.UiStrings
import com.worksoc.goaicoach.ui.l10n.leaveGameConfirmBodyFor
import com.worksoc.goaicoach.ui.l10n.leaveGameConfirmTitleFor
import com.worksoc.goaicoach.ui.l10n.resumeSummaryFor
import com.worksoc.goaicoach.ui.monetization.AttendanceRewardClaimDialog
import com.worksoc.goaicoach.ui.monetization.LocalBotCharacterUiState
import com.worksoc.goaicoach.ui.monetization.LocalConsumableUiState
import com.worksoc.goaicoach.ui.monetization.LocalPremiumUiState
import com.worksoc.goaicoach.ui.monetization.OneShotAnalysisAutoClear
import com.worksoc.goaicoach.ui.monetization.PaidFeatureGateHost
import com.worksoc.goaicoach.ui.monetization.PremiumExpiryAutoDisableEffect
import com.worksoc.goaicoach.ui.monetization.PremiumPurchaseRestoreEffect
import com.worksoc.goaicoach.ui.monetization.buildBotCharacterUiState
import com.worksoc.goaicoach.ui.monetization.buildConsumableUiState
import com.worksoc.goaicoach.ui.monetization.buildPremiumUiState
import com.worksoc.goaicoach.ui.monetization.paidDisplaysOf
import com.worksoc.goaicoach.ui.monetization.rememberAppMonetization
import com.worksoc.goaicoach.ui.monetization.rememberPaidFeatureGate
import com.worksoc.goaicoach.ui.play.FinishedGameFlow
import com.worksoc.goaicoach.ui.play.GoCoachContent
import com.worksoc.goaicoach.ui.play.LeaveGameStep
import com.worksoc.goaicoach.ui.play.ProvisionalScoreRefineEffect
import com.worksoc.goaicoach.ui.play.ScoreRecordRemeasureEffect
import com.worksoc.goaicoach.ui.play.leaveGameStepFor
import com.worksoc.goaicoach.ui.play.resignCurrentGameIfAllowed
import com.worksoc.goaicoach.ui.settings.SettingsScreen
import com.worksoc.goaicoach.ui.setup.EngineSetupGateScreen
import com.worksoc.goaicoach.ui.setup.GameSetupLobby
import com.worksoc.goaicoach.ui.setup.HomeTopNotice
import com.worksoc.goaicoach.ui.setup.engineSetupGateVisible
import com.worksoc.goaicoach.ui.splash.SplashVisibility
import com.worksoc.goaicoach.ui.study.StudyEntry
import com.worksoc.goaicoach.ui.study.StudyScreen
import com.worksoc.goaicoach.wireGoCoachControllers
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun GoCoachApp(
    engineClient: EngineSessionClient,
    /**
     * ⚠️ **값이 아니라 공급자다**(백로그 #101 ③단계). 엔진 준비가 화면을 막지 않게 되면서,
     * 이 셋(`mode`·`name`·`diagnostic`)은 **컴포지션이 시작된 뒤에** 도착한다.
     * 값으로 받으면 도착한 답이 [androidx.compose.runtime.LaunchedEffect] 안까지 들어가지
     * 못한다 — 그 블록은 **띄울 때의 값을 붙잡기** 때문이다.
     */
    engineIdentity: () -> EngineIdentity,
    diagnosticEventLog: DiagnosticEventLogPort,
    /**
     * [engineClient]가 세션 세대를 읽는 자리(refactor backlog #18). 세대의 원천인 세션 홀더가 이
     * 함수 안에서 생기므로, 그 자리에서 여기에 잇는다.
     */
    sessionGenerationRelay: SessionGenerationRelay,
) {
    // 색은 바깥(`MainActivity`의 `AppTheme`, #272)이 고른다 — 여기서 정하면 야간 모드를 덮는다.
    MaterialTheme {
        ProvideUiLanguage { selectedLanguage, onLanguageChange ->
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                // 첫 실행 처리(#140, 예전 #51 랜딩)는 아래 화면보다 **바깥**이라야 한다 — 안쪽에 두면
                // 그 저장을 자동저장이 곧바로 덮어쓴다(FirstRunGate.kt의 주석 참고).
                FirstRunGate {
                    GoCoachScreen(engineClient, engineIdentity, diagnosticEventLog, sessionGenerationRelay, selectedLanguage, onLanguageChange)
                }
            }
        }
    }
}

@Composable
private fun GoCoachScreen(
    engineClient: EngineSessionClient,
    engineIdentity: () -> EngineIdentity,
    diagnosticEventLog: DiagnosticEventLogPort,
    sessionGenerationRelay: SessionGenerationRelay,
    selectedLanguage: UiLanguage,
    onLanguageChange: (UiLanguage) -> Unit,
) {
    // 여기서 한 번 물어 아래 읽는 곳들에 그대로 흘린다. ⚠️ **`remember`로 감싸지 않는다** —
    // 감싸는 순간 준비 전 답이 그 자리에서 굳는다. 공급자가 컴포즈 상태를 읽으므로, 재구성이
    // 곧 갱신이다(상태 훅도 늘지 않는다 — 셸 상태 원장 `architecture-budgets.json`, 함정 3번).
    val identity = engineIdentity()
    val engineName = identity.name
    val engineDiagnostic = identity.diagnostic
    val scope = rememberCoroutineScope()
    val platform = LocalAppPlatform.current
    val preferencesStore: UserPreferencesStorePort = remember(platform) { platform.stores.userPreferences }
    val initialPreferences = remember(preferencesStore) { preferencesStore.load() }
    val authClient: AuthClientPort = remember(platform) { platform.authClient }
    val deviceIdentityStore: DeviceIdentityStorePort = remember(platform) { platform.stores.deviceIdentity }
    val credentialManagerClient = remember(platform) { platform.googleIdTokens }
    // 첫 화면 판단(로그인 기능 온/오프 포함)은 InitialDestination.kt의 initialDestination으로
    // 뺐다 — 별도 훅을 새로 추가하지 않고 이 초기값 계산식만 함수 호출로 바꾼다(이 파일의
    // 상태 훅 예산이 거의 소진돼 있어, 새 컴포즈 상태 훅을 추가하지 않는 쪽을 우선한다).
    var currentDestination by remember {
        mutableStateOf(initialDestination(deviceIdentityStore, initialPreferences.hasSeenOnboarding))
    }
    var showResignConfirmFromBack by remember { mutableStateOf(false) }
    var showResumeDialog by remember { mutableStateOf(false) }
    // 백그라운드에서 시스템이 프로세스를 종료했다 재시작해도(사용자의 명시적 강제 종료와 구분 불가)
    // 활성화 상태가 사라지지 않도록 저장소에서 복원한다.
    val premiumStateStore: PremiumStateStorePort = remember(platform) { platform.stores.premiumState }
    var premiumState by remember { mutableStateOf(premiumStateStore.load()) }
    // 디버그 리포트용 원문(#86)은 포트에 없다 — `platform.stores.savedGameRawJson()`처럼 조립 루트가 따로 준다.
    val sessionStore = remember(platform) { platform.stores.savedGame }
    val benchmarkStore = remember(platform) { platform.stores.engineBenchmark }
    val debugReportMirror: DebugReportMirrorPort = remember(platform) { platform.stores.debugReportMirror }
    val clipboardPort: ClipboardPort = remember(platform) { platform.clipboard }
    val userNoticePort: UserNoticePort = remember(platform) { platform.notice }
    val runtimeEventLog: RuntimeEventLogPort = remember(platform) { platform.runtimeEventLog }
    val defaultPlayLevel = remember { PlayLevelSetting() }
    val initialPlan = remember(initialPreferences, defaultPlayLevel) {
        buildInitialUserPreferencesPlan(
            preferences = initialPreferences,
            defaultPlayLevel = defaultPlayLevel,
            currentProfile = EngineProfile(mode = identity.mode, name = identity.name),
        )
    }
    val sessionHolder = remember {
        GameSessionStateHolder(
            buildInitialSessionState(
                initialPlan = initialPlan,
                engineDiagnostic = engineDiagnostic,
                benchmarkStore = benchmarkStore,
                storedBenchmarkText = platform.stores.storedBenchmarkText(),
            ),
        ).also { holder ->
            // 홀더가 생기는 **바로 이 자리에서** 잇는다(#18) — 홀더가 새로 만들어질 때만 다시 돈다.
            // 컴포즈 상태가 아니라 홀더를 읽는 것은 엔진 IO 스레드에서도 불리기 때문이다.
            sessionGenerationRelay.bind { holder.current.core.runtimeState.sessionGeneration }
        }
    }
    var sessionSnapshot by remember { mutableStateOf(sessionHolder.current) }

    LaunchedEffect(sessionHolder) {
        sessionHolder.state.collect { snapshot ->
            sessionSnapshot = snapshot
        }
    }

    fun mutateSession(transform: (GameSessionControllerState) -> GameSessionControllerState) {
        sessionHolder.update(transform)
        sessionSnapshot = sessionHolder.current
    }

    fun mutateCore(transform: (GameSessionCoreState) -> GameSessionCoreState) {
        sessionHolder.updateCore(transform)
        sessionSnapshot = sessionHolder.current
    }

    var gameState by HolderBackedState(
        { sessionSnapshot.gameState },
        { value -> mutateCore { it.copy(gameState = value) } },
    )
    var engineMessage by HolderBackedState(
        { sessionSnapshot.engineMessage },
        { value -> mutateCore { it.copy(engineMessage = value) } },
    )
    var analysisState by HolderBackedState(
        { sessionSnapshot.core.analysisState },
        { value -> mutateCore { it.copy(analysisState = value) } },
    )
    var scoreState by HolderBackedState(
        { sessionSnapshot.core.scoreState },
        { value ->
            val previousSnapshots = sessionSnapshot.core.scoreState.scoreSnapshots
            if (previousSnapshots != value.scoreSnapshots) {
                runtimeEventLog.append(
                    runtimeScoreSnapshotsChangedLog(
                        gameState = sessionSnapshot.gameState,
                        previous = previousSnapshots,
                        next = value.scoreSnapshots,
                    ),
                )
            }
            mutateCore { it.copy(scoreState = value) }
        },
    )
    var moveReviewState by HolderBackedState(
        { sessionSnapshot.core.moveReviewState },
        { value -> mutateCore { it.copy(moveReviewState = value) } },
    )
    var runtimeState by HolderBackedState(
        { sessionSnapshot.core.runtimeState },
        { value -> mutateCore { it.copy(runtimeState = value) } },
    )
    var isGameEnded by HolderBackedState(
        { sessionSnapshot.isGameEnded },
        { value -> mutateCore { it.copy(isGameEnded = value) } },
    )
    var settingsState by HolderBackedState(
        { sessionSnapshot.settings },
        { value -> mutateSession { it.withSettings(value) } },
    )
    var benchmarkUiState by HolderBackedState(
        { sessionSnapshot.benchmark },
        { value -> mutateSession { it.withBenchmark(value) } },
    )
    var savedSessionUiState by HolderBackedState(
        { sessionSnapshot.savedSession },
        { value -> mutateSession { it.withSavedSession(value) } },
    )
    var autoAiTurnUiState by HolderBackedState(
        { sessionSnapshot.autoAiTurn },
        { value -> mutateSession { it.withAutoAiTurn(value) } },
    )
    var positionCacheOptimizationState by HolderBackedState(
        { sessionSnapshot.positionCacheOptimization },
        { value -> mutateSession { it.withPositionCacheOptimization(value) } },
    )
    var turnTimeState by HolderBackedState(
        { sessionSnapshot.core.turnTimeState },
        { value -> mutateCore { it.copy(turnTimeState = value) } },
    )
    ObserveTimerLifecycle(turnTimeState) { turnTimeState = it }
    var isEngineBusy by remember { mutableStateOf(false) }
    var isEngineBlockingBusy by remember { mutableStateOf(false) }
    var engineActivityIndicator by remember { mutableStateOf<EngineActivityIndicator?>(EngineActivityIndicator.StartingUp) }
    var engineTurnWaitCompletionSeq by remember { mutableStateOf(0) }
    var isEngineReady by remember { mutableStateOf(false) }
    val analysisCache = remember { AnalysisResultCache(maxEntries = 96) }
    val undoAnalysisRestoreCache = remember { UndoAnalysisRestoreCache(maxEntries = 96) }
    var uxOptions by remember { mutableStateOf(initialPreferences.toKaTrainUxOptions().withPlayConfirmModeGate()) }
    var isScoreGraphExpanded by remember { mutableStateOf(false) }
    var hasCompletedEngineStartup by remember { mutableStateOf(false) }

    val playerSetup = settingsState.playerSetup
    val matchMode = settingsState.matchMode
    val searchTimeSettings = settingsState.searchTimeSettings
    val topMovesEnabled = settingsState.topMovesEnabled
    val shouldShowResumePrompt = savedSessionUiState.shouldShowResumePrompt
    var undoEngineInterventionQuietUntil by remember { mutableStateOf(0L) }
    var isPendingUndoSync by remember { mutableStateOf(false) }
    var cancelUndoSync: () -> Unit = {}
    fun clearUndoEngineInterventionQuietWindow() { undoEngineInterventionQuietUntil = 0L; cancelUndoSync() }
    // 형세보기는 프리미엄 전용이라, 대국 종료 등에서 자동으로 부르는 이 함수가 권한 없이
    // showOwnershipOverlay를 켜면 새 대국을 시작해도 안 꺼지는 버튼이 남는다.
    // 사용자가 누른 요청이 아니라 유료 기능의 문(`PaidFeatureGate`)을 지나지 않는다 — 차감도 구매 안내도 없이, 구독·광고 1시간일 때만 켠다.
    fun activateEndgameJudgementReview() {
        if (FeatureAccessPolicy.resolve(FeatureId.Eval, premiumState, currentEpochMillis()) !is FeatureAccess.Allowed) return
        uxOptions = uxOptions.copy(showOwnershipOverlay = true)
    }
    // ⚠️ 키 없는 `lifecycleController`(아래)는 **첫 컴포지션의** 이 지역 함수를 쥔다 — 엔진 이름·진단을 평범한
    // val로 읽으면 엔진 수명 로그가 프로세스 내내 첫 값(대개 Unresolved)을 적는다(refactor backlog #108).
    // 그래서 **부를 때** 이 상태에서 읽는다. 넘기는 것은 값(data class)이다 — 지역 함수 참조는 늘 `==`라
    // 갱신이 걸러진다(함정 46). `wiringContext`의 `engineName()`·`engineDiagnostic()`(디버그 리포트)도 여기서
    // 읽는다 — 객체를 만든 때의 값이 아니다. `wiringContext`의 remember 키는 그대로다(함정 67).
    val latestEngineIdentity by rememberUpdatedState(identity)
    fun currentRuntimeLogContext(): RuntimeLogContext {
        return sessionSnapshot.toRuntimeLogContext(
            engineName = latestEngineIdentity.name,
            engineDiagnostic = latestEngineIdentity.diagnostic,
            isEngineReady = isEngineReady,
            isEngineBusy = isEngineBusy,
            analysisCacheStats = "${analysisCache.statsText()}, ${undoAnalysisRestoreCache.statsText()}",
            turnTimeText = turnTimeState.runtimeText(),
        )
    }
    fun applyCoreSessionState(core: GameSessionCoreState) {
        mutateCore { core }
        if (!core.isGameEnded) {
            positionCacheOptimizationState = positionCacheOptimizationState.clearPrompt()
        }
    }
    // controllers.settingsController::refreshNewGamePreview가 아직 없어(controllers는 아래에서
    // 만들어짐) 일단 no-op으로 선언해 두고, controllers 생성 직후 실제 구현으로 교체한다 —
    // cancelUndoSync와 같은 전방 참조 패턴.
    var exitToHome: () -> Unit = {}
    val lifecycleController = remember {
        EngineOperationLifecycleController(
            scope = scope,
            runtimeEventLog = runtimeEventLog,
            diagnosticEventLog = diagnosticEventLog,
            currentRuntimeLogContext = { currentRuntimeLogContext() },
            currentState = { gameState },
            currentSessionGeneration = { runtimeState.sessionGeneration },
            onBusyChanged = { busy, blocking, activityIndicator, completionSeq ->
                isEngineBusy = busy
                isEngineBlockingBusy = blocking
                engineActivityIndicator = activityIndicator
                engineTurnWaitCompletionSeq = completionSeq
            },
        )
    }
    fun engineProfileTimeoutPolicy(profile: EngineProfile): EngineTimeoutPolicy =
        EngineTimeoutPolicy(
            timeoutMillis = profile.analysisLimit.timeMillis,
            label = "${profile.difficulty.label}:${profile.analysisLimit.visits}v",
        )
    val displayStateApplier = remember {
        GameSessionDisplayStateApplier(
            currentCoreState = { sessionSnapshot.core },
            applyCoreState = ::applyCoreSessionState,
            appendEngineOperationDiscardLog = lifecycleController::appendDiscardLog,
        )
    }
    fun applyFinalScoreWithJudgement(final: FinalScoreDisplayPlan) { activateEndgameJudgementReview(); displayStateApplier.applyFinalScoreDisplayPlan(final) }
    LaunchedEffect(Unit) {
        runtimeEventLog.append(runtimeAppStartLog(currentRuntimeLogContext()))
    }
    LaunchedEffect(engineClient) {
        hasCompletedEngineStartup = false
        val startup = engineClient.runEngineStartupApplication(
            EngineStartupRunRequest(
                state = gameState,
                profile = runtimeState.engineProfile,
                sessionGeneration = runtimeState.sessionGeneration,
                // ⚠️ 붙잡은 값이 아니라 **그때 가서 묻는다** — 이 블록은 엔진이 준비되기 전에
                // 떠서 `await()` 안에서 기다린다(백로그 #101).
                engineDiagnostic = { engineIdentity().diagnostic },
                diagnosticEventLog = diagnosticEventLog,
                lifecycleCallbacks = lifecycleController.callbacks(),
            ),
        )
        isEngineReady = startup.isEngineReady
        // ⚠️ **이제야 엔진의 정체를 안다.** 씨앗에 박힌 `Unresolved`를 여기서 덮지 않으면 진단
        // 리포트의 `engineProfile`이 **영원히** `AI/Unknown`이라고 말한다 — `initialPlan`을 받은
        // `sessionHolder`는 `remember`에 키가 없어 두 번 다시 만들어지지 않기 때문이다.
        val resolved = engineIdentity()
        runtimeState = runtimeState.copy(
            engineProfile = runtimeState.engineProfile.copy(mode = resolved.mode, name = resolved.name),
        )
        displayStateApplier.applyEngineStartupDisplayPlan(startup)
        hasCompletedEngineStartup = true
    }
    LaunchedEffect(sessionStore) {
        runSavedSessionPromptApplication(
            SavedSessionPromptRunRequest(
                store = sessionStore,
                applyPrompt = { prompt ->
                    savedSessionUiState = savedSessionUiState.applyPrompt(prompt)
                    // Ended-game snapshot: skip the resume prompt, jump straight to InGame and
                    // restore its result popup so it survives the OS killing this process
                    // while the app was backgrounded (see buildEndedGameRestoreDisplayPlan).
                    val endedGameDisplay = prompt.pendingSavedSession?.let(::buildEndedGameRestoreDisplayPlan)
                    if (endedGameDisplay != null) {
                        prompt.pendingSavedSession?.let { ended -> settingsState = settingsState.withEndedRankMeasureGame(ended) } // 좌석은 일반 설정에 없다(#219)
                        applyFinalScoreWithJudgement(endedGameDisplay)
                        currentDestination = ScreenDestination.InGame
                    }
                },
            ),
        )
    }
    LaunchedEffect(
        preferencesStore,
        settingsState,
        uxOptions,
    ) {
        // 덤·룰은 `settingsState`에 실려 간다 — 지금 판의 것을 적으면 이어한 판의 덤·룰이 설정이 된다(#94·#22).
        runUserPreferencesAutosave(
            request = UserPreferencesAutosaveRequest(
                settingsState = settingsState,
                showCoordinates = uxOptions.showCoordinates,
                showMoveNumbers = uxOptions.showMoveNumbers,
                showLastMoveRing = uxOptions.showLastMoveRing,
                showOwnershipOverlay = uxOptions.showOwnershipOverlay,
                isDirectPlayEnabled = uxOptions.isDirectPlayEnabled,
                showMoveReview = uxOptions.showMoveReview,
                isPlayHapticEnabled = uxOptions.isPlayHapticEnabled,
                isPlayEffectEnabled = uxOptions.isPlayEffectEnabled,
                isBoardMaxSize = uxOptions.isBoardMaxSize,
                isLargeHeldStoneEnabled = uxOptions.isLargeHeldStoneEnabled,
            ),
            store = preferencesStore,
        )
    }
    LaunchedEffect(
        savedSessionUiState,
        isGameEnded,
        gameState.moves.size,
        gameState.ruleset,
        playerSetup,
        runtimeState.playLevel,
        topMovesEnabled,
        scoreState.scoreSnapshots,
    ) {
        runSavedGamePersistenceApplication(
            SavedGamePersistenceRunRequest(
                savedSessionUiState = savedSessionUiState,
                isGameEnded = isGameEnded,
                gameState = gameState,
                playerSetup = playerSetup,
                playLevel = runtimeState.playLevel,
                topMovesEnabled = topMovesEnabled,
                scoreSnapshots = scoreState.scoreSnapshots,
                nowMillis = currentEpochMillis(),
                store = sessionStore,
                finalScoreJudgement = scoreState.finalScoreJudgement,
            ),
        )
        runGameHistoryAppendIfCompleted( // 대국 히스토리(백로그 #6) — 저장소 자체로 멱등성 확인
            isGameEnded = isGameEnded, finalScoreJudgement = scoreState.finalScoreJudgement,
            gameState = gameState, playerSetup = playerSetup,
            nowMillis = currentEpochMillis(), store = platform.stores.gameHistory,
            // 리플레이 적재(백로그 #151) — **이미 세션 상태에 있던 것**이라 새로 계산하지
            // 않는다. 여기서 넘기지 않으면 대국이 끝나는 순간 그대로 버려진다. 손실집수는
            // 더 이상 여기서 넘기지 않는다 — 호출된 함수가 이 형세로부터 직접 계산한다.
            scoreSnapshots = scoreState.scoreSnapshots,
            isUntouchedContinuation = sessionSnapshot.core.isUntouchedContinuation,
        )
    }
    val deferredTopMoveAnalysis = remember { TopMoveAnalysisDeferral() }
    // 키 없이 한 번 — 무르기가 아래 키를 바꿔 UndoController가 새로 만들어져도 대기 중인 재동기화가 남는다(#107).
    val postUndoSync = remember { PostUndoSyncSlot() }
    // gameState/settingsState/scoreState/moveReviewState/runtimeState/autoAiTurnUiState/
    // positionCacheOptimizationState/benchmarkUiState/savedSessionUiState/turnTimeState/
    // isGameEnded are all HolderBackedState reads of sessionSnapshot (see their declarations
    // above), so sessionSnapshot changing is already necessary and sufficient to catch every
    // change in them — listing them separately here would be redundant.
    val wiringContext = remember(
        sessionSnapshot,
        undoEngineInterventionQuietUntil,
        isPendingUndoSync,
        isEngineReady,
        isEngineBusy,
        isEngineBlockingBusy,
        uxOptions
    ) {
        object : GoCoachAppWiringContext {
            override val debugReportPlatform: DebugReportPlatformInfo = platform.debugReportPlatform
            override val scope: CoroutineScope = scope
            override val engineClient: EngineSessionClient = engineClient
            override val diagnosticEventLog: DiagnosticEventLogPort = diagnosticEventLog
            override val runtimeEventLog: RuntimeEventLogPort = runtimeEventLog
            override val preferencesStore: UserPreferencesStorePort = preferencesStore
            override val benchmarkStore: EngineBenchmarkStorePort = benchmarkStore
            override val debugReportMirror: DebugReportMirrorPort = debugReportMirror
            override val clipboardPort: ClipboardPort = clipboardPort
            override val userNoticePort: UserNoticePort = userNoticePort
            override val lifecycleController: EngineOperationLifecycleController = lifecycleController
            override val displayStateApplier: GameSessionDisplayStateApplier = displayStateApplier
            override val defaultPlayLevel: PlayLevelSetting = defaultPlayLevel
            override val analysisCache: AnalysisResultCache = analysisCache
            override val undoAnalysisRestoreCache: UndoAnalysisRestoreCache = undoAnalysisRestoreCache
            override val deferredTopMoveAnalysis: TopMoveAnalysisDeferral = deferredTopMoveAnalysis
            override val postUndoSync: PostUndoSyncSlot = postUndoSync

            override fun savedSessionRawJson(): String? = platform.stores.savedGameRawJson()
            override fun storedBenchmarkText(): String = platform.stores.storedBenchmarkText()

            override fun sessionSnapshot(): GameSessionControllerState = sessionSnapshot
            override fun gameState(): GameState = gameState
            override fun playerSetup(): PlayerSetup = playerSetup
            override fun analysisState(): GameSessionAnalysisState = analysisState
            override fun scoreState(): GameSessionScoreState = scoreState
            override fun moveReviewState(): GameSessionMoveReviewState = moveReviewState
            override fun runtimeState(): GameSessionRuntimeState = runtimeState
            override fun settingsState(): GameSessionSettingsState = settingsState
            override fun autoAiTurnUiState(): AutoAiTurnUiState = autoAiTurnUiState
            override fun positionCacheOptimizationState(): PositionAnalysisCacheOptimizationUiState = positionCacheOptimizationState
            override fun benchmarkUiState(): EngineBenchmarkUiState = benchmarkUiState
            override fun savedSessionUiState(): SavedSessionUiState = savedSessionUiState
            override fun turnTimeState(): GameSessionTurnTimeState = turnTimeState
            override fun undoEngineInterventionQuietUntil(): Long = undoEngineInterventionQuietUntil
            override fun isPendingUndoSync(): Boolean = isPendingUndoSync
            override fun isEngineReady(): Boolean = isEngineReady
            override fun isEngineBusy(): Boolean = isEngineBusy
            override fun isEngineBlockingBusy(): Boolean = isEngineBlockingBusy
            override fun isGameEnded(): Boolean = isGameEnded
            override fun shouldShowResumePrompt(): Boolean = shouldShowResumePrompt
            override fun matchMode(): MatchMode = matchMode
            override fun topMovesEnabled(): Boolean = topMovesEnabled
            override fun showMoveReviewEnabled(): Boolean = uxOptions.showMoveReview
            override fun currentRuntimeLogContext(): RuntimeLogContext = currentRuntimeLogContext()
            override fun engineName(): String = latestEngineIdentity.name
            override fun engineDiagnostic(): String = latestEngineIdentity.diagnostic

            override fun setGameState(value: GameState) { gameState = value }
            override fun setEngineMessage(value: String) { engineMessage = value }
            override fun setAnalysisState(value: GameSessionAnalysisState) { analysisState = value }
            override fun setScoreState(value: GameSessionScoreState) { scoreState = value }
            override fun setMoveReviewState(value: GameSessionMoveReviewState) { moveReviewState = value }
            override fun setRuntimeState(value: GameSessionRuntimeState) { runtimeState = value }
            override fun setSettingsState(value: GameSessionSettingsState) { settingsState = value }
            override fun setAutoAiTurnUiState(value: AutoAiTurnUiState) { autoAiTurnUiState = value }
            override fun setPositionCacheOptimizationState(value: PositionAnalysisCacheOptimizationUiState) { positionCacheOptimizationState = value }
            override fun setBenchmarkUiState(value: EngineBenchmarkUiState) { benchmarkUiState = value }
            override fun setSavedSessionUiState(value: SavedSessionUiState) { savedSessionUiState = value }
            override fun setTurnTimeState(value: GameSessionTurnTimeState) { turnTimeState = value }
            override fun setUndoEngineInterventionQuietUntil(value: Long) { undoEngineInterventionQuietUntil = value }
            override fun setPendingUndoSync(value: Boolean) { isPendingUndoSync = value }
            override fun setEngineReady(value: Boolean) { isEngineReady = value }
            override fun setIsGameEnded(value: Boolean) { isGameEnded = value }

            override fun applyCoreSessionState(next: GameSessionCoreState) = applyCoreSessionState(next)
            override fun activateEndgameJudgementReview() = activateEndgameJudgementReview()
            override fun clearUndoEngineInterventionQuietWindow() = clearUndoEngineInterventionQuietWindow()
            override fun engineProfileTimeoutPolicy(profile: EngineProfile): EngineTimeoutPolicy = engineProfileTimeoutPolicy(profile)
            override fun applyFinalScoreWithJudgement(final: FinalScoreDisplayPlan) = applyFinalScoreWithJudgement(final)
        }
    }

    val controllers = remember(wiringContext) { wireGoCoachControllers(wiringContext) }
    // 백그라운드면 AI 차례를 취소하고 돌아오면 다시 요청한다(#202). 람다로 넘긴다 — 컨트롤러는 다시 배선되므로
    // 지금의 `controllers`를 불러야 한다(함정 46).
    ObserveAppForegroundLifecycle(
        onBackgrounded = { controllers.autoAiTurnController.onAppBackgrounded() },
        onForegrounded = { controllers.autoAiTurnController.onAppForegrounded() },
    )
    cancelUndoSync = controllers.undoController::cancelPendingSync
    // 승급 대국(백로그 #219) — 내 기력과 연승·연패. 본체는 ui/home/RankMeasureUiState.kt에 있다(상태 훅 예산).
    val rankMeasureUiState = buildRankMeasureUiState(isAvailable = engineClient.capabilities.supportsHumanNetwork)
    exitToHome = {
        controllers.autoAiTurnController.cancelInFlightTurn() // 나가면 AI 차례는 물음 없이 멈춘다(#74)
        isGameEnded = true
        // ⚠️ 판을 갈아엎기 **전에** 기록한다(#96) — 아래 `refreshNewGamePreview()`가 새 미리보기
        // 판을 적용해 `Move.Resign`을 지운다. 순서를 바꾸면 뒤로가기 기권이 다시 안 남는다.
        recordFinishedGameOnExit(
            platform.stores.gameHistory, true, scoreState.finalScoreJudgement, gameState, playerSetup,
            scoreState.scoreSnapshots, sessionSnapshot.core.isUntouchedContinuation,
        )
        // 승급 대국이었으면 방금 기록한 판을 기력에 반영하고 일반 대국 설정으로 되돌린다 — 기록 **뒤**, 갈아엎기 **전**(#219).
        leaveRankMeasureGame(playerSetup, rankMeasureUiState, preferencesStore, controllers.settingsController)
        controllers.settingsController.refreshNewGamePreview()
        currentDestination = ScreenDestination.Home
    }
    // 유료 기능의 문(#313) — 확인·차감·알림·구매 안내의 본체는 ui/monetization/PaidFeatureGate.kt에 있다. 값은 아래 `PaidFeatureGateHost`가 채운다.
    val paidFeatureGate = rememberPaidFeatureGate()
    fun dispatch(event: GameUiEvent) {
        dispatchGameUiEvent(
            event = event,
            handlers = buildGameUiEventHandlers(
                runPaidFeature = paidFeatureGate::run,
                currentPlayer = { gameState.nextPlayer },
                isTopMovesEnabled = { topMovesEnabled },
                startConfiguredGame = {
                    // 승급 대국의 「재대국」은 상대를 지금의 내 기력으로, 판 크기를 그 기력이 둘 수 있는 것으로 맞추고 시작한다(#219).
                    prepareNextRankMeasureGame(platform.notice, selectedLanguage, settingsState.playerSetup, settingsState.boardSize, rankMeasureUiState.latestState(), controllers.settingsController)
                    sessionStore.clear()
                    savedSessionUiState = savedSessionUiState.dismiss()
                    controllers.newGameController::startConfiguredGame.invoke()
                },
                copyDebugReport = controllers.debugReportController::copy,
                showEngineBenchmark = controllers.benchmarkController::showResult,
                toggleEvalWithGradient = { uxOptions = uxOptions.applyEvalActivation(onEvalGradientActivated = controllers.scoreEstimateController::request) },
                showTopMoves = controllers.topMovesController::showForCurrentState,
                hideTopMoves = controllers.topMovesController::hide,
                undoLastTurn = controllers.undoController::undoLastTurn,
                submitMove = { move -> controllers.humanMoveController.submitMove(move) },
                resignCurrentGame = { resignCurrentGameIfAllowed(isGameEnded, controllers.humanMoveController::resign) { isGameEnded = true } },
                dismissResumePrompt = { sessionStore.clear(); savedSessionUiState = savedSessionUiState.dismiss() },
                acceptCacheOptimizationPrompt = controllers.cacheOptController::accept,
                dismissCacheOptimizationPrompt = controllers.cacheOptController::dismiss,
                // 이어하기·사진·분기 대국이 모두 여기를 지난다. **되살린 뒤에만** 슬롯을 이 판으로 바꾸고 옮긴다 — 거절됐는데
                // 넘어가면 빈 판이 열리고, 저장된 판은 끝난 판으로 읽혀 지워진다.
                restoreSavedSession = { snap ->
                    if (controllers.savedSessionController.restore(snap)) {
                        sessionStore.save(snap)
                        settingsState = settingsState.withBoardOfRestoredGame(snap, preferencesStore.load())
                        savedSessionUiState = savedSessionUiState.dismiss()
                        currentDestination = ScreenDestination.InGame
                    } else {
                        platform.notice.show(UiStrings.forLanguage(selectedLanguage).engineNotReadyToStart)
                    }
                },
                changePlayerSetup = controllers.settingsController::changePlayerSetup, changeAutoPlayDelay = controllers.settingsController::changeAutoPlayDelay,
                changeSearchTimeSettings = controllers.settingsController::changeSearchTimeSettings,
                changeBoardSize = controllers.settingsController::changeBoardSize,
                changeScoringRule = controllers.scoringRuleController::change,
                changeKomi = controllers.settingsController::changeKomi,
                updateUxOptions = { change -> uxOptions = change(uxOptions) },
                changeHandicapCount = controllers.settingsController::changeHandicapCount,
                reportEngineTurnWatchdogTriggered = { elapsedMillis, thresholdMillis ->
                    diagnosticEventLog.append(
                        DiagnosticEvent(
                            severity = DiagnosticSeverity.Warning,
                            code = "engine_turn_watchdog_triggered",
                            message = "AI turn exceeded the watchdog threshold without responding.",
                            context = mapOf(
                                "elapsedMillis" to elapsedMillis.toString(),
                                "thresholdMillis" to thresholdMillis.toString(),
                                "player" to gameState.nextPlayer.name,
                            ),
                        ),
                    )
                },
                forceResetEngine = {
                    diagnosticEventLog.append(
                        DiagnosticEvent(
                            severity = DiagnosticSeverity.Warning,
                            code = "engine_force_reset_requested",
                            message = "User manually requested engine reset after watchdog warning.",
                        ),
                    )
                    controllers.autoAiTurnController.restartEngineForStalledTurn(engineClient::forceResetEngine)
                },
                retryTimedOutAiTurn = controllers.autoAiTurnController::retryTimedOutTurn,
                answerAiResignation = controllers.autoAiTurnController::answerResignationOffer,
                restartTurnClock = { turnTimeState = turnTimeState.restartCurrentTurn(gameState, currentEpochMillis()) }, // QA-21(2026-11-23): 안내가 판을 막은 시간 빼기
            ),
        )
    }

    LaunchedEffect(
        isEngineReady,
        isEngineBusy,
        playerSetup,
        searchTimeSettings,
        isGameEnded,
        shouldShowResumePrompt,
        undoEngineInterventionQuietUntil,
        gameState.nextPlayer,
        gameState.moves.size,
    ) {
        controllers.topMovesController.resumeDeferredAnalysisIfIdle()
        runTurnAutomationTriggerEffect(
            quietUntilMillis = undoEngineInterventionQuietUntil,
            topMoveTargetState = gameState,
            requestAiTurn = controllers.autoAiTurnController::requestAiTurn,
            requestTopMoveAnalysis = { targetState -> controllers.topMovesController.requestAnalysis(targetState, automatic = true) },
        )
    }

    LaunchedEffect(
        isGameEnded,
        isEngineReady,
        isEngineBusy,
        positionCacheOptimizationState.isRunning,
        playerSetup,
        searchTimeSettings,
        gameState.moves.size,
    ) {
        controllers.cacheOptController.refreshPromptIfNeeded(
            isGameEnded = isGameEnded,
            isEngineReady = isEngineReady,
            isEngineBusy = isEngineBusy,
        )
    }

    // 봇 캐릭터 수집 상태 — #8이 배선을 남겨 둔 자리를 #10이 채운다(본체는 ui/monetization/BotCharacterUiState.kt).
    // 프리미엄 배선보다 **먼저** 만드는 이유: 구매 특전(#18) 판정에 지금 상대와 컬렉션이 필요하다.
    // 이 묶음 전체가 화면 상태보다 **먼저** 서는 이유: 잠긴 값은 화면 상태에 싣기 전에 거른다(`paidDisplays`, #313).
    val monetization = rememberAppMonetization()
    val botCharacterUiState = buildBotCharacterUiState(monetization)
    val characterPerkActive = isBotCharacterPerkActive(matchOpponentCharacter(playerSetup), botCharacterUiState.collection)
    // 프리미엄 배선(활성화 판정·저장·클레임 규칙)의 본체는 ui/monetization/PremiumUiState.kt의
    // buildPremiumUiState에 있다 — PremiumPurchaseGlue.kt와 같은 이유로 이 셸 밖에 뒀다.
    val premiumUiState = buildPremiumUiState(
        premiumState = premiumState,
        store = premiumStateStore,
        monetization = monetization,
        diagnosticEventLog = diagnosticEventLog,
        characterPerkActive = characterPerkActive,
        onStateChanged = { nextState -> premiumState = nextState },
    )

    // 소모품 재고/단발성 상태 배선의 본체는 ui/monetization/ConsumableUiState.kt에 있다(위와 같은 이유).
    val consumableUiState = buildConsumableUiState(runtimeState.matchGeneration, isFreeUseMatch(playerSetup)) { next -> premiumState = next }

    val screenState = GoCoachScreenStateAssembler.assemble(
        GoCoachScreenStateAssembler.Input(
            controller = sessionSnapshot,
            uxOptions = uxOptions,
            paidDisplays = paidDisplaysOf(premiumUiState, consumableUiState, gameState.moves.size, isGameEnded),
            engineRuntime = GoCoachScreenStateAssembler.EngineRuntime(
                name = engineName,
                diagnostic = engineDiagnostic,
                isReady = isEngineReady,
                isBusy = isEngineBusy,
                isBlockingBusy = isEngineBlockingBusy,
                activityIndicator = engineActivityIndicator,
                engineTurnWaitCompletionSeq = engineTurnWaitCompletionSeq,
                hasCompletedStartup = hasCompletedEngineStartup,
            ),
            displayRuntime = GoCoachScreenStateAssembler.DisplayRuntime(
                analysisCacheStats = "${analysisCache.statsText()}, ${undoAnalysisRestoreCache.statsText()}",
                isScoreGraphExpanded = isScoreGraphExpanded,
                turnTimeText = turnTimeState.summaryText(),
            ),
        ),
    )

    val savedSessionToPrompt = if (benchmarkUiState.progress == null && benchmarkUiState.resultToConfirm == null) {
        screenState.resumePrompt?.snapshot
    } else {
        null
    }

    if (showResumeDialog && savedSessionToPrompt != null) {
        ResumeSavedSessionDialog(
            snapshot = savedSessionToPrompt,
            engineName = screenState.engine.name,
            strings = LocalUiStrings.current,
            onResume = {
                showResumeDialog = false
                dispatch(GameUiEvent.ResumeSavedSession(savedSessionToPrompt))
            },
            // 창을 닫는 것(뒤로 · 바깥 · 「아니요」)은 **아무것도 지우지 않는다**(QA-02, 2026-11-23) — 판을 지우는 건 새 대국을 시작할 때뿐이다.
            onDismiss = { showResumeDialog = false },
        )
    }

    fun leaveGameStep() = leaveGameStepFor(isGameEnded, gameState, isEngineBlockingBusy, sessionSnapshot.core.isUntouchedContinuation)
    fun leaveGame() = when (leaveGameStep()) {
        LeaveGameStep.AskToResign -> showResignConfirmFromBack = true
        LeaveGameStep.WaitForScore -> Unit
        LeaveGameStep.Leave -> exitToHome()
    }
    PlatformBackHandler(enabled = currentDestination != ScreenDestination.Home && currentDestination != ScreenDestination.Onboarding && currentDestination != ScreenDestination.BoardScan) {
        if (currentDestination == ScreenDestination.InGame) leaveGame() else exitToHome()
    }

    if (showResignConfirmFromBack) {
        val strings = LocalUiStrings.current
        AlertDialog(
            onDismissRequest = { showResignConfirmFromBack = false },
            // 「나가기」로 열린 창이라 「나갈까요?」로 묻고, 나가려면 기권해야 한다는 것을 그대로 말한다(QA-04, 사용자 2026-11-23 — 두 단추 그대로).
            title = { Text(leaveGameConfirmTitleFor(strings.language)) },
            text = { Text(leaveGameConfirmBodyFor(strings.language)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResignConfirmFromBack = false
                        if (leaveGameStep() == LeaveGameStep.WaitForScore) return@TextButton // 묻는 사이 AI가 통과해 계가에 들어갔다
                        // 대국 중의 뒤로 가기는 대국 화면의 「기권」 버튼과 **같은 일**을 한다(사용자 2026-10-07) — 판이 그 자리에서 끝나고
                        // 결과와 기력 변동 팝업이 거기서 뜬다. 메인으로 나가는 것은 끝난 판에서 한 번 더 누를 때다.
                        // AI가 생각하는 중이어도 같다(#319). 기권이 들어가지 않았으면(AI끼리 두는 판 — 기권할 사람이 없다) 판을 멈추고 나간다.
                        dispatch(GameUiEvent.ResignCurrentGame)
                        if (!isGameEnded) exitToHome()
                    },
                ) {
                    Text(strings.resign)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResignConfirmFromBack = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    // 판 크기별 착수 모드 권장 팝업 — 꺼 둔다(#223: 확인 모드는 되살리되 이 팝업은 되살리지 않는다).
    // 확인 모드가 꺼지면 **없는 기능을 묻는 팝업**이 되므로 두 스위치를 함께 본다.
    if (FeatureFlags.isPlayConfirmModeEnabled && FeatureFlags.isPlayModeRecommendationEnabled) {
        DirectPlayRecommendationDialog(
            boardSize = settingsState.boardSize,
            isDirectPlayEnabled = uxOptions.isDirectPlayEnabled,
            onConfirm = { enabled -> uxOptions = uxOptions.copy(isDirectPlayEnabled = enabled) }
        )
    }

    PremiumPurchaseRestoreEffect(monetization, diagnosticEventLog, premiumState, MatchInPlay(runtimeState.matchGeneration, inProgress = (!isGameEnded && gameState.moves.isNotEmpty()) || currentDestination == ScreenDestination.InGame)) { nextState ->
        premiumState = premiumStateStore.saveMergingClaimedFeatures(nextState)
    }

    // 프리미엄 만료/해제 시 형세보기·추천수 토글을 되끄는 효과 — 본체는 ui/monetization/PremiumUiState.kt에 있다(위와 같은 이유).
    PremiumExpiryAutoDisableEffect(premiumState, topMovesEnabled, uxOptions.showOwnershipOverlay, consumableUiState, diagnosticEventLog, characterPerkActive, controllers.topMovesController::hide) { uxOptions = uxOptions.copy(showOwnershipOverlay = false) }

    // 1회권으로 켠 표시는 단발성이라 다음 수가 놓이면 스스로 꺼진다 — 프리미엄 토글과 달리 계속 갱신되지 않는 것이 "1회"의 단위다(4.5절).
    OneShotAnalysisAutoClear(consumableUiState, gameState.moves.size, controllers.topMovesController::hide) { uxOptions = uxOptions.copy(showOwnershipOverlay = false) }

    // 형세 보기를 켜 둔 채 급수 캐릭터와 두면 AI가 둘 때마다 화면의 형세가 사람 모델의 임시 값이 된다 — 사람 차례에 주 모델로 다시 잰다(백로그 #215).
    // 승급 대국에서는 형세 보기가 꺼져 있으니 재지 않는다(#219).
    ProvisionalScoreRefineEffect(
        ProvisionalScoreRefineInput(uxOptions.showOwnershipOverlay && !playerSetup.isRankMeasure(), scoreState.scoreEstimate?.network, isGameEnded, isEngineReady, isEngineBusy, isPendingUndoSync, playerSetup.seatFor(gameState.nextPlayer).isHuman, ProvisionalScoreRefineAttempt(runtimeState.sessionGeneration, gameState.moves.size)),
        isEngineBusyNow = { isEngineBusy || engineClient.isEngineOperationInFlight },
        refine = controllers.scoreEstimateController::request,
    )

    // 끝난 판에 거는 효과 둘은 **결과가 난 판**에만 돈다(함정 88) — 계가하지 못한 판은 결과 없이 끝난다.
    val isResultKnown = scoreState.finalScoreJudgement != null || gameState.moves.lastOrNull() is Move.Resign
    // 끝난 승급 대국을 기력에 반영하고, 기력이 바뀌면 한 줄로 알린다(백로그 #219).
    RankMeasureRecordedEffect(rankMeasureUiState, isGameEnded, isResultKnown, runtimeState.sessionGeneration, gameState)
    // 대국이 끝나면 그 판의 형세 기록(사람 모델의 임시 값)을 주 모델로 다시 잰다 — 다시보기를 연 동안은 그 화면이 잰다(백로그 #215).
    ScoreRecordRemeasureEffect(isGameEnded && isEngineReady && currentDestination != ScreenDestination.GameHistory, isResultKnown, runtimeState.sessionGeneration, gameState, scoreState.scoreSnapshots, engineClient, runtimeState.engineProfile) { remeasured ->
        scoreState = scoreState.copy(scoreSnapshots = adoptRemeasuredScores(scoreState.scoreSnapshots, remeasured))
    }

    CompositionLocalProvider(
        LocalPremiumUiState provides premiumUiState,
        LocalConsumableUiState provides consumableUiState,
        // 구독은 프리미엄 배선이 만들어진 **뒤에야** 알 수 있어 여기서 얹는다(#157).
        LocalBotCharacterUiState provides botCharacterUiState.copy(subscriptionActive = premiumUiState.isPurchased),
        // 급수 초기화는 이어 두던 **승급 대국** 판도 지운다(사용자 2026-10-15) — 남겨 두면 그 판이 끝날 때 옛 기력으로 다시 셈한다.
        LocalRankMeasureUiState provides rankMeasureUiState.copy(
            reset = {
                rankMeasureUiState.reset()
                if (savedSessionToPrompt?.playerSetup?.rankMeasureMatchup() != null) dispatch(GameUiEvent.DismissResumePrompt)
            },
        ),
    ) {
    PaidFeatureGateHost(paidFeatureGate, screenState, runtimeState.matchGeneration)
    // 받아 가지 않은 출석 보상이 있으면 홈 위에 Claim 다이얼로그를 띄운다(킥오프 플랜 5.1절) —
    // 체크인/지급/상태는 전부 ui/monetization/AttendanceRewardClaimDialog.kt가 들고 있다(상태 훅 예산 절약).
    //
    // ⚠️ **이 provider 안에 있어야 한다.** 밖에 두면 `LocalConsumableUiState`가 아직 제공되지
    // 않아 기본값(빈 상태)이 잡히고, 지급 후 재고 표시를 갱신하는 `refresh()`가 **아무 일도 하지
    // 않는다** — 마이 페이지에서 "1일차 도장은 찍혔는데 1회권 0개"로 드러났던 결함이다(#56).
    // ⚠️ 초기화 안내가 떠 있는 동안에는 출석 팝업을 미룬다(#63). 순서로는 안 된다 — Compose
    // 다이얼로그는 각자 별도 윈도우라 나중에 선언해도 위로 오지 않아, 안내가 출석 팝업 뒤에
    // 가려 사용자가 "왜 1일차인지"를 나중에야 읽었다(2026-09-01 실기에서 확인).
    // ⚠️ 엔진 실패 알림이 **맨 앞**이다 — 이후 앱 동작이 보장되지 않는다는 뜻이라 가장 급하다
    // (백로그 「핵심 동작 기조」 1ⓒ). 뒤의 둘은 저장소가 기억하고 있어 다음 기회에 뜬다.
    // ⚠️ **벤치마크는 목적지 분기 밖에서 그린다**(2026-09-10). 버튼은 설정 화면(개발자 섹션)에
    // 있는데 팝업이 `InGame` 가지 안에 있어서, 설정에서 누르면 아무 반응도 없었다. 사유 전문은
    // `EngineBenchmarkOverlays`의 KDoc.
    // ⚠️ 자리는 엔진 실패 알림 **다음**이다 — 실패 알림은 "이후 동작이 보장되지 않는다"는 뜻이라
    // 가장 급하고(「핵심 동작 기조」 1ⓒ), 벤치마크는 사용자가 방금 버튼을 눌러 기다리는 중이라
    // 저장소가 기억해 뒀다 다음에 띄울 수 있는 뒤의 둘보다 앞이다.
    // ⚠️ **스플래시가 떠 있는 동안에는 미룬다**(#148, 2026-09-12 사용자 제보 — 출석 팝업이 스플래시와
    //   겹쳐 떴다). 홈은 스플래시 **아래에 이미 컴포즈**돼 있고(#125), 다이얼로그는 각자 별도 윈도우라
    //   스플래시의 `zIndex`가 누르지 못한다. 순서로는 안 되고 명시적 게이트라야 한다 — #63이 같은 벽에서
    //   배운 것이다. 상태는 `SplashVisibility`가 들고 있어 이 셸의 상태 원장(`architecture-budgets.json`)에 자리를 늘리지 않는다.
    // 엔진 준비 화면(#249) — 모델이 없으면 화면들 위에 덮는다. 판정은 첫 컴포지션에서 동기로(스플래시 안에서) 끝난다.
    // ⚠️ 떠 있는 동안 출석 팝업도 미룬다 — 실행 루틴은 「준비 화면 → 시작하기 → 출석 보상」이다(사용자 2026-10-11).
    val engineSetupRequired = remember(platform) { platform.isEngineSetupRequired() }
    var engineSetupClosed by rememberSaveable { mutableStateOf(false) } // 「나중에」는 화면이 다시 만들어져도 지킨다(#253)
    val showsEngineSetup = engineSetupGateVisible(engineSetupRequired, engineSetupClosed, identity.mode)
    if (!SplashVisibility.isShowing &&
        !showsEngineSetup &&
        !EngineUnavailableNoticeDialog(identity.mode) &&
        !EngineBenchmarkOverlays(
            progress = benchmarkUiState.progress,
            result = benchmarkUiState.resultToConfirm,
            blockedReason = benchmarkUiState.blockedReason,
            onResultConfirmed = { benchmarkUiState = benchmarkUiState.clearConfirmedResult() },
            onRerun = controllers.benchmarkController::rerun,
            onBlockedDismissed = { benchmarkUiState = benchmarkUiState.clearBlocked() },
        ) &&
        // 홈의 기력 변동 팝업·승급을 고르는 창(#219 · #268) — 고르지 않은 승급은 저장돼 콜드 스타트에 바로 뜰 수 있어 이 줄에 선다:
        // 스플래시·엔진 준비 화면 뒤에, 출석 팝업 앞에(그 판의 일이 먼저다). 대국 화면은 판정 창이 닫힌 뒤 제 자리에서 띄운다(`GoCoachContent`).
        !ReleaseResetNoticeDialog() && !(currentDestination == ScreenDestination.Home && RankMeasureChangeDialog(rankMeasureUiState))
    ) {
        AttendanceRewardClaimDialog { next -> premiumState = next }
    }
    // 엔진 준비 화면이 덮는 동안 아래 화면을 TalkBack에서 가린다(#253) — 덮개는 터치만 막고 접근성 노드는 그대로 남았다.
    Box(modifier = if (showsEngineSetup) Modifier.clearAndSetSemantics {} else Modifier) {
    when (currentDestination) {
        ScreenDestination.Onboarding -> {
            OnboardingSlot(
                authClient = authClient,
                deviceIdentityStore = deviceIdentityStore,
                credentialManagerClient = credentialManagerClient,
                diagnosticEventLog = diagnosticEventLog,
                onOnboardingComplete = {
                    preferencesStore.save(initialPreferences.copy(hasSeenOnboarding = true))
                    currentDestination = ScreenDestination.Home
                },
            )
        }
        ScreenDestination.Home -> {
            GoCoachHomeScreen(
                onStartMatchClick = {
                    // 이어 둘 판은 여기서 지우지 않는다 — 로비의 「대국 시작하기」(`StartConfiguredGame`)가 지운다. 경고 문구(「새 대국을 시작하면」) 그대로,
                    // 로비에서 물러나면 이어하기가 남는다(QA-03, 사용자 2026-11-23 — 10-24의 「확인 즉시 지움」 `05c905d1`을 되돌렸다).
                    leaveRankMeasureGame(playerSetup, rankMeasureUiState, preferencesStore, controllers.settingsController)
                    currentDestination = ScreenDestination.GameSetup
                },
                onStartRankMeasureGame = { start ->
                    dispatch(GameUiEvent.DismissResumePrompt)
                    beginRankMeasureGame(start, rankMeasureUiState, controllers.settingsController) { dispatch(GameUiEvent.StartConfiguredGame) }
                    currentDestination = ScreenDestination.InGame
                },
                onSettingsClick = { currentDestination = ScreenDestination.Settings },
                onGameHistoryClick = { currentDestination = ScreenDestination.GameHistory },
                // 사진에서 시작하는 판은 지금 좌석을 물려받는다(`snapshotStartingFrom`) — 끝난 승급 대국의 좌석이 남아 있으면 먼저 되돌린다(#312).
                onBoardScanClick = { leaveRankMeasureGame(playerSetup, rankMeasureUiState, preferencesStore, controllers.settingsController); currentDestination = ScreenDestination.BoardScan },
                onGameRecordsClick = { currentDestination = ScreenDestination.GameRecords },
                onClassicLifeAndDeathClick = { StudyEntry.requestClassicLifeAndDeath(); currentDestination = ScreenDestination.Study },
                onBasicsClick = { StudyEntry.requestBasics(); currentDestination = ScreenDestination.Study },
                hasResumableSession = savedSessionToPrompt != null,
                resumeSummary = savedSessionToPrompt?.let { resumeSummaryFor(LocalUiStrings.current, it, screenState.engine.name) },
                onResumeClick = { showResumeDialog = true },
                playerSetup = screenState.playerSetup,
                topNotice = { HomeTopNotice(it) },
                // 홈의 왼쪽 페이지(#280) — 내 정보는 그 화면 그대로. 셋째 「실험실」은 홈이 스스로 그린다.
                myInfoPage = { scroll -> MyPageScreen(scroll) },
            )
        }
        ScreenDestination.Study -> {
            StudyScreen(onBackClick = { currentDestination = ScreenDestination.Home })
        }
        ScreenDestination.BoardScan -> {
            BoardScanSlot(
                engineClient = engineClient,
                hasResumableSession = savedSessionToPrompt != null,
                onBackClick = exitToHome,
                onStartGameWithState = { scannedState -> dispatch(GameUiEvent.ResumeSavedSession(snapshotStartingFrom(scannedState, screenState, topMovesEnabled))) },
            )
        }
        ScreenDestination.GameHistory -> {
            GameHistoryScreen(
                onBackClick = { currentDestination = ScreenDestination.Home },
                // 대국 화면에서 「복기하기」로 들어온 다시보기의 **나가는 문**(백로그 #185).
                // 왔던 곳으로 돌려보낸다 — 그 대국 화면은 아직 살아 있고 계가 결과도 그대로다.
                onReturnToGame = { currentDestination = ScreenDestination.InGame },
                // 홈의 「캐릭터 대국」과 **같은 신호**다 — 분기 대국도 저장 슬롯 하나를 밀어낸다.
                hasResumableSession = savedSessionToPrompt != null,
                // ⚠️ **분기 대국은 「이어하기」와 같은 길을 탄다**(백로그 #172). 필요한 것
                //   (수순이 실린 국면에서 시작 · 엔진을 그 자리로 동기화 · 좌석 설정 복원)이
                //   `SavedSessionController.restore`에 이미 전부 있다 — 새 진입점을 파면
                //   검증된 경로가 둘로 갈린다. 저장 슬롯을 바꾸는 것도 목적지 전환도 그 핸들러가 한다.
                // ⚠️ `topMovesEnabled`만 여기서 덮는다 — 대국 기록 화면은 지금 설정을 모르는데,
                //   복원 경로가 스냅샷의 값을 설정에 되쓰므로 그대로 두면 사용자의 설정이
                //   조용히 꺼진다(함정 2와 같은 모양).
                onStartBranchedGame = { snapshot ->
                    dispatch(GameUiEvent.ResumeSavedSession(snapshot.copy(topMovesEnabled = topMovesEnabled)))
                },
                engineScoring = engineClient, engineAnalysis = engineClient, // 지나간 국면의 형세·추천 수(백로그 #218)
            )
        }
        // 「기보 보기」(#269, 홈 타일 — 사용자 2026-10-18). 보기 화면은 그 화면의 상태다(목록 → 판), 셸의 뒤로 가기는 목록에서 홈으로.
        ScreenDestination.GameRecords -> GameRecordsScreen(engineScoring = engineClient, engineAnalysis = engineClient, onBackClick = exitToHome)
        ScreenDestination.Settings -> {
            SettingsScreen(
                authClient = authClient,
                credentialManagerClient = credentialManagerClient,
                diagnosticEventLog = diagnosticEventLog,
                screenState = screenState,
                onEvent = ::dispatch,
                selectedLanguage = selectedLanguage,
                onLanguageChange = onLanguageChange,
                onBackClick = { currentDestination = ScreenDestination.Home },
            )
        }
        ScreenDestination.GameSetup -> {
            GameSetupLobby(
                screenState = screenState,
                onEvent = ::dispatch,
                onBackClick = exitToHome,
                onStartMatch = { currentDestination = ScreenDestination.InGame }
            )
        }
        ScreenDestination.InGame -> {
            GoCoachContent(
                screenState = screenState,
                // ⚠️ 이 둘은 **그리라고** 넘기는 값이 아니다 — 벤치마크가 떠 있는 동안 대국
                // 화면의 다른 팝업을 미루라는 신호다(`GoCoachContent`의 주석).
                benchmarkProgress = benchmarkUiState.progress,
                benchmarkResult = benchmarkUiState.resultToConfirm,
                onScoreGraphExpandedChange = { expanded -> isScoreGraphExpanded = expanded },
                onFinalJudgementReview = ::activateEndgameJudgementReview,
                // 백로그 #185. 상태를 여기 두지 않는다 — 훅 예산이 0이라(`FinishedGameFlow` KDoc).
                onReviewFinishedGame = {
                    // 이어 두기만 하고 끝낸 판(#320)은 기록이 없어 펼칠 것이 없다 — 목록을 보여 준다.
                    if (!sessionSnapshot.core.isUntouchedContinuation) FinishedGameFlow.request(screenState.gameState.moves.size)
                    currentDestination = ScreenDestination.GameHistory
                },
                onOpenGameSetup = { leaveRankMeasureGame(playerSetup, rankMeasureUiState, preferencesStore, controllers.settingsController); currentDestination = ScreenDestination.GameSetup },
                // ⚠️ 대국 화면에는 나가는 길이 **뒤로가기뿐이었다** — 있긴 한데 보이지 않았다
                // (백로그 #175). 메뉴의 '대국 나가기'는 **뒤로가기와 정확히 같은 길**을 탄다
                // (2026-09-18 사용자 확정): 대국 중이면 기권을 먼저 묻고, 끝난 판이면 바로 나간다.
                // ⚠️ 2026-10-07부터 그 기권은 **판을 그 자리에서 끝낸다**(대국 화면의 「기권」 버튼과 같다) — 나가려면 끝난 판에서 한 번 더.
                // ⚠️ **여기서 팝업을 새로 만들지 말 것** — 위 `BackHandler`가 쓰는
                //   `showResignConfirmFromBack` 하나를 공유해야 두 입구가 같은 말을 한다.
                //   따로 만들면 문구·동작이 갈리고, 이 파일의 상태 훅 예산도 여유가 없다.
                onExitGame = ::leaveGame,
                selectedLanguage = selectedLanguage,
                onLanguageChange = onLanguageChange,
                turnTimeState = turnTimeState,
                onEvent = ::dispatch,
            )
        }
    }
    }
    if (showsEngineSetup) EngineSetupGateScreen(engineMode = identity.mode, onClose = { engineSetupClosed = true })
    }
}

internal enum class ScreenDestination {
    Onboarding,
    Home,
    Settings,
    Study,
    GameHistory,
    GameSetup,
    InGame,
    BoardScan,
    GameRecords,
}
