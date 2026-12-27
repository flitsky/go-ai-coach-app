package com.worksoc.goaicoach.application

import com.worksoc.goaicoach.application.prompt.decidePromptVisibility
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PromptPriorityApplicationTest {
    @Test
    fun aSavedGameIsKnownBeforeTheEngineIsUpButTheEnginePromptWaits() {
        val beforeStartup = decidePromptVisibility(
            hasCompletedEngineStartup = false,
            isEngineBusy = true,
            hasPendingSavedSession = true,
            shouldShowResumePrompt = true,
            hasCacheOptimizationPrompt = true,
        )
        val beforeStartupWithoutSavedGame = decidePromptVisibility(
            hasCompletedEngineStartup = false,
            isEngineBusy = false,
            hasPendingSavedSession = false,
            shouldShowResumePrompt = false,
            hasCacheOptimizationPrompt = true,
        )

        assertTrue(beforeStartup.showResumePrompt)
        assertFalse(beforeStartupWithoutSavedGame.showCacheOptimizationPrompt)
    }

    @Test
    fun resumePromptTakesPriorityOverCacheOptimizationPrompt() {
        val decision = decidePromptVisibility(
            hasCompletedEngineStartup = true,
            isEngineBusy = false,
            hasPendingSavedSession = true,
            shouldShowResumePrompt = true,
            hasCacheOptimizationPrompt = true,
        )

        assertTrue(decision.showResumePrompt)
        assertFalse(decision.showCacheOptimizationPrompt)
    }

    @Test
    fun cacheOptimizationPromptShowsWhenResumePromptIsNotVisible() {
        val decision = decidePromptVisibility(
            hasCompletedEngineStartup = true,
            isEngineBusy = false,
            hasPendingSavedSession = true,
            shouldShowResumePrompt = false,
            hasCacheOptimizationPrompt = true,
        )

        assertFalse(decision.showResumePrompt)
        assertTrue(decision.showCacheOptimizationPrompt)
    }
}
