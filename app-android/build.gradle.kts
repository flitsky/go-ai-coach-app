import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    // KMP(백로그 #294 — iOS 이식 X안): 안드로이드 앱 모듈이 **제자리에서** 멀티플랫폼이 된다. 지금 코드는 `src/main/java` 그대로
    // androidMain이고, 웨이브마다 옮겨도 되는 파일만 `src/commonMain/kotlin`으로 간다(같은 패키지). iOS 프레임워크도 이 모듈이 낸다.
    // ⚠️ AGP 9부터는 KMP + `com.android.application`이 막힌다 — 그때 안드로이드 입구(Application · Activity · 매니페스트 · 빌드 타입)를
    //    얇은 `androidApp` 모듈로 떼어 낸다(이식 계획 §1). 이 저장소는 AGP 8.13에 머문다.
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.spotless)
    // 오픈소스 라이선스 화면(백로그 #195) — 빌드마다 의존성 목록을 모아 `R.raw.aboutlibraries`로 싣는다.
    alias(libs.plugins.aboutlibraries.android)
    // apply false로 등록만 해두고, 실제 적용은 아래에서 google-services.json 존재 여부에
    // 따라 조건부로 한다 — plugins{} 블록 안에서는 file()을 쓸 수 없어 여기서는 등록만 한다.
    alias(libs.plugins.google.services) apply false
}

val hasGoogleServicesJson = file("google-services.json").exists()
val debugGoogleServicesSkipped = hasGoogleServicesJson &&
    !file("src/debug/google-services.json").exists() &&
    !file("google-services.json").readText().contains("com.zenit9hub.ai.baduk.debug")

// google-services.json이 아직 없으면(Firebase 콘솔 설정 전) 플러그인을 적용하지 않는다 —
// 이 플러그인은 그 파일이 없으면 빌드 자체를 실패시키므로, 설정 완료 전에도
// make test/make dev가 계속 동작하도록 조건부로 켠다.
if (hasGoogleServicesJson) {
    apply(plugin = "com.google.gms.google-services")
    // debug 빌드타입은 스토어 릴리즈 앱과 병렬 설치하기 위해 `.debug` 접미사를 붙인다.
    // google-services.json에 `.debug` 클라이언트가 아직 등록되지 않은 환경에서도
    // debug 빌드가 막히지 않도록 processDebugGoogleServices만 건너뛴다
    // (playInternal/release는 접미사가 없어 그대로 google-services를 사용한다).
    if (debugGoogleServicesSkipped) {
        tasks.configureEach {
            if (name == "processDebugGoogleServices") {
                enabled = false
            }
        }
    }
}

// Google 공식 테스트 값(https://developers.google.com/admob/android/test-ads) — 항상 공개/커밋
// 가능하고, 실제 계정과 무관하다.
val testAdmobAppId = "ca-app-pub-3940256099942544~3347511713"
val testRewardedInterstitialAdUnitId = "ca-app-pub-3940256099942544/5354046379"
val testBannerAdUnitId = "ca-app-pub-3940256099942544/6300978111"

// 실제 AdMob 앱/광고단위 ID는 local.properties(gitignored, sdk.dir과 같은 파일)의 세 키로
// 주입한다 — 코드/버전관리에 하드코딩하지 않는다(PREMIUM_MODE.md Step 3 참고).
// 다만 이 값이 실제로 쓰이는 것은 release 빌드뿐이다(아래 buildTypes 참고) — 정식 출시 전
// (디버그/친구 배포 빌드)에는 이 값이 local.properties에 있어도 무시하고 항상 위 테스트 값만
// 쓴다. AdMob은 실제 광고 단위에 인위적인 트래픽(자기 클릭, 개발 중 반복 노출 등)이 쌓이면
// 계정을 정지시킬 수 있다는 정책이 있어(Google 공식 "Understanding account suspensions due to
// invalid traffic" 문서) "사람이 토글을 깜빡할 가능성"이 없는 빌드 타입 자체를 안전장치로 쓴다.
val localProperties = Properties().apply {
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        localPropertiesFile.inputStream().use { load(it) }
    }
}
// 동의 폼(UMP) 디버그 지오그래피(백로그 #89). ⚠️ **debug 빌드에만 적용된다**(아래 buildTypes).
// 한국에서는 이것 없이 폼을 눈으로 볼 방법이 없다. local.properties에 `consent.forceEeaDebug=true`.
val forceEeaConsentDebug: Boolean =
    localProperties.getProperty("consent.forceEeaDebug")?.toBoolean() ?: false

// ⚠️ **`DebugGeography`만으로는 아무 일도 일어나지 않는다 — 테스트 기기로 등록돼야 한다**
// (2026-09-06 실기에서 드러났다: 지오그래피를 EEA로 줬는데 `IABTCF_gdprApplies=0`이 찍혔다).
// 기기별 해시 ID는 앱을 한 번 띄운 뒤 logcat에 UMP가 직접 알려 준다:
//   `UserMessagingPlatform: Use new ConsentDebugSettings.Builder().addTestDeviceHashedId("…")`
// 그 값을 `local.properties`(gitignored)의 `consent.testDeviceHashedId`에 넣는다 — 기기마다
// 다르고 저장소에 커밋할 성질이 아니다.
val consentTestDeviceHashedId: String =
    localProperties.getProperty("consent.testDeviceHashedId").orEmpty()

val realAdmobAppId: String? = localProperties.getProperty("admob.appId")
val realRewardedInterstitialAdUnitId: String? = localProperties.getProperty("admob.rewardedInterstitialAdUnitId")
val realBannerAdUnitId: String? = localProperties.getProperty("admob.bannerAdUnitId")

// 프리미엄 영구 구매 상품 ID(PREMIUM_MODE.md Step 4) — local.properties(gitignored)의
// billing.premiumProductId 키로 주입한다. AdMob과 달리 빌드 타입별 테스트/실제 분기가 없다 —
// Play Billing은 "가짜 상품 ID"가 아니라 Play Console의 라이선스 테스터 계정으로 실제 상품에
// 대한 무과금 테스트를 지원하므로, 모든 빌드 타입이 항상 같은(실제) 상품 ID를 쓴다. 아직 Play
// Console에 상품을 등록하기 전에는 이 플레이스홀더로 폴백한다 — 존재하지 않는 ID라 Play가 상품을
// 못 찾는 형태로 안전하게 실패한다(등록 전 실수로 결제가 되는 상황은 원천적으로 생기지 않는다).
val premiumProductId: String =
    localProperties.getProperty("billing.premiumProductId") ?: "premium_lifetime_placeholder"

// 봇 캐릭터 개별 구매 상품 ID(백로그 #18, 5단계 관장 천원 4,900원) — 위 프리미엄 상품과 같은
// 방식으로 주입하고 같은 이유로 플레이스홀더 폴백을 둔다. **둘은 서로 다른 상품이다**:
// 프리미엄은 앱 전체를 켜고, 이쪽은 캐릭터 한 종의 소유권 + 그 캐릭터와 둘 때의 특전을 판다.
val botCharacterProductId: String =
    localProperties.getProperty("billing.botCharacterProductId") ?: "bot_character_placeholder"

// 개발용 원격 엔진 스파이크(`REMOTE_ENGINE_AND_LAYERING.md` Stage E-3) — local.properties(gitignored)의 debug.remoteEngineUrl 키로 맥북 등에서 띄운
// engine-lab/remote/run-katago-remote-analysis-server.py의 주소(예: http://192.168.0.10:8765/analyze)를
// 넣으면 debug 빌드가 그 서버로 분석을 위임한다. AdMob 키와 같은 이유로 friend/playInternal/
// release는 이 값을 절대 물려받지 않고 항상 빈 문자열(비활성)로 고정한다 — 지인 배포/출시
// 빌드가 실수로 개발자 개인 맥북 IP를 하드코딩한 채 나가는 사고를 원천적으로 막기 위함.
val debugRemoteEngineUrl: String? = localProperties.getProperty("debug.remoteEngineUrl")

// versionCode/versionName은 저장소 루트의 version.properties(커밋 대상 — local.properties와
// 달리 비밀값이 아니라 "지금까지 몇 번 릴리스했는지"를 나타내는 공유 상태다)에서 읽는다.
// `make release`/`make bundle-aab`/`make play-internal-aab`이 Gradle을 부르기 전에
// `scripts/bump-version.sh`로 이 파일을 먼저 갱신한다 — Play Console은 한 번 쓴 versionCode를
// 절대 재사용할 수 없어서(재시도 업로드마다 실제로 증가해야 함), 매 릴리스 빌드마다 자동으로
// 증가시키는 쪽이 사람이 수동으로 두 값을 맞춰 올리는 것보다 안전하다.
val versionProperties = Properties().apply {
    val versionPropertiesFile = rootProject.file("version.properties")
    if (versionPropertiesFile.exists()) {
        versionPropertiesFile.inputStream().use { load(it) }
    }
}
val appVersionCode: Int = versionProperties.getProperty("VERSION_CODE")?.toInt() ?: 1
val appVersionName: String = versionProperties.getProperty("VERSION_NAME") ?: "0.1.0"

android {
    namespace = "com.worksoc.goaicoach"
    compileSdk = 36
    // ⚠️ **NDK를 엔진과 같은 판으로 고정한다**(2026-11-06, 1.8.5 번들에서 발견) — 패키징 때 `.so`를 벗기는 strip 도구를 AGP가 이 NDK에서 꺼낸다.
    // 고정하지 않으면 AGP 기본값(8.13 → 27.0.12077973)을 찾는데, 그 판이 이 맥에서 2026-10-27에 사라져 **조용히 벗기지 못하고**
    // (`Unable to strip … missing strip tool` — 경고뿐) 디버그 정보째 실렸다: libkatago.so 74MB, AAB +12MB, 번들에 네이티브 심볼 없음.
    // 엔진도 이 판으로 빌드한다(`scripts/build-katago-android-spike.sh`의 `NDK_VERSION`) — 둘을 함께 바꾼다. r28로 올리지 말 것(그 스크립트의 ⚠️).
    ndkVersion = "27.1.12297006"

    // 두 모델을 번들 밖으로 빼는 PAD 에셋 팩(백로그 #245)
    assetPacks += setOf(":katago_model_pack", ":katago_human_pack")

    defaultConfig {
        // Firebase 콘솔에 등록된 패키지명(google-services.json의 android_client_info)과
        // 정확히 일치해야 한다 — namespace(Kotlin 패키지/R·BuildConfig 생성 위치)는
        // 이 값과 독립적이라 com.worksoc.goaicoach로 그대로 둔다.
        applicationId = "com.zenit9hub.ai.baduk"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // ⚠️ **동의 폼(UMP) 디버그 지오그래피 강제 — debug에서만 켠다**(백로그 #89).
        // `USE_TEST_ADS`를 재사용하지 않는 이유: 동의 필요 여부는 빌드타입이 아니라 **기기 IP**가
        // 정하는 별개의 축이고, `playInternal`은 `USE_TEST_ADS=true`이면서도 **실제 테스터에게
        // 배포되는** 빌드라 거기에 EEA를 강제하면 한국 테스터에게 폼이 뜬다.
        // ⚠️ **`BuildConfig.DEBUG`로 접지 말 것** — friend가 없어져(#114) 범위가 우연히 같아졌지만,
        // 이 플래그는 `local.properties`의 `consent.forceEeaDebug` **옵트인**을 함께 태운다
        // (사유 전문은 `AdsConsentManager`의 KDoc).
        buildConfigField("boolean", "FORCE_EEA_CONSENT_DEBUG", "false")
        buildConfigField("String", "CONSENT_TEST_DEVICE_HASHED_ID", "\"\"")

        val buildTime = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        buildConfigField("String", "BUILD_TIME", "\"$buildTime\"")
        buildConfigField("String", "PREMIUM_PRODUCT_ID", "\"$premiumProductId\"")
        buildConfigField("String", "BOT_CHARACTER_PRODUCT_ID", "\"$botCharacterProductId\"")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        // Play Console 업로드용 release keystore(~/.android/, 저장소 밖 — local.properties의
        // release.* 4개 키로 주입). 값이 없으면(키스토어 미생성 상태) storeFile을 세팅하지 않아
        // playInternal을 실제로 빌드하기 전까지는 make test/make dev에 영향이 없다.
        create("release") {
            val storeFilePath = localProperties.getProperty("release.storeFile")
            if (storeFilePath != null) {
                storeFile = file(storeFilePath)
                storePassword = localProperties.getProperty("release.storePassword")
                keyAlias = localProperties.getProperty("release.keyAlias")
                keyPassword = localProperties.getProperty("release.keyPassword")
            }
        }
    }

    buildTypes {
        getByName("debug") {
            // 스토어 출시 앱(com.zenit9hub.ai.baduk)과 같은 폰에 충돌 없이 병렬 설치할 수 있도록
            // debug 전용 패키지 접미사를 붙인다(src/debug/res의 (Test) 이름·흑백 아이콘과 짝).
            applicationIdSuffix = ".debug"
            // ⚠️ **동의 폼 디버그 지오그래피는 여기서만 켜진다**(백로그 #89).
            // 상속 사슬이 debug → playInternal이라 **거기서 다시 false로 못박는다** —
            // playInternal은 `USE_TEST_ADS=true`이면서도 **실제 테스터에게 배포되는** 빌드다.
            buildConfigField("boolean", "FORCE_EEA_CONSENT_DEBUG", forceEeaConsentDebug.toString())
            buildConfigField("String", "CONSENT_TEST_DEVICE_HASHED_ID", "\"$consentTestDeviceHashedId\"")
            // platform/AdUnitIds.kt가 이 플래그로 테스트/실제 ID를 고른다 — 디버그 빌드는 local.properties
            // 내용과 무관하게 항상 true.
            manifestPlaceholders["admobAppId"] = testAdmobAppId
            buildConfigField("boolean", "USE_TEST_ADS", "true")
            buildConfigField("String", "REWARDED_INTERSTITIAL_AD_UNIT_ID", "\"$testRewardedInterstitialAdUnitId\"")
            buildConfigField("String", "BANNER_AD_UNIT_ID", "\"$testBannerAdUnitId\"")
            buildConfigField("String", "REMOTE_ENGINE_URL", "\"${debugRemoteEngineUrl ?: ""}\"")
        }
        getByName("release") {
            // playInternal과 동일한 Play Console 업로드용 release keystore로 서명한다 — 이 줄이
            // 없으면 signingConfig가 지정되지 않아 bundleRelease/assembleRelease 결과물이
            // 조용히 서명되지 않은 채로 나온다(AGP는 release 빌드타입에 서명을 자동 적용하지
            // 않음). local.properties에 release.* 키가 없으면(키스토어 미생성) 서명 없이
            // 빌드되어 이 빌드도 실패한다 — playInternal과 같은 전제조건.
            signingConfig = signingConfigs.getByName("release")
            // Play Console App Bundle Explorer가 "앱 최적화/최적화 비율/난독화 비율/축소 비율/R8
            // 구성" 5개 항목을 전부 경고로 표시했던 원인 — release 빌드에서 R8이 아예 실행되지
            // 않고 있었다(minify/shrink 둘 다 AGP 기본값 false). ⚠️ `playInternal`은 debug에서
            // initWith하므로 이 설정이 전해지지 않는다 — 그쪽은 자기 블록에서 따로 켠다.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Play Console이 "App Bundle에 네이티브 코드가 있는데 디버그 기호가 없다"고 경고했던
            // 원인 — libkatago.so를 패키징 전에 strip해서 jniLibs에 넣고 있었다(지금은 unstripped
            // 원본을 두고 scripts/build-katago-android-spike.sh 참고). 이 설정을 켜면 AGP가
            // 패키징 시 자동으로 strip해서 넣으면서, 벗겨낸 심볼을 App Bundle에 동봉해 Play
            // Console이 업로드 시점에 자동으로 가져간다(매 릴리스 수동 업로드 불필요). FULL(전체
            // DWARF, 파일 큼) 대신 SYMBOL_TABLE(함수명 수준)을 택했다 — KataGo는 소스맵 없이
            // 사내에서만 보는 크래시 로그라 함수명 단위 심볼이면 충분하다.
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
                // ⚠️ **엔진은 arm64-v8a로만 빌드된다**(scripts/build-katago-android-spike.sh).
                // 이것이 없으면 번들이 armeabi-v7a/x86/x86_64 스플릿도 만드는데, 그 셋에는
                // `libkatago.so`가 없다 — 그 기기에 깔리면 **조용히 스텁 AI**로 떨어진다(#91 ⓐ).
                // 스플릿을 아예 만들지 않으면 Play가 그 기기를 걸러 준다: **설치되지 않는 편이
                // 가짜 AI로 두는 것보다 낫다.**
                // ⚠️ `defaultConfig`에 넣지 말 것 — debug에도 걸려 x86_64 에뮬레이터가 막힌다.
                abiFilters += "arm64-v8a"
            }
            // 실제 값이 없으면 테스트 값으로 폴백한다. ⚠️ **이제 이것은 정책이 아니라 자리 채우기다**
            // (백로그 #90, 2026-09-06). 구성 시점에는 `buildConfigField`가 무언가를 받아야 하므로
            // 폴백을 남기되, **출시 산출물이 실제로 만들어지는 것은 아래 `verifyReleaseAdmobKeys`가
            // 막는다.** 즉 키 없이 release를 구성할 수는 있어도 패키징할 수는 없다.
            //
            // 예전 근거는 *"출시용인데 테스트 광고가 나가는 건 눈에 바로 띄는 버그라 덜 위험하다"* 였다.
            // ⚠️ **AAB에서는 그 전제가 성립하지 않는다** — 번들은 빌드해서 그대로 올리지, 설치해서
            // 광고를 보지 않는다. 눈에 띌 사람이 아무도 없다.
            // ⚠️ `isNullOrBlank`인 이유: `admob.appId=` 처럼 **빈 값**이면 예전 `== null` 검사는
            // 통과해 `USE_TEST_ADS=false` + 빈 광고 단위 ID로 나갔다 — 폴백보다 나쁜 상태다.
            val useTestAds = realAdmobAppId.isNullOrBlank() ||
                realRewardedInterstitialAdUnitId.isNullOrBlank() ||
                realBannerAdUnitId.isNullOrBlank()
            manifestPlaceholders["admobAppId"] = realAdmobAppId ?: testAdmobAppId
            buildConfigField("boolean", "USE_TEST_ADS", useTestAds.toString())
            // 출시 빌드에는 어떤 경우에도 디버그 지오그래피가 없다(#89).
            buildConfigField("boolean", "FORCE_EEA_CONSENT_DEBUG", "false")
            buildConfigField("String", "CONSENT_TEST_DEVICE_HASHED_ID", "\"\"")
            buildConfigField(
                "String",
                "REWARDED_INTERSTITIAL_AD_UNIT_ID",
                "\"${realRewardedInterstitialAdUnitId ?: testRewardedInterstitialAdUnitId}\"",
            )
            buildConfigField("String", "BANNER_AD_UNIT_ID", "\"${realBannerAdUnitId ?: testBannerAdUnitId}\"")
            // 개발자 맥북 IP가 출시 빌드에 섞여 나갈 방법이 없도록 항상 비활성 고정.
            buildConfigField("String", "REMOTE_ENGINE_URL", "\"\"")
        }
        create("playInternal") {
            // Play Console 내부 테스트 트랙 전용(PREMIUM_MODE.md Step 4 후속) — debug와 같은
            // KataGo 엔진/에셋(release 전용 엔진 준비 불필요)을 쓰되, release keystore로 서명해
            // 업로드할 수 있게 한다.
            //
            // ⚠️ **예전에는 `initWith(getByName("friend"))` 였다**(2026-09-06 제거). 지인 배포
            // 채널(friend)이 마켓 오픈으로 역할을 다해 빌드타입을 걷어냈다. **값은 하나도 잃지
            // 않는다** — friend가 debug 위에 얹던 아홉 값을 이 블록이 이미 전부 다시 선언하고
            // 있었기 때문이다(아래 참고). 그것은 우연이 아니라, 이 파일이 *"initWith 복사를
            // 믿지 않는다"* 는 방침을 택한 결과다.
            initWith(getByName("debug"))
            // ⚠️ debug에서 initWith하면 applicationIdSuffix = ".debug"도 물려받는다 — Play Console은
            // 정확히 com.zenit9hub.ai.baduk만 받으므로 여기서 반드시 비운다.
            applicationIdSuffix = null
            matchingFallbacks += listOf("debug")
            signingConfig = signingConfigs.getByName("release")
            // debug에서 initWith하면 isDebuggable=true를 그대로 물려받는다. Play Console은
            // debuggable 빌드 업로드 시 게시 전 반드시 꺼야 한다고 경고하므로 여기서 되돌린다.
            isDebuggable = false
            // Play Console이 업로드마다 "이 App Bundle 유형과 연결된 난독화 파일이 없습니다"라고
            // 경고했던 원인 — playInternal이 debug에서 initWith하느라 R8이 아예 돌지
            // 않았다. release와 같은 설정을 여기에도 걸어 매핑 파일이 번들 안
            // (BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map)에 자동 동봉되게
            // 한다 — 콘솔에 따로 올릴 필요가 없다. dex도 같이 줄어든다.
            // ⚠️ 이 줄들이 "실기로 검증한 코드를 그대로 올린다"는 기존 전제를 깬다. 내부 테스트
            // 빌드는 이제 R8을 거친 별개의 산출물이므로, 검증도 이 빌드 타입으로 해야 한다.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // release와 동일한 이유(위 release 블록 주석 참고) — initWith가 ndk 설정까지 안정적으로
            // 복사해준다는 보장이 없어(buildConfigField와 같은 사정) 명시적으로 다시 선언한다.
            // playInternal이 실제로 Play Console에 업로드되는 채널이라 이쪽도 반드시 필요하다.
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
                // ⚠️ **엔진은 arm64-v8a로만 빌드된다**(scripts/build-katago-android-spike.sh).
                // 이것이 없으면 번들이 armeabi-v7a/x86/x86_64 스플릿도 만드는데, 그 셋에는
                // `libkatago.so`가 없다 — 그 기기에 깔리면 **조용히 스텁 AI**로 떨어진다(#91 ⓐ).
                // 스플릿을 아예 만들지 않으면 Play가 그 기기를 걸러 준다: **설치되지 않는 편이
                // 가짜 AI로 두는 것보다 낫다.**
                // ⚠️ `defaultConfig`에 넣지 말 것 — debug에도 걸려 x86_64 에뮬레이터가 막힌다.
                abiFilters += "arm64-v8a"
            }
            manifestPlaceholders["admobAppId"] = testAdmobAppId
            buildConfigField("boolean", "USE_TEST_ADS", "true")
            // ⚠️ debug에서 켠 동의 디버그 지오그래피가 상속으로 새지 않게 끊는다(#89).
            buildConfigField("boolean", "FORCE_EEA_CONSENT_DEBUG", "false")
            buildConfigField("String", "CONSENT_TEST_DEVICE_HASHED_ID", "\"\"")
            buildConfigField("String", "REWARDED_INTERSTITIAL_AD_UNIT_ID", "\"$testRewardedInterstitialAdUnitId\"")
            buildConfigField("String", "BANNER_AD_UNIT_ID", "\"$testBannerAdUnitId\"")
            buildConfigField("String", "REMOTE_ENGINE_URL", "\"\"")
        }
    }

    sourceSets {
        // ⚠️ **`src/friend/assets`라는 이름은 역사다 — 지금 이것은 "번들 기본 에셋"이다.**
        // friend 빌드타입은 2026-09-06에 없어졌지만 **이 디렉터리는 남는다.**
        // 두 대용량 모델(98MB/99MB)은 PAD 에셋 팩(백로그 #245)으로 분리되었고,
        // 여기에는 스토어에 올리는 AAB의 기본 설정(cfg 둘)이 있다.
        // ⚠️ **개명하지 않기로 했다**(2026-09-06). 이름이 내용을 배신하는 것은 맞지만 값이 안 맞는다:
        //   · 이 디렉터리는 `.gitignore`라 **git에 없다** — 옮겨도 git이 도와주지 않고 되돌릴 곳도 없다.
        //   · `Makefile`의 `FRIEND_ASSET_DIR` **이름 자체를 `BundledEngineAssetContractTest`가
        //     정규식으로 읽는다** — 개명하면 그 계약이 깨진다.
        //   · 파이썬 벤치마크 스크립트 6곳이 이 경로를 기본값으로 박고 있다.
        //   이름 하나 고치자고 네 표면을 동시에 흔드는 값은 없다. 대신 이 주석이 그 자리를 대신한다.
        // 바둑판 사진의 정답·원근 틀(백로그 #263) — 기기 계기 테스트가 단위 테스트와 **같은 파일**을 읽는다(사본을 두지 않는다).
        getByName("androidTest").resources.srcDir("src/test/resources")

        getByName("playInternal") {
            assets.srcDirs("src/friend/assets")
            jniLibs.srcDirs("src/debug/jniLibs")
        }
        getByName("release") {
            // 별도로 검증된 "release 전용" KataGo 엔진 바이너리를 새로 준비하지 않는다(사용자
            // 결정, 2026-08-09) — playInternal과 동일하게 이미 검증된 debug 엔진 .so와
            // 모델/설정 에셋을 그대로 재사용한다. 스토어에 올리는 AAB/APK가 설치 후 별도
            // adb push(seed-engine) 없이도 자체적으로 동작해야 하므로 앱마켓 배포에는 필수다.
            assets.srcDirs("src/friend/assets")
            jniLibs.srcDirs("src/debug/jniLibs")
        }
    }

    packaging {
        jniLibs {
            // ⚠️ **16KB 페이지 대응의 한 축이다 — 근거 없이 끄지 말 것**(백로그 #118, 2026-09-06에
            // 사유를 뒤늦게 적었다. 그전까지 이 줄에는 주석이 없어 "왜 켰는지" 아는 사람이 없었다).
            // `true`면 `.so`가 APK 안에 **압축된 채로** 들어가고 **설치 시 디스크로 풀린다**
            // (`android:extractNativeLibs="true"`). `false`면 APK 안에서 그대로 mmap하므로
            // **zip 정렬까지 16KB여야** 한다 — 즉 끄는 순간 요구 조건이 하나 늘어난다.
            // ⚠️ **이것만으로는 16KB 오류가 해결되지 않는다.** 811이 그 증거다 — 이 줄이 켜져 있는
            // 채로 반려됐다. **ELF 자체의 세그먼트 정렬**(`p_align=16384`)이 따로 필요하고,
            // 그건 엔진 빌드 스크립트의 `ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON`이 맡는다.
            // 두 축을 하나로 착각하지 말 것.
            useLegacyPackaging = true
        }
    }

    // Lint 개통 (refactor backlog #12). 그동안 `app-android`(272파일)는 릴리스 경로에서
    // `lintVital`(Fatal 등급)만 걸렸다 — 나머지 경고 등급은 아무도 안 보고 있었다.
    //
    // ⭐ **baseline의 뜻**: *"지금 있는 것은 통과, 새로 생기는 것만 차단."* `updateLintBaseline`로
    // 만든 시점의 84건(1 error + 74 warnings + 9 hints)을 전부 눈감아 주고, 그 이후 **새로
    // 생기는** 이슈만 걸린다 — 기존 부채를 한 번에 다 고치라고 요구하지 않으면서 회귀만 정확히
    // 잡는 형태라, 리팩토링 중 "그 사이에 뭔가 새로 어긋나지 않았는가"를 확인하기에 맞는
    // 강도다. baseline 파일의 항목 수(현재 84)가 **줄어야 할 부채 크기**다 — 늘리는 방향(새
    // 경고를 baseline에 추가)으로 쓰지 않는다.
    //
    // ⚠️ **`warningsAsErrors = false`가 뜻하는 실제 범위 — 실기로 확인했다.** `abortOnError`는
    // **Error 등급**에만 적용된다. baseline에 없는 새 **Warning**(예: `DefaultLocale`)을 일부러
    // 넣고 `lintDebug`를 돌려 보면 "Lint found 1 warning ... filtered by baseline"이라고만
    // 찍고 **BUILD SUCCESSFUL로 통과한다** — 새 경고는 이 설정으로 막히지 않는다. 반대로 새
    // **Error**(`NewApi` 위반)를 넣으면 즉시 `lintDebug`가 실패한다. 즉 이 게이트가 실제로
    // 잡는 것은 "baseline에 없는 새 Error"뿐이고, 새 Warning은 리뷰어의 눈에만 의존한다 —
    // `warningsAsErrors = true`로 바꾸면 막히지만, 그러면 84건 부채 중 Warning 등급 다수가
    // 당장 전부 걸려 이 커밋에서 baseline을 만든 의미(부채는 그대로 두고 회귀만 잡는다)가
    // 없어진다. 강도를 올릴지는 부채(현재 74 warnings)를 먼저 줄인 뒤 별도로 판단할 것.
    //
    // ⚠️ **`checkDependencies`는 켜지 않는다.** `:shared`는 이미 자기 `check`(라이브러리 모듈은
    // `check`가 `lint`에 물린다)로 스스로 lint를 돈다 — 여기서 의존성까지 내려가며 다시 훑으면
    // 같은 코드를 두 번 스캔하면서 리포트만 늘어난다.
    lint {
        baseline = file("lint-baseline.xml")
        abortOnError = true
        warningsAsErrors = false
    }
}

// KMP는 안드로이드 소스 자리의 기본값을 `src/androidMain` · `src/androidDebug` …로 바꾼다(백로그 #294). 이 앱의 매니페스트 · 리소스 ·
// 에셋 · 디버그 엔진 `.so`는 예전 자리(`src/main` · `src/debug`)에 그대로 둔다 — KMP 설정이 끝난 뒤(finalizeDsl)에 못박아야 덮어써지지 않는다.
// 확인: `scripts/android-fingerprint.sh`의 APK 파일 목록이 전환 앞뒤로 같아야 한다.
androidComponents {
    finalizeDsl { extension ->
        extension.sourceSets.getByName("main") {
            manifest.srcFile("src/main/AndroidManifest.xml")
            res.setSrcDirs(listOf("src/main/res"))
            assets.setSrcDirs(listOf("src/main/assets"))
            // 린트는 AGP의 소스 목록만 본다 — 공용 소스가 없으면 거기로 옮긴 타입을 못 풀어 `remember`가 Unit을 돌려준다고
            // 오탐한다(W2). 컴파일은 KMP가 이미 commonMain을 넣으므로 같은 파일이 두 번 들어가지 않는다(지문 동일로 확인).
            kotlin.srcDir("src/commonMain/kotlin")
        }
        extension.sourceSets.getByName("debug") {
            manifest.srcFile("src/debug/AndroidManifest.xml")
            res.setSrcDirs(listOf("src/debug/res"))
            jniLibs.setSrcDirs(listOf("src/debug/jniLibs"))
        }
    }
    // processDebugGoogleServices가 꺼진 로컬 debug 빌드에서는 R.string.default_web_client_id가
    // 생성되지 않아 GoogleCredentialManagerClient 컴파일이 깨진다. debug 변형에만 한정해
    // 플레이스홀더를 주입한다(playInternal은 debug에서 initWith하지만 변형 선택자가 달라 영향 없음).
    if (debugGoogleServicesSkipped) {
        onVariants(selector().withBuildType("debug")) { variant ->
            variant.resValues.put(
                variant.makeResValueKey("string", "default_web_client_id"),
                com.android.build.api.variant.ResValue(
                    value = "debug-placeholder-unconfigured",
                    comment = "Fallback when processDebugGoogleServices is skipped for .debug suffix",
                ),
            )
        }
    }
}

val enableIosTargets = providers.gradleProperty("enableIosTargets")
    .map(String::toBoolean)
    .getOrElse(false)

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    // iOS 앱(`app-ios/`)이 링크하는 프레임워크 — 화면은 commonMain(옮긴 것), iOS 입구는 iosMain(`com.worksoc.goaicoach.ios`).
    // ⚠️ 게이트는 `:shared`와 같다(`enableIosTargets` — 기본 꺼짐, 함정 75).
    if (enableIosTargets) {
        listOf(iosX64(), iosArm64(), iosSimulatorArm64()).forEach { target ->
            target.binaries.framework {
                // Xcode가 `import SharedUI`로 부르는 이름(백로그 #292). 정적 프레임워크라 앱에 따로 싣지 않는다.
                baseName = "SharedUI"
                isStatic = true
            }
        }
    }

    jvmToolchain(17)

    sourceSets {
        // 공용 원자값(`kotlin.concurrent.atomics`) — `:engine-android`와 같다.
        all { languageSettings.optIn("kotlin.concurrent.atomics.ExperimentalAtomicApi") }
        // 지금까지의 안드로이드 코드 — 자리를 옮기지 않는다(옮기는 것은 웨이브마다 commonMain으로, 같은 패키지).
        androidMain {
            kotlin.srcDir("src/main/java")
            // 돌 판정 신경망 가중치(`vision/stone-net.bin`, 백로그 #263) — 클래스패스 리소스로 읽는다.
            resources.srcDir("src/main/resources")
        }
        commonMain.dependencies {
            implementation(project(":shared"))
            implementation(project(":engine-android"))
            implementation(libs.compose.mp.runtime)
            implementation(libs.compose.mp.foundation)
            implementation(libs.compose.mp.ui)
            implementation(libs.compose.mp.material3)
            implementation(libs.jetbrains.lifecycle.runtime.compose)
            implementation(libs.compose.mp.material.icons.core)
            // 오픈소스 목록을 읽는 aboutlibraries-core는 멀티플랫폼이다 — 안드로이드는 이미 쓰던 같은 판이다.
            implementation(libs.aboutlibraries.core)
        }
        if (enableIosTargets) {
            iosMain.dependencies {
                implementation(libs.compose.mp.ui.backhandler)
            }
        }
        // 테스트는 예전 자리 그대로 안드로이드 JVM 단위 테스트 · 계기 테스트로 돈다 — commonMain의 internal도 본다.
        // 모듈 사이 테스트 코드 공유(리팩토링 백로그 #71). 사유와 대안 기각 근거는
        // `shared/build.gradle.kts`의 같은 배선에 모아 두었다 — 거기가 정본이다.
        // ⚠️ 이 모듈의 test·androidTest는 `:shared`의 commonTest를 **볼 수 없다.** 그래서
        //   `EngineSessionClient` 손 페이크가 세 벌로 복제돼 있었고(함정 70), 이 두 줄이 그것을 끝냈다.
        getByName("androidUnitTest") {
            kotlin.srcDir("src/test/java")
            kotlin.srcDir("../shared/src/commonTestSupport/kotlin")
            resources.srcDir("src/test/resources")
        }
        getByName("androidInstrumentedTest") {
            kotlin.srcDir("src/androidTest/java")
            kotlin.srcDir("../shared/src/commonTestSupport/kotlin")
        }
    }
}

// ── 오픈소스 라이선스 목록(백로그 #195) ─────────────────────────────────────────
// 플러그인이 변형(variant)마다 **그 변형이 실제로 싣는** 의존성을 모아 `R.raw.aboutlibraries`를
// 만든다(`.android` 플러그인이 병합 리소스에 직접 넣으므로 저장소에 JSON을 두지 않는다).
// ⚠️ **KataGo 엔진·신경망과 엔진 안에 컴파일된 C++ 부품은 플러그인이 못 찾는다** — Gradle 의존성이
// 아니라 `.so`·에셋이다. 그래서 `config/aboutlibraries/`에 손으로 적어 합친다. 원문은 **원본 그대로**
// 옮겼다(지어낸 문구가 아니다, 2026-09-30): KataGo 코드 = v1.16.4 태그의 `LICENSE`(엔진 빌드가 받는 그
// 판, scripts/build-katago-android-spike.sh) · 신경망 = katagotraining.org/network_license/의
// "KataGo Neural Network License" 블록 · Eigen = eigen-3.4.0 `COPYING.MPL2` · tclap·ghc filesystem·
// nlohmann/json·sha2 = KataGo v1.16.4 `cpp/external`·`cpp/core/sha2.cpp`의 라이선스 원문.
// ⚠️ **OpenCV도 같다(백로그 #263, 2026-10-15)** — 플러그인은 `org.opencv:opencv`(Apache-2.0) 한 줄만 안다.
// `libopencv_java4.so` 안의 부품은 **바이너리의 빌드 정보**(`strings`의 "3rdparty dependencies"·"build"·"builtin")
// 그대로 골랐다(추측 아님): libjpeg-turbo·libpng·libtiff·libwebp·openjpeg·openexr·protobuf·ittnotify·cpufeatures =
// OpenCV 4.14.0 태그 `3rdparty/<부품>`의 라이선스 파일(libjpeg-turbo는 LICENSE 문서 + `README.ijg`, ittnotify는 BSD 쪽,
// cpufeatures는 `LICENSE`에 더해 `cpu-features.c` 머리말) · carotene = `hal/carotene`의 소스 머리말(`functions.hpp`,
// FAST는 `src/fast.cpp`) · FlatBuffers = `3rdparty/flatbuffers/LICENSE.txt` · 빌드가 내려받는 oneTBB v2022.1.0·
// KleidiCV 26.03·ADE v0.1.2e = 각 저장소 그 태그의 LICENSE(OpenCV cmake의 다운로드 MD5와 일치 확인). FlatBuffers·
// oneTBB·KleidiCV·ADE는 저작권 줄 없는 일반 Apache-2.0 원문이라 `Apache-2.0.json`을 함께 쓴다. zlib은 시스템
// `libz.so`라 넣지 않았다. AAR이 함께 싣는 `libc++_shared.so`(KataGo `.so`에도 정적 링크) = 그 `.so`를 만든 NDK
// 툴체인의 llvm-project 커밋 d8003a45의 `libcxx/LICENSE.TXT`·`libcxxabi/LICENSE.TXT`.
aboutLibraries {
    // 빌드가 네트워크에 기대지 않게 한다. ⚠️ 오프라인이면 플러그인이 SPDX 본문(Apache-2.0·MIT·BSD-3-Clause)을
    // 못 받아 **이름만 남는다** — 그래서 셋의 원문을 `config/aboutlibraries/licenses/`에 한 번 받아 두었다
    // (플러그인이 온라인으로 받은 SPDX 본문 그대로). Google SDK 약관(ASDKL 등)은 원문이 없고 주소로 보낸다.
    offlineMode = true
    collect {
        configPath = file("config/aboutlibraries")
    }
    // KMP 전환(백로그 #294 W0)이 끌어온 JetBrains Compose Multiplatform · lifecycle 모듈은 안드로이드에서 **코드 없는 안내 모듈**이다
    // (Gradle이 같은 이름의 androidx 라이브러리로 풀고, 그 androidx 쪽은 이미 목록에 있다). 그래서 안드로이드 목록에서는 뺀다 —
    // 빼지 않으면 같은 라이브러리가 두 이름으로 24줄 는다. iOS에서는 진짜 코드라 iOS 목록이 따로 싣는다.
    library {
        exclusionPatterns.add(Regex("""org\.jetbrains\.(compose|androidx)\..*""").toPattern())
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":engine-android"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    // ProcessLifecycleOwner — 앱 전역 foreground 복귀(cold start 포함) 감지용.
    // Compose BOM이 이 버전을 이미 constraint로 맞춰주므로 별도 충돌 없음.
    implementation(libs.androidx.lifecycle.process)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    // firebase-analytics는 의도적으로 뺐다 — logEvent() 등 실제 사용처가 코드에 전혀 없어
    // SDK만 자동 수집을 계속하는 상태였다(2026-08-09 grep으로 확인). 안 쓰는 수집 SDK는
    // 끄는 옵션을 만들기보다 아예 빼는 쪽이 확실하다 — 나중에 실제로 이벤트를 남기고 싶어지면
    // 이 줄을 되살리고 로그인 지점을 만들면 된다.

    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.google.id)

    implementation(libs.play.services.ads)
    // 콜백 기반 Billing API를 suspendCancellableCoroutine으로 직접 감싼다(AndroidAuthClient/
    // AndroidRewardedInterstitialAdClient와 동일한 기존 패턴) — billing-ktx의 suspend 확장 함수는
    // 쓰지 않으므로 별도로 추가하지 않는다.
    implementation(libs.play.billing)
    // Play In-App Update(백로그 #53) — 설정 화면이 "새 버전이 있는가"를 묻는 데만 쓴다.
    // ⚠️ **app-update-ktx/asset-delivery-ktx는 일부러 넣지 않았다.** 이 저장소는 콜백 API를
    // suspendCancellableCoroutine으로 직접 감싸는 쪽으로 통일돼 있다(billing·AdMob·Auth·AssetDelivery 넷 다) —
    // 여기만 -ktx를 쓰면 같은 일을 두 방식으로 하게 된다.
    implementation(libs.play.app.update)
    // Play In-App Review — 대국 완료 후 긍정적 시점에 스토어 평가를 요청한다(-ktx 없이 suspendCancellableCoroutine 통일).
    implementation(libs.play.review)
    // Play Asset Delivery(백로그 #245) — 모델 팩 다운로드(on-demand) 및 위치 조회.
    implementation(libs.play.asset.delivery)

    // CameraX (백로그 #179 - 카메라 바둑판 인식)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.exifinterface)
    implementation(libs.guava)
    // OpenCV(백로그 #263) — 바둑판 사진 인식의 영상 처리(판 외곽 찾기 · 실시간 미리보기). Apache 2.0.
    // arm64 `.so` 24.7MB + libc++_shared 1.3MB(압축 약 10MB) — 사용자 2026-10-13: ".so 용량은 이제 부담이 덜하다".
    implementation(libs.opencv)

    // 오픈소스 라이선스 화면(백로그 #195) — 생성된 JSON을 읽는 파서만. 화면은 우리 디자인 토큰으로 직접 그린다.
    implementation(libs.aboutlibraries.core)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}

// ─────────────────────────────────────────────────────────────────────────────
// 출시 산출물에 실제 AdMob 키가 들어갔는지 못박는다 (백로그 #90)
//
// **왜 필요한가.** `local.properties`는 gitignore 대상이라 기계마다 없을 수 있다. 그런데 release
// 블록은 키가 없으면 **조용히 구글 테스트 광고 ID로 폴백**한다 — 기계를 바꾸거나 새로 클론한
// 상태에서 `make bundle-aab`을 돌리면 **서명된 정식 AAB가 테스트 광고를 달고 스토어로 나간다**
// (수익 0 + AdMob 정책 문제). AAB는 설치해서 광고를 보지 않으므로 아무도 알아채지 못한다.
// 유일한 신호였던 개발자 행의 `REAL ADS` 문자열(`DeveloperTestSection.kt`)은 ⚠️ #99 이후
// **3시간마다 꺼져서** 다시 10탭해야 보인다 — 사람이 지키는 안전장치로는 더 약해졌다.
//
// ⚠️ **`getByName("release") { … }` 안에서 `error()`를 던지지 말 것.** 빌드타입 블록은 **어느
// Gradle 태스크를 돌려도 구성 시점에 평가되므로**, 키가 없는 기계에서 `testDebugUnitTest`조차
// 못 돌게 된다 — 정확히 이 검사가 보호하려던 "새로 클론한 기계"가 먼저 막힌다. 그래서 검사를
// **태스크로 만들어 패키징 태스크에 매단다**: 구성은 통과하고, 산출물을 만들 때 실행되며 실패한다.
//
// ⚠️ **`assembleRelease`/`bundleRelease`에 `doFirst`로 붙이지 말 것.** 그 둘은 수명주기 태스크라
// 실제 패키징이 **끝난 뒤에** 실행된다 — 실패해도 APK/AAB는 이미 디스크에 남는다. 산출물을 진짜
// 만드는 `packageRelease`(APK)·`packageReleaseBundle`(AAB)에 매달아야 한다.
val realAdmobKeys = mapOf(
    "admob.appId" to realAdmobAppId,
    "admob.rewardedInterstitialAdUnitId" to realRewardedInterstitialAdUnitId,
    "admob.bannerAdUnitId" to realBannerAdUnitId,
)
val googleSampleAdIds = setOf(testAdmobAppId, testRewardedInterstitialAdUnitId, testBannerAdUnitId)

val verifyReleaseAdmobKeys = tasks.register("verifyReleaseAdmobKeys") {
    group = "verification"
    description = "release 산출물이 실제 AdMob 키로 빌드되는지 확인한다 (백로그 #90)."
    doLast {
        val problems = realAdmobKeys.mapNotNull { (key, value) ->
            when {
                value.isNullOrBlank() -> "$key — local.properties에 없거나 값이 비어 있다"
                // ⚠️ 구글 샘플 ID를 실제 키 자리에 붙여 넣으면 폴백보다 **나쁘다** —
                // `USE_TEST_ADS`가 false가 되어 개발자 행조차 "REAL ADS"라고 거짓말한다.
                value in googleSampleAdIds -> "$key — 구글 샘플 광고 ID다(실제 키가 아니다)"
                !value.startsWith("ca-app-pub-") -> "$key — `ca-app-pub-`로 시작하지 않는다: $value"
                else -> null
            }
        }
        if (problems.isNotEmpty()) {
            error(
                buildString {
                    appendLine("출시 산출물을 만들 수 없다 — 실제 AdMob 키가 준비되지 않았다(백로그 #90).")
                    problems.forEach { appendLine("  · $it") }
                    appendLine()
                    appendLine("local.properties(gitignored)에 세 키를 넣고 다시 시도할 것:")
                    appendLine("  admob.appId=ca-app-pub-…~…")
                    appendLine("  admob.rewardedInterstitialAdUnitId=ca-app-pub-…/…")
                    appendLine("  admob.bannerAdUnitId=ca-app-pub-…/…")
                    appendLine()
                    append("테스트 광고로 배포하려면 release가 아니라 playInternal 빌드를 쓸 것 ")
                    append("— 그 둘은 USE_TEST_ADS를 하드코딩한다.")
                },
            )
        }
    }
}

// ⚠️ playInternal/debug는 여기 걸리지 않는다 — 그 둘은 폴백을 쓰는 것이 아니라
// `USE_TEST_ADS="true"`를 **하드코딩**해서 실제 키를 아예 참조하지 않는다. 손대지 말 것.
tasks.matching { it.name == "packageRelease" || it.name == "packageReleaseBundle" }
    .configureEach { dependsOn(verifyReleaseAdmobKeys) }

// ── 아키텍처 계약 테스트가 소스 트리를 읽는다는 사실을 Gradle에 알려준다 ────────────────────
// `LayeringContractTest`/`TestAnnotationContractTest`는 컴파일러가 못 보는 규칙(계층 방향,
// 호출 순서, 파일 분할)을 지키려고 소스 파일을 **실행 중에 문자열로** 읽는다. 그래서 두 가지를
// 못박아야 한다.
//
// ⓐ **어느 저장소를 읽을 것인가.** 이 저장소는 워크트리를 여러 개 두고 세션이 나눠 쓴다.
//    테스트 쪽 `File(".")` 상향 탐색은 *실행 디렉터리가 속한* 트리를 찾으므로, 어디서 Gradle을
//    띄웠느냐에 따라 **다른 트리를 검사할 수 있다.** rootDir을 주입해 그 미끄러짐을 없앤다.
//    (절대 경로라 원격 빌드 캐시로 옮겨 쓸 수 없는 입력이 되지만, 이 저장소는 로컬 빌드만 쓴다.)
//
// ⓑ **무엇이 바뀌면 다시 돌 것인가.** 스캔 대상은 컴파일 입력이 아니다 — 주석만 바꾸거나
//    :shared 소스만 바꾼 빌드에서는 `:app-android:testDebugUnitTest`가 통째로 UP-TO-DATE로
//    건너뛰어져 **이 그물들이 함께 쉰다**(TestAnnotationContractTest의 KDoc이 경고하던 사각지대).
//    스캔 트리를 입력으로 선언해 그 구멍을 막는다.
//
// ⚠️ 스캔 트리는 **아래 한 목록**이다(refactor backlog #49). KMP 모듈은 `src`를 통째로 넣는다 — 소스셋을
//    하나씩 적던 동안 androidMain·iosMain이 빠져 있었고(#103), 모듈을 늘릴 때마다 소스셋 넷을 또 적어야 했다.
//    `RepoPaths`가 훑는 commonMain·androidMain·iosMain과 `TestAnnotationContractTest`가 훑는 commonTest(와
//    모듈 사이 픽스처 트리)가 모두 이 `src` 아래다. 모듈을 떼어 내면 **여기 한 줄**을 더한다.
//    목록의 폴더는 실재해야 한다 — 없는 폴더의 fileTree는 조용히 비어 입력에서 빠지기 때문이다.
val architectureContractScannedTrees = listOf(
    "app-android/src",
    "engine-android/src",
    "core/domain/src",
    "core/enginecontract/src",
    "shared/src",
).map { path -> rootDir.resolve(path).also { dir -> check(dir.isDirectory) { "아키텍처 계약 스캔 트리가 없다: $dir" } } }

tasks.withType<Test>().configureEach {
    systemProperty("repo.root", rootDir.absolutePath)
    // 신경망 돌 판정의 학습 데이터 내보내기(StonePatchExportTest, 백로그 #263) — 판 174벌을 다시 읽어 수십 MB를 쓰므로 `make test`에서는 돌지 않고,
    // `-PexportStonePatches`를 줄 때만 돈다(engine-lab/vision/README.md 「신경망 돌 판정」).
    systemProperty("exportStonePatches", project.hasProperty("exportStonePatches"))
    // 「기보 보기」 형세를 미리 계산할 국면 대본 내보내기(GameRecordPositionExportTest, 백로그 #269) — `-PexportGameRecordPositions`를 줄 때만.
    systemProperty("exportGameRecordPositions", project.hasProperty("exportGameRecordPositions"))
    // 「중·고급 사활」 문제 후보 만들기(LifeAndDeathCandidateExportTest, 백로그 #277) — 풀이기로 수만 개를 걸러 몇 분이 걸리므로 `-PexportLifeAndDeathCandidates`를 줄 때만.
    systemProperty("exportLifeAndDeathCandidates", project.hasProperty("exportLifeAndDeathCandidates"))
    // 폰에서 읽기에 큰 사활 문제의 판정 표를 맥에서 다시 쓴다(LifeAndDeathAnswerTableExportTest, 백로그 #277) — `-PexportLifeAndDeathAnswerTables`를 줄 때만.
    systemProperty("exportLifeAndDeathAnswerTables", project.hasProperty("exportLifeAndDeathAnswerTables"))
    // 고전 사활 후보를 풀이기로 증명해 내보낸다(LifeAndDeathClassicExportTest, 백로그 #277) — 실험실 E12의 결과를 읽는다. `-PexportLifeAndDeathClassics`를 줄 때만.
    systemProperty("exportLifeAndDeathClassics", project.hasProperty("exportLifeAndDeathClassics"))
    // 19줄 판 고전은 풀이기의 기억(국면 열쇠)이 커서 기본 힙(512MB)으로는 상한 몇십만 국면에서 GC에 묶인다 — 그때만 넓힌다.
    if (project.hasProperty("exportLifeAndDeathClassics")) maxHeapSize = "6g"
    systemProperty("lifeAndDeathClassicNodeLimit", project.findProperty("lifeAndDeathClassicNodeLimit")?.toString() ?: "")
    inputs.files(architectureContractScannedTrees.map { dir -> fileTree(dir) })
        .withPropertyName("architectureContractScannedSources")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // 번들 기보 골든(GameReplayCoordinateGoldenTest, refactor backlog #36)이 이 에셋을 **실행 중에** 읽는다.
    // 단위 테스트 클래스패스에 에셋이 없으므로 선언하지 않으면 에셋만 바뀐 빌드에서 테스트가 UP-TO-DATE로 건너뛰어진다.
    inputs.dir(rootDir.resolve("app-android/src/main/assets/reference_games"))
        .withPropertyName("bundledReferenceGames")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // 셸 상태 원장(refactor backlog #46)을 테스트가 실행 중에 읽는다 — 스캔 트리 밖의 설정 파일이라
    // 선언하지 않으면 원장만 고친 빌드가 UP-TO-DATE로 건너뛰어진다(#103의 교훈). optional()을 붙이지 말 것 —
    // 파일이 없으면 입력 검증에서 터져야 한다.
    inputs.file(rootDir.resolve("app-android/architecture-budgets.json"))
        .withPropertyName("architectureBudgets")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // 도메인 모듈 빌드 스크립트(refactor backlog #49) — `DomainModuleBuildScriptContractTest`가 "본 소스셋 의존 0"을
    // 실행 중에 읽는다. 스캔 트리(`core/domain/src`) 밖이라 선언하지 않으면 의존 한 줄만 더한 빌드가 UP-TO-DATE로 건너뛰어진다.
    inputs.file(rootDir.resolve("core/domain/build.gradle.kts"))
        .withPropertyName("coreDomainBuildScript")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // 계층 문서(2026-10-17) — `LayerDocContractTest`가 `docs/architecture/LAYER_*.md`의 「계층 배정」 블록을 실행 중에
    // 읽어 `ContractSymbols`의 계층 목록과 대조한다. 스캔 트리 밖이라 선언하지 않으면 문서만 고친 빌드가 UP-TO-DATE로 건너뛰어진다.
    inputs.dir(rootDir.resolve("docs/architecture"))
        .withPropertyName("architectureLayerDocs")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

// import 순서 게이트(refactor backlog #72). 어떤 ktlint 규칙이 도는지는 루트 .editorconfig가 정한다 —
// 지금은 import-ordering 하나뿐이다. 위반은 `./gradlew spotlessApply`로 고친다(격리 워크트리에서만).
// ⚠️ target을 모듈의 src 밖(루트 "**" 등)으로 넓히지 말 것 — .claude/worktrees 아래 남의 워크트리 .kt까지 쓸어 담는다.
spotless {
    kotlin {
        target("src/**/*.kt")
        ktlint(libs.versions.ktlint.get())
    }
}
