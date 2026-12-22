package com.worksoc.goaicoach.ui.monetization

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.worksoc.goaicoach.ios.IosAppMonetization
import com.worksoc.goaicoach.platform.AppMonetization

@Composable
internal actual fun rememberAppMonetization(): AppMonetization = LocalIosAppMonetization.current

/** 앱 뿌리(`IosAppRoot`)가 프로세스에 하나 만들어 내려 준다 — 기본값은 스토어 없는 묶음(카탈로그 · 미리보기). */
internal val LocalIosAppMonetization = staticCompositionLocalOf { IosAppMonetization(store = null, ads = null, music = null) }
