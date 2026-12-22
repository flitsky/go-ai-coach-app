package com.worksoc.goaicoach.architecture

import java.io.File

/**
 * 아키텍처 계약 테스트가 소스를 **문자열로 읽을 때 쓰는 경로 사전**.
 *
 * ## 왜 한 곳으로 모으는가
 * 계약 테스트는 컴파일러가 못 보는 규칙(계층 방향, 호출 순서, 파일 분할)을 지키려고 소스 트리를
 * 직접 훑는다. 그래서 **파일이 옮겨지면 테스트가 같이 옮겨져야 한다.** 경로 문자열이 테스트마다
 * 흩어져 있으면 그 이사가 누락되고, 누락은 두 가지 모습으로 나타난다.
 *  - 디렉터리 스캔은 **조용히 빈 목록**이 되어 무조건 통과한다(260816에 실제로 넷이 이렇게 죽었다).
 *  - 단일 파일 읽기는 `FileNotFoundException`으로 터져 *"경계가 깨졌다"* 가 아니라 *"파일이 없다"* 로 보인다.
 *
 * 그래서 경로는 여기 한 곳에만 둔다. 파일이 이사하면 **이 파일만 고친다.**
 *
 * ## 왜 `internal`을 그대로 두는가(refactor backlog #30, 260923)
 * `ui`/`engine`/최상위(`com.worksoc.goaicoach`) 패키지의 계약 테스트 22개를 여기로 흡수하며
 * "다른 패키지가 `internal object`를 쓸 수 있는가"를 실측했다. **된다** — Kotlin의 `internal`은
 * *패키지*가 아니라 *모듈*(여기서는 `:app-android`의 `test` 소스셋 하나, 한 번의
 * `compileDebugUnitTestKotlin` 호출) 스코프다. `--rerun-tasks`로 전체 재컴파일해
 * `com.worksoc.goaicoach`/`com.worksoc.goaicoach.ui`/`com.worksoc.goaicoach.engine` 세 패키지의
 * 호출부가 전부 그대로 컴파일되는 것으로 확인했다. 그래서 패키지 이동도, 가시성을 넓히는 것도
 * 하지 않는다 — 이미 열려 있었다.
 *
 * ## 왜 클래스 안이 아니라 별도 파일인가
 * `LayeringContractTest`와 `TestAnnotationContractTest`가 각자 [repoRoot]를 **두 벌로** 선언하고
 * 있었다. 둘 중 하나만 고치면 워크트리 판정이 테스트마다 달라져 더 나쁜 상태가 된다.
 * 테스트 클래스 안에 두면 다른 클래스가 쓰려고 그 테스트 클래스를 인스턴스화해야 하므로,
 * 소유자 없는 `object`로 빼서 **둘이 같은 한 벌을 쓰게** 한다.
 */
internal object RepoPaths {

    /**
     * app-android의 소스셋 패키지 루트 — KMP 모듈이다(백로그 #294, iOS 이식 X안). 지금까지의 코드는 `src/main/java`(androidMain)에 있고,
     * 웨이브마다 옮겨도 되는 파일이 **같은 패키지 그대로** `src/commonMain/kotlin`으로 간다(git mv). iOS 입구는 `src/iosMain/kotlin`.
     * 파일 하나는 [appAndroid]가 셋 중에서 찾고, 디렉터리를 훑는 계약은 [appAndroidDirs] · [uiRoots]로 **있는 것 전부**를 본다 —
     * 한 폴더만 훑으면 파일이 옮겨 가는 순간 그 검사는 아무것도 안 보고 초록이 된다(헛도는 검사).
     */
    private val APP_ANDROID_SOURCE_SETS = listOf("main/java", "commonMain/kotlin", "iosMain/kotlin")
        .map { sourceSet -> "app-android/src/$sourceSet/com/worksoc/goaicoach" }
    private val APP_ANDROID = APP_ANDROID_SOURCE_SETS.first()
    private const val SHARED_COMMON_SOURCE_SET = "shared/src/commonMain"
    private const val SHARED_COMMON = "$SHARED_COMMON_SOURCE_SET/kotlin/com/worksoc/goaicoach"
    /**
     * :engine-android의 소스셋 루트 — KMP 모듈이다(백로그 #293). 파일은 소스셋 사이를 옮겨 다닐 수 있으므로(공용으로 옮기기 ·
     * 플랫폼으로 되돌리기) 파일 하나는 [engineAndroid]가 **이름으로** 셋 중에서 찾는다.
     */
    private val ENGINE_ANDROID_SOURCE_SETS = listOf("commonMain", "androidMain", "iosMain")
        .map { sourceSet -> "engine-android/src/$sourceSet/kotlin/com/worksoc/goaicoach/engine/android" }

    /**
     * KMP 모듈의 commonMain **코틀린 소스 루트** 전부(refactor backlog #49). `:shared`에서 하위 패키지를
     * 별도 모듈로 떼어 내면 **여기 한 줄**을 더한다 — 패키지 사이클 래칫·계층 배정·JVM 전용 API 금지가
     * 모두 이 목록 하나를 본다. 목록의 루트는 **전부 실재해야 한다**([strictRoots]).
     */
    private val KMP_COMMON_MAIN_KOTLIN = listOf(
        "core/domain/src/commonMain/kotlin",
        "core/enginecontract/src/commonMain/kotlin",
        "$SHARED_COMMON_SOURCE_SET/kotlin",
    )

    /**
     * KMP 모듈의 공용 **테스트** 소스 루트 전부 — `@Test` 누락 그물([TestAnnotationContractTest])이 본다.
     * 모듈 사이에 나눠 쓰는 픽스처 트리도 여기 둔다(옮겨 오기 전엔 commonTest 안이라 이미 훑이던 파일이다).
     */
    private val KMP_COMMON_TEST = listOf(
        "core/domain/src/commonTest",
        "core/domain/src/commonTestFixtures",
        "core/enginecontract/src/commonTest",
        "shared/src/commonTest",
    )

    /**
     * 저장소 루트.
     *
     * ⚠️ **`File(".")` 상향 탐색만으로는 부족하다** — 이 저장소는 워크트리를 여러 개 두고 세션이
     * 나눠 쓴다. 상향 탐색은 *실행 디렉터리가 속한* 트리를 찾으므로, 어디서 Gradle을 띄웠느냐에
     * 따라 **검사 대상이 다른 트리로 미끄러질 수 있다.** 그래서 Gradle이
     * `-Drepo.root=<rootDir>`로 못박아 주입한 값을 먼저 쓰고(app-android/build.gradle.kts의
     * `tasks.withType<Test>` 참고), 그 값이 없을 때만 예전 탐색으로 폴백한다(IDE에서 테스트
     * 하나만 돌리는 경우 등).
     */
    val root: File by lazy { locateRoot() }

    /**
     * 프로덕션 코틀린 소스가 사는 **소스셋 루트 전부**(refactor backlog #68).
     *
     * 위의 헬퍼들이 `com/worksoc/goaicoach` **패키지 루트**를 주는 것과 달리, 여기서는 소스셋
     * 자체를 준다 — [SourceSymbolIndex]가 파일의 `package` 선언을 읽어 색인하므로 디렉터리
     * 구조가 패키지와 어긋나도 상관없게 하려는 것이다. 모듈이 늘면 **여기 한 줄**을 더한다.
     *
     * ⚠️ 하나도 못 찾으면 색인이 통째로 비어 "심볼이 없다"가 아니라 "아무것도 안 봤다"가 된다.
     * 그 조용한 사망이 이 백로그 항목이 막으려는 것 자체이므로, 비면 그 자리에서 터뜨린다.
     *
     * ⚠️ **하나라도 없으면 터뜨린다**(refactor backlog #49). 전에는 `filter { exists }`로 없는 루트를
     * 조용히 뺐다 — app-android가 남아 있는 한 목록이 비지 않으므로, 모듈을 옮겨 루트 하나가 사라져도
     * 그 모듈만 색인에서 빠진 채 초록이었다.
     */
    val productionSourceRoots: List<File>
        get() = strictRoots(
            "프로덕션 소스 루트",
            listOf("app-android/src/main") +
                KMP_COMMON_MAIN_KOTLIN.map { it.removeSuffix("/kotlin") } +
                listOf(
                    "shared/src/androidMain",
                    "shared/src/iosMain",
                    "engine-android/src/commonMain",
                    "engine-android/src/androidMain",
                    "engine-android/src/iosMain",
                    "app-android/src/iosMain",
                ) +
                // app-android의 commonMain은 첫 웨이브가 파일을 옮겨 올 때 생긴다(백로그 #294) — 생긴 뒤에는 늘 있어야 한다.
                listOfNotNull("app-android/src/commonMain".takeIf { root.resolve(it).isDirectory }),
        )

    /**
     * KMP 모듈 commonMain의 **코틀린 소스 루트** 전부(`.../commonMain/kotlin`) — [shared]와 달리 패키지
     * 루트가 아니다. 패키지 사이클 래칫(refactor backlog #33)이 이 아래 `.kt` 전부를 **한 그래프로** 훑어
     * 파일의 `package` 선언으로 노드를 만든다. 사이클은 commonMain 안에서만 생길 수 있다 — app-android는
     * Gradle상 :shared가 역참조할 수 없고, androidMain·iosMain에는 application 패키지 import가 없다.
     *
     * ⚠️ 루트 하나만 보면 안 된다(refactor backlog #49) — 패키지를 다른 모듈로 떼어 내는 순간 그 패키지가
     * 그래프에서 사라져, 그 패키지를 지나는 사이클도 함께 안 보인다.
     */
    val kmpCommonMainKotlinRoots: List<File>
        get() = strictRoots("KMP commonMain 코틀린 루트", KMP_COMMON_MAIN_KOTLIN)

    /**
     * iOS로도 컴파일되는 commonMain 코틀린 루트 **전부** — [kmpCommonMainKotlinRoots]에 엔진 어댑터 모듈의 commonMain을 더한 것
     * (백로그 #293 — 안드로이드 · iOS가 함께 쓰는 엔진 코드). 「import 없이 새는 JVM 전용 API」 금지가 본다.
     * 엔진 패키지는 [kmpCommonMainKotlinRoots]에 넣지 않는다 — 한 패키지에 1계층(프로세스 띄우기)과 2계층(어댑터)이 함께 있어
     * 계층 목록 밖으로 둔 자리다(`LAYER_2_MIDDLEWARE_BRIDGE.md` 「계층 배정」 — 「지금 위치」가 정본).
     */
    val iosCompiledCommonMainKotlinRoots: List<File>
        get() = kmpCommonMainKotlinRoots +
            strictRoots("엔진 commonMain 코틀린 루트", listOf("engine-android/src/commonMain/kotlin")) +
            // 앱 화면의 공용 부분(백로그 #294) — 첫 웨이브가 파일을 옮겨 오면 생긴다. 계층 목록은 7계층(UI_LAYERS)이 따로 맡는다.
            listOfNotNull(root.resolve("app-android/src/commonMain/kotlin").takeIf { it.isDirectory })

    /** KMP 모듈의 공용 테스트 소스 루트 전부([KMP_COMMON_TEST]). 하나라도 없으면 터뜨린다. */
    val kmpCommonTestRoots: List<File>
        get() = strictRoots("KMP 공용 테스트 루트", KMP_COMMON_TEST)

    /**
     * 셸 조립 파일 `GoCoachApp.kt` — `ui/` 아래 어느 하위 패키지에 있든 [uiFile]이 이름으로 찾는다.
     * 이름이 바뀌면 **여기 한 줄**만 고치면 된다.
     */
    val goCoachApp: File get() = uiFile("GoCoachApp.kt")

    /** 셸 상태 원장(#46). ⚠️ 옮기면 app-android/build.gradle.kts의 architectureBudgets 입력도 옮길 것(#103). */
    val architectureBudgets: File get() = root.resolve("app-android/architecture-budgets.json")

    /**
     * 계층 문서 폴더 — `LayerDocContractTest`가 계층 파일의 「계층 배정」 블록을 읽는다.
     * ⚠️ 옮기면 app-android/build.gradle.kts의 architectureLayerDocs 입력도 옮길 것(#103과 같은 이유).
     */
    val architectureDocs: File get() = root.resolve("docs/architecture")

    /**
     * 도메인 커널 모듈의 빌드 스크립트 — `DomainModuleBuildScriptContractTest`가 "본 소스셋 의존 0"을 읽는다
     * (refactor backlog #49). ⚠️ 옮기면 app-android/build.gradle.kts의 coreDomainBuildScript 입력도 옮길 것.
     */
    val coreDomainBuildScript: File get() = root.resolve("core/domain/build.gradle.kts")

    /** L17 자기검증이 읽는 모듈 빌드 스크립트. */
    val appAndroidBuildScript: File get() = root.resolve("app-android/build.gradle.kts")

    /**
     * app-android 프로덕션 소스의 `com.worksoc.goaicoach` 패키지 아래 한 경로 — 소스셋(`main/java` · `commonMain` · `iosMain`)
     * 어디에 있든 **파일**을 찾는다. 빈 경로면 `main/java`의 패키지 루트다.
     * ⚠️ 두 소스셋에 같은 파일이 있으면 터뜨린다 — 옮기기는 복사가 아니라 git mv다(남은 사본은 조용히 갈라진다).
     * 디렉터리는 있는 첫 자리를 돌려줄 뿐이다 — 디렉터리를 **훑는** 계약은 [appAndroidDirs]를 쓴다.
     */
    fun appAndroid(relativePath: String = ""): File {
        if (relativePath.isEmpty()) return root.resolve(APP_ANDROID)
        val candidates = APP_ANDROID_SOURCE_SETS.map { packageRoot -> resolveUnder(packageRoot, relativePath) }
        val files = candidates.filter { it.isFile }
        check(files.size <= 1) { "app-android의 두 소스셋에 같은 파일이 있다 — 옮기기는 git mv다: $files" }
        return files.singleOrNull() ?: candidates.firstOrNull { it.isDirectory } ?: candidates.first()
    }

    /** [relativePath] 디렉터리를 app-android의 **모든** 소스셋에서 — 있는 것만. 디렉터리를 훑는 계약은 이것을 쓴다(백로그 #294). */
    fun appAndroidDirs(relativePath: String): List<File> =
        APP_ANDROID_SOURCE_SETS.map { packageRoot -> resolveUnder(packageRoot, relativePath) }.filter { it.isDirectory }

    /** :shared commonMain의 `com.worksoc.goaicoach` 패키지 루트(또는 그 아래 경로). */
    fun shared(relativePath: String = ""): File = resolveUnder(SHARED_COMMON, relativePath)

    /**
     * :engine-android의 `com.worksoc.goaicoach.engine.android` 패키지 아래 파일 하나 — 소스셋(commonMain · androidMain · iosMain)
     * 어디에 있든 찾는다. 없으면 androidMain의 그 자리를 돌려준다(호출자의 `exists()` 검사가 「없다」로 읽도록).
     * ⚠️ 두 소스셋에 같은 이름이 있으면 터뜨린다 — 어느 쪽을 검사하는지 모르게 되면 그물이 조용히 엉뚱한 파일을 본다.
     */
    fun engineAndroid(relativePath: String): File {
        val candidates = ENGINE_ANDROID_SOURCE_SETS.map { packageRoot -> resolveUnder(packageRoot, relativePath) }
        val found = candidates.filter { file -> file.exists() }
        check(found.size <= 1) { "engine-android에 같은 파일이 둘 이상이다: $found" }
        return found.singleOrNull() ?: candidates[1]
    }

    /**
     * `ui` 패키지 트리의 루트 디렉터리 **전부** — 소스셋마다 하나(백로그 #294: 옮긴 화면은 commonMain에 같은 패키지로 있다).
     * 하위 패키지(`ui.l10n`·`ui.shell`·`ui.vision` …)의 디렉터리가 이 아래에 있다(refactor backlog #27).
     * 디렉터리를 직접 훑는 계약은 이 목록과 [uiSourceFiles]를 쓴다. 하나도 없으면 터뜨린다.
     */
    val uiRoots: List<File>
        get() = appAndroidDirs("ui").also { roots ->
            check(roots.isNotEmpty()) { "ui 트리를 하나도 못 찾았다 — 옮겨졌다면 RepoPaths.kt를 갱신하라." }
        }

    /** [file]의 `ui/` 아래 상대 경로(`designsystem/AppPalette.kt` 꼴) — 어느 소스셋에 있든 같은 꼴이다. */
    fun uiRelativePath(file: File): String {
        val uiRoot = uiRoots.firstOrNull { file.startsWith(it) }
        checkNotNull(uiRoot) { "ui 트리 밖의 파일이다: ${file.absolutePath}" }
        return file.relativeTo(uiRoot).invariantSeparatorsPath
    }

    /**
     * [uiRoot] 아래 `.kt` **전부** — 하위 패키지까지 재귀로 훑는다(경로순).
     *
     * ⚠️ `listFiles()`(한 층만)로 훑으면 파일이 하위 패키지로 옮겨지는 순간 **조용히 빈 목록**이 되고,
     * 그 목록을 도는 계약은 아무것도 안 보며 초록이 된다(위 KDoc의 260816 사고와 같은 모양). 그래서
     * 재귀로 훑고, 하나도 못 찾으면 그 자리에서 터뜨린다.
     */
    fun uiSourceFiles(): List<File> {
        val files = uiRoots.flatMap { uiRoot -> uiRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
            .sortedBy { uiRelativePath(it) }
        check(files.isNotEmpty()) {
            "ui 소스를 하나도 못 찾았다: ${uiRoots.joinToString { it.absolutePath }}. 옮겨졌다면 RepoPaths.kt를 갱신하라."
        }
        return files
    }

    /**
     * `ui` 트리 안의 파일 하나를 **파일 이름으로** 찾는다 — 어느 하위 패키지에 있든 상관없다
     * (refactor backlog #27). 파일이 `ui/` 아래에서 하위 패키지로 옮겨져도 호출부는 그대로다.
     *
     *  - 이름에 경로(`/`)를 넣지 않는다 — 넣으면 디렉터리 배치에 다시 묶인다.
     *  - 같은 이름이 둘 이상이면 **어느 쪽인지 모르므로** 그 자리에서 터뜨린다(조용히 한쪽을 고르면
     *    계약이 엉뚱한 파일을 본다).
     *  - 없으면 실재하지 않는 `ui/<이름>`을 돌려준다 — [readContractSource]가 "소스가 없다"로 말하고,
     *    `.exists()`로 부재를 단언하는 계약도 그대로 동작한다.
     */
    fun uiFile(fileName: String): File {
        require('/' !in fileName && '\\' !in fileName) {
            "uiFile은 파일 이름만 받는다(경로 없이): $fileName"
        }
        val matches = uiSourceFiles().filter { it.name == fileName }
        check(matches.size <= 1) {
            "ui 트리에 `$fileName`이 ${matches.size}개다 — 이름으로는 어느 파일인지 모른다: " +
                matches.joinToString { it.path }
        }
        return matches.singleOrNull() ?: uiRoots.first().resolve(fileName)
    }

    /**
     * `platform/` 바로 아래의 파일 하나 — 4계층 SDK 어댑터가 사는 곳(refactor backlog #25에서
     * `ui/`에서 옮겨 왔다).
     */
    fun platformFile(fileName: String): File = appAndroid("platform/$fileName")

    /**
     * 루트 패키지(`com.worksoc.goaicoach`, 조립 전용) 바로 아래의 파일 하나. refactor backlog #26이
     * `ui/`에 숨어 있던 조립 코드(`*ControllerWiring`·`PremiumPurchaseGlue`·`GameExitRecording`)를
     * 여기로 옮겼다 — `composition/` 하위 패키지를 따로 두지 않은 이유는 루트가 이미 조립 전용으로
     * 명문화돼 있고(ARCHITECTURE.md), 매니페스트에 묶인 `MainActivity`가 루트를 떠날 수 없어서다.
     */
    fun compositionFile(fileName: String): File = appAndroid(fileName)

    /** 루트 패키지(`com.worksoc.goaicoach`) **바로 아래**의 `.kt` 전부 — 소스셋 셋을 다 본다(백로그 #294: 루트 조립 코드도 웨이브 W20에 옮겨 간다). */
    fun compositionRootFiles(): List<File> =
        appAndroidDirs("").flatMap { packageRoot -> packageRoot.listFiles().orEmpty().filter { it.isFile && it.extension == "kt" } }

    /**
     * 컨트롤러 배선 파일 **전부**. `LayeringContractTest`의 "GoCoachApp이 워크플로 본문을 소유하지
     * 않는다" 가드 일곱 개가 이 목록을 **한 벌로** 공유한다 — 전에는 같은 다섯 줄이 일곱 번
     * 복붙돼 있어, 파일이 이사하면 일곱 곳을 고쳐야 했다(#26에서 실제로 그랬다).
     */
    val controllerWiringFiles: List<File>
        get() = listOf(
            "GoCoachControllerWiring.kt",
            "TurnFlowControllerWiring.kt",
            "GameLifecycleControllerWiring.kt",
            "ScoringControllerWiring.kt",
            "SettingsAndDiagnosticsControllerWiring.kt",
        ).map { compositionFile(it) }

    /**
     * app-android `src/main/` 바로 아래의 한 경로 — `com.worksoc.goaicoach` 패키지 **밖**
     * (리소스 등). 예: `appAndroidMain("res/drawable")`.
     */
    fun appAndroidMain(relativePath: String): File = root.resolve("app-android/src/main/$relativePath")

    /**
     * `application/` 아래의 한 경로를 **지금 실재하는 트리에서** 찾는다.
     *
     * `application/`은 app-android → :shared로 파일 단위 이전을 거쳤고(260816 웨이브 1~6)
     * 지금은 `diagnostic/LocalFileDiagnosticEventExternalSink.kt` 하나만 app-android에 남았다.
     * 정책이 바뀌지 않았는데도 파일이 건너가는 순간 테스트가 깨지는 것을 막으려고, shared를 먼저
     * 보고 없으면 app-android로 떨어진다. [relativePath]는 `.../application/` 뒤의 부분
     * (예: `engine/EngineSession.kt`, `score`).
     */
    fun applicationPath(relativePath: String = ""): File = sharedFirst("application", relativePath)

    /**
     * `match/` 아래의 한 경로. `application/`과 같은 이유로 shared를 먼저 본다
     * (260816에 `match/`는 통째로 :shared로 건너갔다).
     */
    fun matchPath(relativePath: String = ""): File = sharedFirst("match", relativePath)

    private fun sharedFirst(packageDir: String, relativePath: String): File {
        val tail = if (relativePath.isEmpty()) packageDir else "$packageDir/$relativePath"
        val sharedPath = shared(tail)
        if (sharedPath.exists()) return sharedPath
        return appAndroid(tail)
    }

    /**
     * [paths]를 루트 기준으로 풀되 **전부 실재해야** 한다 — 하나라도 없으면 [label]과 그 경로를 말하며 터진다.
     * 목록에서 조용히 빠지는 루트가 이 파일이 막으려는 "아무것도 안 보고 초록" 그 자체이기 때문이다.
     */
    private fun strictRoots(label: String, paths: List<String>): List<File> {
        val roots = paths.map { root.resolve(it) }
        val missing = roots.filterNot { it.isDirectory }
        check(roots.isNotEmpty() && missing.isEmpty()) {
            "$label 중 실재하지 않는 것이 있다(모듈을 옮겼다면 RepoPaths.kt를 갱신하라): " +
                missing.joinToString { it.absolutePath }
        }
        return roots
    }

    private fun resolveUnder(base: String, relativePath: String): File =
        if (relativePath.isEmpty()) root.resolve(base) else root.resolve("$base/$relativePath")

    private fun locateRoot(): File {
        System.getProperty("repo.root")?.takeIf { it.isNotBlank() }?.let { injected ->
            val candidate = File(injected).canonicalFile
            check(File(candidate, "settings.gradle.kts").exists()) {
                "-Drepo.root=$injected 가 저장소 루트가 아니다(settings.gradle.kts가 없다)."
            }
            return candidate
        }
        var current: File? = File(".").canonicalFile
        while (current != null) {
            if (File(current, "settings.gradle.kts").exists()) return current
            current = current.parentFile
        }
        error("Could not locate repository root from ${File(".").canonicalPath}")
    }
}

/**
 * 계약 테스트가 소스를 **문자열로 읽는 전용 진입점**(refactor backlog #30, 260923).
 *
 * ## 왜 날것 `readText()`를 그대로 두면 안 되는가
 * 이 파일이 없으면(주로 파일이 옮겨져서) 날것 `readText()`는 `java.io.FileNotFoundException`을
 * 던진다 — 메시지가 **"파일이 없다"** 로만 읽히고, 계약 테스트의 진짜 존재 이유인
 * **"경계가 깨졌다"** 로는 읽히지 않는다. 검수자가 `ui/shell/GoCoachApp.kt`를 실제로 `git mv` 해서
 * 확인한 결과, 612건 중 77건이 이 모습으로 죽었고 의미 있는 단언 실패는 0건이었다 — P3의
 * 다른 파일 이동에서도 원인 파악이 그만큼 늦어진다는 뜻이다.
 *
 * 그래서 계약 테스트는 `File.readText()`를 직접 부르지 말고 이 확장 함수를 거친다. 파일이
 * 있으면 동작은 `readText()`와 완전히 같고, 없으면 **절대경로**와 **고칠 자리**(`RepoPaths.kt`)를
 * 못박은 메시지로 [IllegalStateException]을 던진다.
 */
internal fun File.readContractSource(): String {
    check(exists()) {
        "이 계약이 보는 소스가 없다: $absolutePath. 파일이 옮겨졌다면 RepoPaths.kt를 갱신하라."
    }
    return readText()
}

/**
 * [readContractSource]와 같은 진입점을, 줄 단위 계약(줄 수 예산 등)이 쓰는 `File.readLines()`
 * 형태로 준다.
 *
 * ⚠️ **`readContractSource().lines()`로 대체하지 마라** — 동작이 달라진다. `File.readLines()`는
 * `BufferedReader.readLine()` 기반이라 파일이 개행으로 끝나도 끝에 빈 줄을 추가하지 않는 반면,
 * Kotlin의 `String.lines()`는 구분자로 나누는 방식이라 **개행으로 끝나면 빈 문자열이 하나
 * 더 생긴다.** 이 저장소의 파일은 관례상 끝에 개행이 있으므로, 바꿔치면 줄 수 예산 계약들이
 * 전부 조용히 1줄씩 밀린다 — 읽는 방식만 바꾸고 단언은 그대로 두어야 하므로 `readLines()`를
 * 그대로 위임한다.
 */
internal fun File.readContractSourceLines(): List<String> {
    check(exists()) {
        "이 계약이 보는 소스가 없다: $absolutePath. 파일이 옮겨졌다면 RepoPaths.kt를 갱신하라."
    }
    return readLines()
}
