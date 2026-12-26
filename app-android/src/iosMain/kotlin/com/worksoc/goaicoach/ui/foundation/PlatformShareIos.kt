package com.worksoc.goaicoach.ui.foundation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.uikit.LocalUIViewController
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.popoverPresentationController

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun rememberTextShareLauncher(): (title: String, text: String) -> Unit {
    val controller = LocalUIViewController.current
    return remember(controller) {
        { _, text ->
            runCatching {
                val activity = UIActivityViewController(
                    activityItems = listOf(text),
                    applicationActivities = null,
                )
                // iPad에서 팝오버 앵커 없이 띄우면 크래시가 나므로 중앙 앵커를 안전하게 묶는다.
                activity.popoverPresentationController?.let { popover ->
                    popover.sourceView = controller.view
                    popover.sourceRect = CGRectMake(0.0, 0.0, 1.0, 1.0)
                }
                controller.presentViewController(activity, animated = true, completion = null)
            }
        }
    }
}

@Composable
internal actual fun rememberExternalUrlLauncher(): (url: String) -> Unit =
    remember {
        { url ->
            runCatching {
                val nsUrl = NSURL.URLWithString(url) ?: return@runCatching
                UIApplication.sharedApplication.openURL(
                    url = nsUrl,
                    options = emptyMap<Any?, Any?>(),
                    completionHandler = null,
                )
            }
        }
    }
