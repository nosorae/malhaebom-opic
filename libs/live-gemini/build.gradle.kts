plugins {
    alias(libs.plugins.aiopicKmpLibraryExplicit)
}

kotlin {
    // tools/eval 이 실제 Live 서버로 코치 지시를 재려고 JVM 판을 쓴다.
    jvm()
    sourceSets {
        commonMain.dependencies {
            // 도구 선언과 도구 호출 인자를 JsonObject 로 주고받아서 api 로 둔다.
            api(libs.kotlinx.serialization.json)
            // WebSockets 플러그인은 core 에 있다.
            implementation(libs.ktor.client.core)
        }
        commonTest.dependencies {
            // 만들기 요청의 주소, 헤더, 본문을 MockEngine 으로 본다.
            implementation(libs.ktor.client.mock)
        }
        androidMain.dependencies {
            // ktor-client-android 엔진은 WebSocket 을 못 열어서 OkHttp 엔진을 쓴다.
            implementation(libs.ktor.client.okhttp)
        }
        jvmMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
    }
}
