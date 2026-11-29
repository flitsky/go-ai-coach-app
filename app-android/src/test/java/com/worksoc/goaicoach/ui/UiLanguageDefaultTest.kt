package com.worksoc.goaicoach.ui

import com.worksoc.goaicoach.application.preferences.UiLanguageStorePort
import com.worksoc.goaicoach.ui.l10n.UiLanguage
import com.worksoc.goaicoach.ui.l10n.defaultUiLanguageForLocaleTag
import com.worksoc.goaicoach.ui.l10n.savedUiLanguage
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 최초 실행 시 화면 표시 언어가 기기 OS 언어를 따르고 미지원 언어는 영어로 떨어지는지 고정한다.
 * (Reddit r/baduk 초기 해외 실유저 제보 대응 — 1.8.8)
 */
class UiLanguageDefaultTest {
    private class FakeUiLanguageStore(private var savedName: String? = null) : UiLanguageStorePort {
        override fun loadName(): String? = savedName

        override fun save(languageName: String) {
            savedName = languageName
        }
    }

    @Test
    fun mapsSupportedLocaleTagsAndFallsBackToEnglish() {
        assertEquals(UiLanguage.Korean, defaultUiLanguageForLocaleTag("ko"))
        assertEquals(UiLanguage.Korean, defaultUiLanguageForLocaleTag("ko-KR"))
        assertEquals(UiLanguage.Korean, defaultUiLanguageForLocaleTag("ko_KR"))

        assertEquals(UiLanguage.Japanese, defaultUiLanguageForLocaleTag("ja"))
        assertEquals(UiLanguage.Japanese, defaultUiLanguageForLocaleTag("ja-JP"))
        assertEquals(UiLanguage.Japanese, defaultUiLanguageForLocaleTag("  JA-jp "))

        assertEquals(UiLanguage.ChineseSimplified, defaultUiLanguageForLocaleTag("zh"))
        assertEquals(UiLanguage.ChineseSimplified, defaultUiLanguageForLocaleTag("zh-CN"))
        assertEquals(UiLanguage.ChineseSimplified, defaultUiLanguageForLocaleTag("zh-Hans-CN"))
        assertEquals(UiLanguage.ChineseSimplified, defaultUiLanguageForLocaleTag("zh-TW"))

        assertEquals(UiLanguage.English, defaultUiLanguageForLocaleTag("en"))
        assertEquals(UiLanguage.English, defaultUiLanguageForLocaleTag("en-US"))
        assertEquals(UiLanguage.English, defaultUiLanguageForLocaleTag("en-GB"))
        assertEquals(UiLanguage.English, defaultUiLanguageForLocaleTag("de-DE"))
        assertEquals(UiLanguage.English, defaultUiLanguageForLocaleTag("fr-FR"))
        assertEquals(UiLanguage.English, defaultUiLanguageForLocaleTag("pt-BR"))
        assertEquals(UiLanguage.English, defaultUiLanguageForLocaleTag("ro-RO"))
        assertEquals(UiLanguage.English, defaultUiLanguageForLocaleTag(""))
        assertEquals(UiLanguage.English, defaultUiLanguageForLocaleTag(null))
    }

    @Test
    fun savedUiLanguagePrefersUserChoiceOverDeviceLocale() {
        val store = FakeUiLanguageStore(savedName = UiLanguage.Japanese.name)
        assertEquals(
            UiLanguage.Japanese,
            savedUiLanguage(store, defaultLanguage = UiLanguage.English),
        )
    }

    @Test
    fun savedUiLanguageUsesDeviceLocaleOnFreshInstallOrUnknownSavedValue() {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals(UiLanguage.English, savedUiLanguage(FakeUiLanguageStore(null)))
            assertEquals(UiLanguage.English, savedUiLanguage(FakeUiLanguageStore("UnknownLang")))

            Locale.setDefault(Locale.KOREA)
            assertEquals(UiLanguage.Korean, savedUiLanguage(FakeUiLanguageStore(null)))

            Locale.setDefault(Locale.JAPAN)
            assertEquals(UiLanguage.Japanese, savedUiLanguage(FakeUiLanguageStore(null)))

            Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
            assertEquals(UiLanguage.ChineseSimplified, savedUiLanguage(FakeUiLanguageStore(null)))

            Locale.setDefault(Locale.GERMANY)
            assertEquals(UiLanguage.English, savedUiLanguage(FakeUiLanguageStore(null)))
        } finally {
            Locale.setDefault(originalLocale)
        }
    }
}
