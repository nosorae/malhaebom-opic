plugins {
    alias(libs.plugins.aiopicKmpCompose)
    alias(libs.plugins.metro)
    // Android 앱 틀이 백스택을 화면 회전과 프로세스 종료 뒤에도 되살리려고 경로를 JSON 으로 저장한다.
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
            // iosApp 이 VRM 화면(VrmViews, VrmNativeView)을 구현해 넣는다.
            export(project(":ui:avatar"))
        }
    }
    sourceSets.iosMain.dependencies {
        api(project(":ui:avatar"))
    }
    sourceSets.commonMain.dependencies {
        implementation(project(":ui:design"))
        implementation(project(":ui:feature-onboarding"))
        implementation(project(":ui:feature-settings"))
        // 대화 탭이 실시간 음성 동의(LiveConsent)를 이 모듈의 경계로 받는다. 설정 저장소가 그 경계를 구현한다(F15.1).
        implementation(project(":ui:feature-live"))
        implementation(project(":ui:feature-talk"))
        // 대화 탭 캐릭터 자리에 VRM 렌더러를 넣고 대화 세션의 소리와 상태를 잇는다(F21.7).
        implementation(project(":ui:avatar"))
        implementation(project(":libs:lipsync"))
        // 분석 작업 표(대화 정리)와 설정의 모델 목록.
        implementation(project(":engine:answer"))
        implementation(project(":engine:ai-gemini"))
        // 설정의 말하기 설정(SpeakingPrefs)이 복습 양을 들고 있어 설정 저장소가 그 값을 저장한다.
        implementation(project(":engine:review"))
        // 대화, 대화 정리, 바라는 점(F21, F22).
        implementation(project(":engine:talk"))
        implementation(project(":libs:duplex-audio"))
        implementation(project(":libs:keyvault"))
        // 플랫폼 진동에 설정의 켜기/끄기를 씌워 화면에 넘긴다.
        implementation(project(":libs:haptics"))
        implementation(project(":libs:llm-gemini"))
        // 대화 정리 작업을 넣으면 플랫폼 대기열을 깨우고, 대기열은 분석 작업 표를 비운다(#205).
        implementation(project(":libs:work-queue"))
        // 원어민 프로필(talkProfile)을 읽는다.
        implementation(project(":packs:opic-en"))
        implementation(libs.androidx.lifecycle.viewmodelCompose)
        implementation(libs.kotlinx.serialization.json)
        // 컴파일은 빈 모듈로 하고 디버그 실행 파일에서만 실제 모듈로 바꿔 끼운다(아래 iOS, androidApp 의 바꿔치기).
        implementation(project(":libs:debug-noop"))
    }
    // Android 앱 틀의 하단 탭은 Material 3, 뒤로가기는 Navigation 3 와 Activity 의 뒤로가기 처리를 쓴다. iOS 는 SwiftUI 가 그린다.
    sourceSets.androidMain.dependencies {
        implementation(libs.androidx.navigation3.ui)
        // 화면마다 ViewModel 저장소를 따로 두어, 백스택에서 빠진 화면의 ViewModel 이 다음 진입에 다시 쓰이지 않게 한다.
        implementation(libs.androidx.lifecycle.viewmodelNavigation3)
        implementation(libs.androidx.activity.compose)
    }
    // 분석 처리기 테스트가 Gemini 응답을 가짜 HTTP 엔진으로 돌려준다.
    sourceSets.commonTest.dependencies {
        implementation(libs.ktor.client.mock)
    }
    sourceSets.getByName("androidHostTest").dependencies {
        implementation(libs.compose.uiTestJunit4)
        implementation(libs.compose.uiTestManifest)
        implementation(libs.roborazzi.core)
    }
}

// Xcode 가 Debug 구성으로 프레임워크를 만들 때(embedAndSignAppleFrameworkForXcode 가 CONFIGURATION 을 넘긴다)만 실제 디버깅 도구를 싣는다.
// Release 구성과 Gradle 로 돌리는 iOS 테스트는 빈 모듈을 쓴다. 릴리스 프레임워크에 실제 모듈이 없는지는 apps/opic/scripts/check-release-no-debug.sh 로 본다.
val xcodeConfiguration = providers.environmentVariable("CONFIGURATION").orNull
if (xcodeConfiguration != null && xcodeConfiguration != "Release") {
    configurations.matching { it.name.startsWith("ios") }.configureEach {
        resolutionStrategy.dependencySubstitution {
            substitute(project(":libs:debug-noop")).using(project(":libs:debug"))
        }
    }
}

// 호스트 JVM 테스트에는 Android 용 SQLite 네이티브 라이브러리가 없어서, 같은 API 의 JVM 판으로 바꿔 돌린다.
configurations.matching { it.name.contains("HostTest") && it.name.endsWith("RuntimeClasspath") }.configureEach {
    resolutionStrategy.dependencySubstitution {
        substitute(module("androidx.sqlite:sqlite-bundled")).using(module(libs.sqlite.bundled.jvm.get().toString()))
    }
}
