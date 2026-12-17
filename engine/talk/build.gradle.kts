plugins {
    alias(libs.plugins.aiopicKmpLibrary)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            // 대화, 사실, 실수 표가 앱 DB(OpicDatabase) 안에 있다.
            api(project(":engine:answer"))
        }
    }
}

// 호스트 JVM 테스트에는 Android 용 SQLite 네이티브 라이브러리가 없어서, 같은 API 의 JVM 판으로 바꿔 돌린다.
configurations.matching { it.name.contains("HostTest") && it.name.endsWith("RuntimeClasspath") }.configureEach {
    resolutionStrategy.dependencySubstitution {
        substitute(module("androidx.sqlite:sqlite-bundled")).using(module(libs.sqlite.bundled.jvm.get().toString()))
    }
}
