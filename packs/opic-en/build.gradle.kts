plugins {
    alias(libs.plugins.aiopicKmpLibrary)
    // 프롬프트 파일을 composeResources/files 에 두고 Res.readBytes 로 읽으려고 건다. 화면 코드는 없다.
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    // 켜지 않으면 Android 앱 APK 에 대화 지시 파일이 실리지 않아 대화가 리소스 없음으로 멈춘다.
    android {
        androidResources.enable = true
    }
    sourceSets {
        commonMain.dependencies {
            // 원어민 대화 지시(TalkProfile)만 남았다(ADR 0061).
            api(project(":engine:talk"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.components.resources)
        }
        iosTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

compose.resources {
    packageOfResClass = "io.github.nosorae.aiopic.packs.opicen"
}
