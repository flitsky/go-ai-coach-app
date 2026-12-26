package com.worksoc.goaicoach.ui.foundation

import androidx.compose.runtime.Composable

/**
 * 시스템 공유 시트(Android `ACTION_SEND` / iOS `UIActivityViewController`)로 텍스트와 링크를 공유한다.
 */
@Composable
internal expect fun rememberTextShareLauncher(): (title: String, text: String) -> Unit

/**
 * 외부 브라우저로 URL(`https://rezen.dev/g/#v1:...` 등)을 연다.
 */
@Composable
internal expect fun rememberExternalUrlLauncher(): (url: String) -> Unit
