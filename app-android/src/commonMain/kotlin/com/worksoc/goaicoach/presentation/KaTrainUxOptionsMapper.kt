package com.worksoc.goaicoach.presentation

import com.worksoc.goaicoach.application.preferences.UserPreferencesSnapshot

internal fun UserPreferencesSnapshot.toKaTrainUxOptions(): KaTrainUxOptions =
    KaTrainUxOptions(
        showCoordinates = showCoordinates,
        showMoveNumbers = showMoveNumbers,
        showLastMoveRing = showLastMoveRing,
        showOwnershipOverlay = showOwnershipOverlay,
        isDirectPlayEnabled = isDirectPlayEnabled,
        showMoveReview = showMoveReview,
        isPlayHapticEnabled = isPlayHapticEnabled,
        isPlayEffectEnabled = isPlayEffectEnabled,
        isBoardMaxSize = isBoardMaxSize,
        isLargeHeldStoneEnabled = isLargeHeldStoneEnabled,
    )

/** [next]로 바꾸되 **유료 표시 둘은 지금 값 그대로** 둔다(백로그 #313) — 그 둘은 유료 확인을 지나는 길로만 바뀐다. */
internal fun KaTrainUxOptions.withFreeOptionsOf(next: KaTrainUxOptions): KaTrainUxOptions =
    next.copy(showOwnershipOverlay = showOwnershipOverlay, showMoveReview = showMoveReview)

/**
 * The "Eval" action button currently also drives the ownership-gradient overlay.
 * [onEvalGradientActivated] is the gradient-specific hook (today: requesting a fresh
 * score estimate) so the two concerns can be split into separate toggles later without
 * touching the on/off state transition itself.
 */
internal fun KaTrainUxOptions.applyEvalActivation(
    onEvalGradientActivated: () -> Unit,
): KaTrainUxOptions {
    val activated = !showOwnershipOverlay
    if (activated) {
        onEvalGradientActivated()
    }
    return copy(showOwnershipOverlay = activated)
}
