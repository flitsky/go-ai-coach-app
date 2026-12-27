package com.worksoc.goaicoach.application.prompt

data class PromptVisibilityDecision(
    val showResumePrompt: Boolean,
    val showCacheOptimizationPrompt: Boolean,
)

/**
 * 이어 둘 판이 있다는 것은 **엔진과 상관없는 사실**이라 엔진을 기다리지 않는다. 홈의 「이어하기」뿐 아니라 새 대국 · 기록 분기의
 * 덮어쓰기 경고도 이 값을 본다 — 엔진이 켜지기를 기다리던 때는, 앱을 켜자마자 새 대국을 시작하면 이어 둘 판이 말없이 지워졌다.
 * 캐시 최적화 권유는 엔진으로 하는 일이라 그대로 기다린다.
 */
fun decidePromptVisibility(
    hasCompletedEngineStartup: Boolean,
    isEngineBusy: Boolean,
    hasPendingSavedSession: Boolean,
    shouldShowResumePrompt: Boolean,
    hasCacheOptimizationPrompt: Boolean,
): PromptVisibilityDecision {
    val showResume = hasPendingSavedSession && shouldShowResumePrompt
    return PromptVisibilityDecision(
        showResumePrompt = showResume,
        showCacheOptimizationPrompt = hasCompletedEngineStartup && !isEngineBusy && hasCacheOptimizationPrompt && !showResume,
    )
}
