plugins {
    alias(libs.plugins.aiopicUiFeature)
}

kotlin {
    sourceSets.commonMain.dependencies {
        // 대화 상태, 오늘의 패턴, 대화 기록은 대화 엔진에 있다. 실시간 음성 전송 동의(F15.1)는 라이브 코치와 같은 값이다.
        implementation(project(":engine:talk"))
        implementation(project(":ui:feature-live"))
    }
    sourceSets.getByName("androidHostTest").dependencies {
        implementation(libs.compose.uiTestJunit4)
        implementation(libs.compose.uiTestManifest)
        implementation(libs.roborazzi.core)
    }
}

// 정리 화면 ViewModel 테스트가 실제 대화 기록(메모리 Room)을 쓴다. 호스트 JVM 테스트에는 Android 용 SQLite 네이티브 라이브러리가 없어서 JVM 판으로 바꿔 돌린다.
configurations.matching { it.name.contains("HostTest") && it.name.endsWith("RuntimeClasspath") }.configureEach {
    resolutionStrategy.dependencySubstitution {
        substitute(module("androidx.sqlite:sqlite-bundled")).using(module(libs.sqlite.bundled.jvm.get().toString()))
    }
}
