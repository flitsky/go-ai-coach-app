package com.worksoc.goaicoach.ui.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/*
 * 테마 역할(`MaterialTheme.colorScheme`)로 표현되지 않는 **고정색**의 정본(refactor backlog #51).
 *
 * 2026-09-28까지 이 값들은 화면 파일 곳곳에 `Color(0xFF…)`·`Color.White`로 흩어져 있었다. 이 파일은
 * 그것을 **값 그대로** 옮겨 왔을 뿐이다 — 이름을 붙였지 색을 고치지 않았다(전후 스크린샷이 픽셀까지
 * 같다: `DesignTokenScreenshotTest`). 톤을 바꾸고 싶다면 여기 한 곳만 고치면 된다.
 *
 * ⚠️ **먼저 테마 역할을 찾을 것.** 브랜드 초록 바탕 위 흰 글자는 `colorScheme.onPrimary`가 이미 같은
 * 값이라 그쪽을 쓴다. 여기 있는 것은 테마가 **몰라야 하는** 색이다 — 돌의 흑백(테마를 따라 바뀌면 안
 * 된다), 카메라 사진 위 오버레이, 외부 브랜드(Google), 한 화면만의 차트 색.
 *
 * ⚠️ `ui.designsystem` 밖에서 색 리터럴을 새로 쓰면 `DesignTokenLiteralRatchetTest`가 빨개진다.
 * 바둑판 자체의 색은 [GoBoardColors]·[GoBoardPalette], 프리미엄 금색은 `PremiumTheme.kt`에 있다.
 */

/** 앱 전역에서 테마 역할이 없는 강조 바탕 위 글자색. */
internal object AppPalette {
    /**
     * 진한 강조 바탕 위 글자 — **바탕이 브랜드 초록일 수도 프리미엄 금색일 수도 있는** 자리(로비의 대국 시작
     * 버튼)라 `onPrimary`로 묶을 수 없다. 금색 바탕에는 테마 역할이 없다.
     */
    val OnAccent = Color.White
}

/**
 * Google 브랜드 블루 — 외부 브랜드 가이드의 값이라 테마를 따르지 않는다. 버튼 배경이 아니라
 * `SocialLoginButton`의 왼쪽 글리프 색으로만 쓴다(Google 로고를 실제 에셋으로 그릴 수 있으면
 * `leadingIconRes`가 우선이라 이 색은 안 쓰인다 — 벡터 에셋이 없는 수단의 단색 placeholder용).
 * 2026-09-28까지 `ui.account`에 있었다(refactor backlog #51).
 */
internal val GoogleBrandBlue = Color(0xFF4285F4)

/**
 * 바둑판 **밖**에서 그리는 돌(좌석 카드 글리프·승자 테두리·통과 알림·판 보정 범례).
 *
 * ⚠️ **백 글리프는 흰색이 아니라 회색이다**([WhiteGlyph]) — 좌석 카드와 결과 배지의 바탕이 밝은
 * `surfaceVariant`라 흰 테두리·글리프는 **있으나 마나**가 된다(#190, `FinalResultBadgeContractTest`).
 * 둘이 이 한 값을 같이 쓰므로 더는 한쪽만 고쳐져 백이 두 색이 되는 일이 없다.
 */
internal object StonePalette {
    val Black = Color.Black
    val White = Color.White

    /** 밝은 바탕 위 흰 돌의 윤곽(판 보정 범례). */
    val WhiteOutline = Color.Gray

    val BlackGlyph = Color.Black
    val WhiteGlyph = Color.Gray
}

/** 홈 로고(흑백 두 돌과 둘레)의 색 — 바둑판 돌([GoBoardPalette])과는 별개의 그림이다. */
internal object HomeLogoPalette {
    val Backdrop = Color(0xFFF5F0E6)
    val RingBorder = Color(0xFFE5DDD0)
    val BlackStoneGradient = listOf(
        Color(0xFF7A7A7A),
        Color(0xFF3D3D3D),
        Color(0xFF161616),
        Color(0xFF000000),
    )
    val WhiteStoneBorder = Color(0xFFD3C9B8)
    val WhiteStoneGradient = listOf(
        Color(0xFFFFFFFF),
        Color(0xFFF7F3EB),
        Color(0xFFD6CCC0),
    )
}

/**
 * 홈 아래 탭 줄의 바탕(백로그 #281 A안, 사용자 2026-10-23) — 구분선 없이 **바탕 톤**으로 페이지와 가른다.
 * 밝은 쪽은 페이지 크림(`background`)보다 한 단 짙고, 어두운 쪽은 페이지(`#1A1815`)와 카드(`surface` `#24211D`) 사이다.
 * ⚠️ 테마의 `surfaceContainer`를 쓰지 않는 이유: 앱의 두 색 구성이 그 역할을 채우지 않아 M3 기본(보라 끼)이 들어 있고,
 *   그 역할을 채우면 메뉴 · 대화창 같은 다른 부품의 바탕까지 함께 바뀐다.
 */
internal object HomeTabBarPalette {
    val Container: Color
        @Composable @ReadOnlyComposable
        get() = if (LocalAppDarkTheme.current) Color(0xFF221F1B) else Color(0xFFEFE8DA)
}

/**
 * 종이 질감의 색 한 벌(백로그 #303 — 대국 페이지 맨 위의 명언, 사용자 2026-11-06: *"명언록의 배경에 적합하게 … 너무 튀지는 않게 종이 질감 등으로"*).
 * 밝은 쪽은 페이지 크림(`background` `#F6F1E7`)보다 한 단 밝은 미색 종이에 옅은 갈색 결, 어두운 쪽은 페이지(`#1A1815`)와 카드(`#24211D`) 사이의
 * 따뜻한 먹색 종이에 옅은 밝은 결이다. 값은 스레드가 정했다(사용자 확인 전) — 그림은 [paperTexture].
 */
internal object PaperPalette {
    val Base: Color
        @Composable @ReadOnlyComposable
        get() = if (LocalAppDarkTheme.current) Color(0xFF27231E) else Color(0xFFFBF7EE)

    /** 종이 결(점 · 짧은 섬유)의 색 — 알파까지 여기서 정한다. */
    val Grain: Color
        @Composable @ReadOnlyComposable
        get() = if (LocalAppDarkTheme.current) Color(0x14FFF3DC) else Color(0x1A6B4F2A)

    /** 종이의 가장자리 선. */
    val Edge: Color
        @Composable @ReadOnlyComposable
        get() = if (LocalAppDarkTheme.current) Color(0xFF3A342C) else Color(0xFFE6DBC6)
}

/**
 * 사용자 아바타 원. ⚠️ [Backgrounds]는 **전부 흰 글자([Initial])가 읽히는 어두운 색이다** — 밝은 색을
 * 더하면 원 안 글자가 사라진다.
 */
internal object AvatarPalette {
    val Initial = Color.White

    /** 이름이 없을 때의 회색 — "아직 안 정했다"가 색으로도 보이게 한다. */
    val Empty = Color(0xFF9E9E9E)

    val Backgrounds: List<Color> = listOf(
        Color(0xFF1B7F5A),
        Color(0xFF2E6DB4),
        Color(0xFF8A4FBE),
        Color(0xFFB4542E),
        Color(0xFF3F6B2B),
        Color(0xFFA83E5B),
    )
}

/** 대국 화면 좌석 카드·착수 버튼. */
internal object GameStatusPalette {
    /** 좌석 카드의 「흑 (AI)」 — 카드 바탕(테마의 `surfaceVariant` · `primary` 12%)을 따라 야간 모드에서는 밝은 글자다(#272). */
    val SeatLabel: Color
        @Composable @ReadOnlyComposable
        get() = if (LocalAppDarkTheme.current) Color(0xFFECE5D8) else Color(0xFF1F1F1F)

    /** 착수 버튼의 글자 — 버튼이 **돌 모양(밝은 면)** 이라 테마와 무관하게 짙은 글자다. */
    val StoneFaceLabel = Color(0xFF1F1F1F)
    val PlayButtonDisabledContainer = Color(0xFFECEFF1)
    val PlayButtonDisabledContent = Color(0xFFB0BEC5)

    /** 차례가 아닌 좌석 카드의 테두리 — 야간 모드에서는 바탕보다 조금 밝은 갈색 선(#272). */
    val InactiveStateBorder: Color
        @Composable @ReadOnlyComposable
        get() = if (LocalAppDarkTheme.current) Color(0xFF4A443C) else Color(0xFFCFD8DC)
}

/** 형세 그래프 패널의 색 한 벌. */
internal class ScoreGraphColors(
    val background: Color,
    val border: Color,
    val gridLine: Color,
    val title: Color,
    val label: Color,
    val scoreLine: Color,
    val activeDot: Color,
    val jigoLine: Color,
)

/**
 * 형세 그래프 패널(슬레이트 계열 — 이 차트만의 색이다). 밝은 쪽과 야간 모드(#272)의 두 벌 — 그리는 쪽은 [current]를 컴포지션에서 한 번 집어
 * 그리기 블록에 넘긴다(그리기 블록 안에서는 컴포지션 값을 읽을 수 없다).
 */
internal object ScoreGraphPalette {
    val Light = ScoreGraphColors(
        background = Color(0xFFF8FAFC),
        border = Color(0xFFE2E8F0),
        gridLine = Color(0xFFE2E8F0),
        title = Color(0xFF475569),
        label = Color(0xFF64748B),
        scoreLine = Color(0xFF3B82F6),
        activeDot = Color(0xFFEF4444),
        jigoLine = Color(0xFF94A3B8),
    )

    /** 같은 슬레이트 계열을 어둡게 — 판은 짙은 남회색, 선 · 점은 어두운 바탕에서 보이게 한 단 밝게. */
    val Dark = ScoreGraphColors(
        background = Color(0xFF1E232B),
        border = Color(0xFF334155),
        gridLine = Color(0xFF2B3440),
        title = Color(0xFFCBD5E1),
        label = Color(0xFF94A3B8),
        scoreLine = Color(0xFF60A5FA),
        activeDot = Color(0xFFF87171),
        jigoLine = Color(0xFF64748B),
    )

    val current: ScoreGraphColors
        @Composable @ReadOnlyComposable
        get() = if (LocalAppDarkTheme.current) Dark else Light
}

/**
 * 카메라 바둑판 인식(사진 분석) — **사진 위**에 그리므로 테마와 무관한 어두운 바탕·흰 글자다.
 */
internal object VisionPalette {
    val Backdrop = Color.Black
    val EditorBackdrop = Color(0xFF121212)
    val OnBackdrop = Color.White
    val OnBackdropMuted = Color.LightGray

    /** 인식 가이드 사각형·코너 핀의 기본색. */
    val Guide = Color(0xFF4CAF50)

    /** 코너 강조·드래그 중인 핀. */
    val GuideHighlight = Color(0xFFFFD700)

    /** 보정 화면의 「확인 필요」 교점 테두리(#263) — 흑·백 돌과 나무판 위에서 모두 보이는 주황. */
    val Attention = Color(0xFFFF8F00)

    val PinCenter = Color.Black
    val ShutterBusy = Color.Gray
    val ShutterProgress = Color.DarkGray
}

/**
 * 원탭 기보 공유 & 자랑 카드 미리보기([GameShareCardDialog])의 전용 다크 에메랄드·골드 팔레트.
 * `rezen.dev/g/` 웹 공유 카드와 동일한 톤을 유지하기 위해 테마 모드와 무관한 고정색으로 관리한다.
 */
internal object ShareCardPalette {
    val Background = Color(0xFF14211D)
    val Border = Color(0xFF2B4D42)
    val BadgeBackground = Color(0xFFF2C879)
    val BadgeInk = Color(0xFF1B1506)
    val AccentInk = Color(0xFF7CD8CB)
    val PrimaryInk = Color(0xFFF3F8F5)
    val MutedInk = Color(0xFFAAC0B7)
}
