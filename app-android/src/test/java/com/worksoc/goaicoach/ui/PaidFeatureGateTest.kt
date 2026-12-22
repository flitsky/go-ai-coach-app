package com.worksoc.goaicoach.ui

import com.worksoc.goaicoach.application.consumable.ConsumableCatalog
import com.worksoc.goaicoach.application.consumable.ConsumableInventory
import com.worksoc.goaicoach.application.consumable.ConsumableSpendDecision
import com.worksoc.goaicoach.application.consumable.decideConsumableSpend
import com.worksoc.goaicoach.application.premium.state.AllowedVia
import com.worksoc.goaicoach.application.premium.state.FeatureAccess
import com.worksoc.goaicoach.application.premium.state.FeatureId
import com.worksoc.goaicoach.application.premium.state.MatchFreeUses
import com.worksoc.goaicoach.application.premium.state.OneShotLedger
import com.worksoc.goaicoach.application.premium.state.PaidFeatureRequest
import com.worksoc.goaicoach.application.premium.state.PremiumState
import com.worksoc.goaicoach.application.premium.state.UnlockOption
import com.worksoc.goaicoach.architecture.RepoPaths
import com.worksoc.goaicoach.architecture.readContractSource
import com.worksoc.goaicoach.presentation.EveryMoveDisplay
import com.worksoc.goaicoach.presentation.GameActionButtonRole
import com.worksoc.goaicoach.presentation.GameActionButtonState
import com.worksoc.goaicoach.presentation.GameUiEvent
import com.worksoc.goaicoach.presentation.KaTrainUxOptions
import com.worksoc.goaicoach.presentation.dispatchGameUiEvent
import com.worksoc.goaicoach.presentation.gameUiEventHandlers
import com.worksoc.goaicoach.ui.l10n.UiLanguage
import com.worksoc.goaicoach.ui.l10n.UiStrings
import com.worksoc.goaicoach.ui.l10n.freeAnalysisUsedToastFor
import com.worksoc.goaicoach.ui.monetization.ConsumableUiState
import com.worksoc.goaicoach.ui.monetization.PaidFeatureGate
import com.worksoc.goaicoach.ui.monetization.PremiumUiState
import com.worksoc.goaicoach.ui.monetization.withAccessAsDrawn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 유료 기능의 문(백로그 #313)을 **앱과 같은 길**(`dispatchGameUiEvent` → [PaidFeatureGate])로 지나 본다 — 화면은 하나도 없다.
 * 화면을 새로 짜도 여기 적힌 동작은 그대로여야 한다.
 */
class PaidFeatureGateTest {
    private val strings = UiStrings.forLanguage(UiLanguage.Korean)

    /** 한 대국 화면의 상태 — 사용자가 가진 것(권한·무료 횟수·1회권)과 켜져 있는 것. */
    private inner class Game(
        var access: FeatureAccess = FeatureAccess.Locked(setOf(UnlockOption.AdGrant, UnlockOption.Purchase)),
        private val isFreeUseMatch: Boolean = false,
        evalTickets: Int = 0,
        var areButtonsEnabled: Boolean = true,
    ) {
        val gate = PaidFeatureGate()
        val notices = mutableListOf<String>()
        var options = KaTrainUxOptions()
        var topMovesOn = false
        var undone = 0
        var moveCount = 10
        var matchGeneration = 1L
        var inventory = ConsumableInventory().withGranted(ConsumableCatalog.EvalOnce.id, evalTickets)
        private var ledger = OneShotLedger()
        private var freeUses = MatchFreeUses()

        private val consumables
            get() = ConsumableUiState(
                inventory = inventory,
                oneShotFeatures = ledger.visible,
                paidAtMove = ledger.paidAtMove,
                spend = { item ->
                    decideConsumableSpend(item, inventory, PremiumState(), nowMillis = 0L)
                        .also { decision -> if (decision is ConsumableSpendDecision.Spent) inventory = decision.inventory }
                },
                markOneShot = { featureId, at -> ledger = ledger.mark(featureId, at) },
                clearOneShot = { featureId -> ledger = ledger.hide(featureId) },
                freeUsesRemaining = { featureId -> if (isFreeUseMatch) freeUses.remaining(featureId, matchGeneration) else 0 },
                useFree = { featureId ->
                    (isFreeUseMatch && freeUses.remaining(featureId, matchGeneration) > 0)
                        .also { used -> if (used) freeUses = freeUses.afterUsing(featureId, matchGeneration) }
                },
            )

        fun freeUsesLeft(featureId: FeatureId) = consumables.freeUsesRemaining(featureId)

        /** 화면이 다시 그려진 뒤 이벤트 하나를 보낸다. */
        fun send(event: GameUiEvent) {
            fun button(role: GameActionButtonRole, event: GameUiEvent, isOn: Boolean) =
                GameActionButtonState(role, role.name, event, enabled = areButtonsEnabled, isFilled = isOn)
            gate.update(
                PaidFeatureGate.Inputs(
                    premium = PremiumUiState(resolve = { access }),
                    consumables = consumables,
                    moveCount = moveCount,
                    matchGeneration = matchGeneration,
                    actionButtons = listOf(
                        button(GameActionButtonRole.Eval, GameUiEvent.ToggleEvalWithGradient, options.showOwnershipOverlay),
                        button(GameActionButtonRole.TopMoves, GameUiEvent.ToggleTopMoves, topMovesOn),
                        button(GameActionButtonRole.Undo, GameUiEvent.UndoLastTurn, isOn = false),
                    ),
                    strings = strings,
                    showNotice = { message, _ -> notices += message },
                ),
            )
            dispatchGameUiEvent(
                event,
                gameUiEventHandlers(
                    runPaidFeature = gate::run,
                    isTopMovesEnabled = { topMovesOn },
                    toggleEvalWithGradient = { options = options.copy(showOwnershipOverlay = !options.showOwnershipOverlay) },
                    showTopMoves = { topMovesOn = true },
                    hideTopMoves = { topMovesOn = false },
                    undoLastTurn = { undone++ },
                    updateUxOptions = { change -> options = change(options) },
                ),
            )
        }
    }

    private val turnOnEverything = listOf(
        GameUiEvent.ToggleEvalWithGradient,
        GameUiEvent.ToggleTopMoves,
        GameUiEvent.UndoLastTurn,
        GameUiEvent.ChangeEveryMoveDisplay(EveryMoveDisplay.Eval, enabled = true),
        GameUiEvent.ChangeEveryMoveDisplay(EveryMoveDisplay.TopMoves, enabled = true),
        GameUiEvent.ChangeEveryMoveDisplay(EveryMoveDisplay.MoveReview, enabled = true),
    )

    /** 완료 조건 — 화면이 확인을 빠뜨리고 이벤트만 보내도 잠긴 기능은 켜지지 않고 구매 안내가 뜬다. */
    @Test
    fun aLockedUserCannotTurnAnythingOnByEventsAlone() {
        turnOnEverything.forEach { event ->
            val game = Game()
            game.send(event)
            assertEquals("$event 가 확인 없이 켜졌다.", KaTrainUxOptions(), game.options)
            assertFalse("$event", game.topMovesOn)
            assertEquals("$event", 0, game.undone)
            assertTrue("$event 에 구매 안내가 뜨지 않는다.", game.gate.isUpsellVisible)
            assertEquals("$event", emptyList<String>(), game.notices)
            game.gate.dismissUpsell()
            assertFalse(game.gate.isUpsellVisible)
        }
    }

    /** 메뉴의 「매 수마다」는 1회권과 무료 사용을 먹지 않는다 — 단추와 같은 이벤트로 합치면 여기서 깨진다. */
    @Test
    fun theEveryMoveSwitchLeavesTicketsAndFreeUsesAlone() {
        val game = Game(isFreeUseMatch = true, evalTickets = 2)
        game.send(GameUiEvent.ChangeEveryMoveDisplay(EveryMoveDisplay.Eval, enabled = true))

        assertFalse(game.options.showOwnershipOverlay)
        assertTrue(game.gate.isUpsellVisible)
        assertEquals(2, game.inventory.countOf(ConsumableCatalog.EvalOnce.id))
        assertEquals(MatchFreeUses.PerMatch, game.freeUsesLeft(FeatureId.Eval))
    }

    /** 승급 대국·바쁜 엔진은 단추만 막는다 — 「매 수마다」는 설정이라 그때도 바뀐다. */
    @Test
    fun aDisabledButtonStopsTheButtonsButNotTheEveryMoveSwitches() {
        val game = Game(access = FeatureAccess.Allowed(AllowedVia.Purchase), areButtonsEnabled = false)
        listOf(GameUiEvent.ToggleEvalWithGradient, GameUiEvent.ToggleTopMoves, GameUiEvent.UndoLastTurn).forEach(game::send)
        assertEquals(KaTrainUxOptions(), game.options)
        assertFalse(game.topMovesOn)
        assertEquals(0, game.undone)
        assertFalse("꺼진 단추에 구매 안내가 떴다.", game.gate.isUpsellVisible)

        EveryMoveDisplay.entries.forEach { game.send(GameUiEvent.ChangeEveryMoveDisplay(it, enabled = true)) }
        assertEquals(KaTrainUxOptions(showOwnershipOverlay = true, showMoveReview = true), game.options)
        assertTrue(game.topMovesOn)
    }

    /**
     * 한 수 안의 켜기 → 끄기 → 켜기는 값을 한 번만 낸다(#44). 그리고 무료 3회 → 1회권 → 구매 안내 차례로 간다(#228) —
     * 잔량은 쓴 **뒤**의 수를 말하고, 「매 수마다」 안내는 한 판에 한 번만 붙는다.
     */
    @Test
    fun theEvalButtonSpendsTheFreeUsesThenTheTicketAndSaysWhatIsLeft() {
        val game = Game(isFreeUseMatch = true, evalTickets = 1)
        repeat(3) { game.send(GameUiEvent.ToggleEvalWithGradient) }
        assertTrue(game.options.showOwnershipOverlay)
        assertEquals("같은 수에서 껐다 켰는데 또 값을 냈다.", 2, game.freeUsesLeft(FeatureId.Eval))
        assertEquals(listOf(freeAnalysisUsedToastFor(UiLanguage.Korean, 2) + "\n" + strings.everyMoveHint), game.notices)

        fun nextMove() {
            game.send(GameUiEvent.ToggleEvalWithGradient) // 끈다
            game.moveCount += 2
            game.notices.clear()
            game.send(GameUiEvent.ToggleEvalWithGradient) // 다음 수에서 켠다
        }
        nextMove()
        assertEquals(listOf(freeAnalysisUsedToastFor(UiLanguage.Korean, 1)), game.notices)
        nextMove()
        assertEquals(1, game.inventory.countOf(ConsumableCatalog.EvalOnce.id))
        nextMove()
        assertEquals("무료분을 다 쓴 뒤에 1회권을 쓰지 않았다.", 0, game.inventory.countOf(ConsumableCatalog.EvalOnce.id))
        assertEquals(listOf(strings.consumableSpentToast(ConsumableCatalog.EvalOnce, 0)), game.notices)
        nextMove()
        assertFalse(game.options.showOwnershipOverlay)
        assertTrue(game.gate.isUpsellVisible)
        assertEquals(emptyList<String>(), game.notices)
    }

    /** 무르기는 표시가 아니라 동작이다 — 누를 때마다 한 번씩 닳고, 「매 수마다」 안내는 붙지 않는다(#242). */
    @Test
    fun undoSpendsOneFreeUseEveryTime() {
        val game = Game(isFreeUseMatch = true)
        repeat(MatchFreeUses.PerMatch + 1) { game.send(GameUiEvent.UndoLastTurn) }

        assertEquals(MatchFreeUses.PerMatch, game.undone)
        assertEquals(listOf(2, 1, 0).map { freeAnalysisUsedToastFor(UiLanguage.Korean, it) }, game.notices)
        assertTrue(game.gate.isUpsellVisible)
    }

    /** 열려 있으면 아무것도 닳지 않는다 — 단추에는 「매 수마다」 안내만 한 판에 한 번, 새 판이면 다시 붙는다. */
    @Test
    fun whatIsOpenCostsNothingAndTheHintComesOncePerGame() {
        val game = Game(access = FeatureAccess.Allowed(AllowedVia.AdGrant), isFreeUseMatch = true, evalTickets = 1)
        game.send(GameUiEvent.ToggleEvalWithGradient)
        game.send(GameUiEvent.ToggleTopMoves)
        game.send(GameUiEvent.UndoLastTurn)
        assertTrue(game.options.showOwnershipOverlay && game.topMovesOn && game.undone == 1)
        assertEquals(1, game.inventory.countOf(ConsumableCatalog.EvalOnce.id))
        listOf(FeatureId.Eval, FeatureId.TopMoves, FeatureId.Undo).forEach { assertEquals(MatchFreeUses.PerMatch, game.freeUsesLeft(it)) }
        assertEquals(listOf(strings.everyMoveHint), game.notices)

        // 빈 판에서 이미 알렸으면 첫 수를 둔 뒤에 또 알리지 않는다 — 한 판의 경계는 수순이 아니라 대국 세대다.
        game.moveCount = 0
        game.matchGeneration++
        game.send(GameUiEvent.ToggleTopMoves) // 끈다
        game.send(GameUiEvent.ToggleTopMoves)
        assertEquals(listOf(strings.everyMoveHint, strings.everyMoveHint), game.notices)
        game.send(GameUiEvent.ToggleTopMoves) // 끈다
        game.moveCount++
        game.send(GameUiEvent.ToggleTopMoves)
        assertEquals("같은 판에서 안내가 또 붙었다.", 2, game.notices.size)
    }

    /**
     * 광고 1시간이 내 차례 도중에 끝나도, **열린 모습으로 그려진 단추**는 무료 횟수를 먹지 않는다 — 문은 그릴 때의 권한으로 정한다.
     * 셸이 이 문을 dispatch에 꽂고 권한 provider 안에 두는지도 함께 본다(값을 채우는 자리가 틀리면 전부 잠기거나 전부 열린다).
     */
    @Test
    fun theGateJudgesByTheAccessTheButtonsWereDrawnWith() {
        var access: FeatureAccess = FeatureAccess.Allowed(AllowedVia.AdGrant)
        val drawn = PremiumUiState(resolve = { access }).withAccessAsDrawn()
        access = FeatureAccess.Locked(setOf(UnlockOption.AdGrant))
        assertEquals(FeatureAccess.Allowed(AllowedVia.AdGrant), drawn.resolve(FeatureId.Eval))

        val gate = RepoPaths.uiFile("PaidFeatureGate.kt").readContractSource()
        assertTrue("문이 누르는 순간의 권한을 다시 묻는다.", gate.contains("LocalPremiumUiState.current.withAccessAsDrawn()"))
        val shell = RepoPaths.goCoachApp.readContractSource()
        assertTrue("dispatch가 유료 기능의 문을 지나지 않는다(#313).", shell.contains("runPaidFeature = paidFeatureGate::run"))
        assertTrue(
            "문이 1회권 provider 밖에 있다 — 기본값(전부 잠김)을 읽는다.",
            shell.substringAfter("LocalConsumableUiState provides consumableUiState", "").contains("PaidFeatureGateHost(paidFeatureGate"),
        )
    }

    /** 화면이 서기 전(값을 아직 모름)에 온 요청은 받지 않는다 — 확인할 수 없으면 열지 않는다. */
    @Test
    fun anUnpreparedGateOpensNothing() {
        var ran = false
        PaidFeatureGate().run(PaidFeatureRequest.UndoOnce) { ran = true }
        assertFalse(ran)
    }

    /**
     * **값을 쓰는 코드가 화면으로 돌아오지 않는다.** 대국의 차감·기록은 문 한 곳뿐이다 — 광고 스킵권은 구매 안내 창이,
     * 다시보기의 1회권은 제 원장이 쓴다.
     */
    @Test
    fun noGameScreenSpendsOrRecordsAPaymentByItself() {
        val spending = Regex("""\b(useFree|markOneShot|clearOneShot|spend)\s*\(""")
        val allowed = setOf("PaidFeatureGate.kt", "PremiumUiState.kt", "ReplayAnalysis.kt")
        val offenders = RepoPaths.uiSourceFiles()
            .filter { file -> file.name !in allowed && spending.containsMatchIn(file.readContractSource()) }
            .map { it.name }
        assertEquals("화면이 유료 확인을 직접 한다 — `PaidFeatureGate`로 옮길 것(#313).", emptyList<String>(), offenders)
        assertTrue("자기검증 — 문이 이 정규식에 걸려야 한다.", spending.containsMatchIn(RepoPaths.uiFile("PaidFeatureGate.kt").readContractSource()))
        listOf("GamePlaySection.kt", "KaTrainUxPanels.kt").forEach { name ->
            assertFalse("$name 이 구매 안내를 스스로 띄운다(#313).", RepoPaths.uiFile(name).readContractSource().contains("PremiumUpsellDialogHost("))
        }
    }
}
