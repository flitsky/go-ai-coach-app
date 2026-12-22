package com.worksoc.goaicoach.ui.foundation

import com.worksoc.goaicoach.platform.AppPlatform

internal actual fun defaultAppPlatform(): AppPlatform =
    error("AppPlatform not provided — MainViewController provides LocalAppPlatform")
