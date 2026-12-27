package com.worksoc.goaicoach.ui.shell

import androidx.compose.runtime.Composable
import com.worksoc.goaicoach.application.engine.EngineSessionClient
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.ui.vision.BoardScanScreen

@Composable
internal actual fun BoardScanSlot(
    engineClient: EngineSessionClient,
    hasResumableSession: Boolean,
    onBackClick: () -> Unit,
    onStartGameWithState: (GameState) -> Unit,
) {
    BoardScanScreen(
        engineClient = engineClient,
        hasResumableSession = hasResumableSession,
        onBackClick = onBackClick,
        onStartGameWithState = onStartGameWithState,
    )
}
