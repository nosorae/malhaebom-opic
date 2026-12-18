plugins {
    id("com.android.application") version "9.1.1"
    // AGP 내장 Kotlin 은 2.2 라 Kotlin 2.4 로 만든 Filament 를 못 읽는다. 저장소와 같은 판으로 올린다.
    id("org.jetbrains.kotlin.android") version "2.4.20" apply false
}

val filament = "1.82.0"

android {
    namespace = "io.github.nosorae.aiopic.spikes.avatarfilament"
    compileSdk = 37
    defaultConfig {
        applicationId = "io.github.nosorae.aiopic.spike.avatarfilament"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "0"
    }
    // 립싱크와 몸짓은 제품 코드 그대로 쓴다. 모듈로 끌어오면 저장소 빌드 전체가 딸려 와서 소스만 붙인다.
    sourceSets["main"].kotlin.directories += "../../libs/lipsync/src/commonMain/kotlin"
    // .vrm 은 glb 라 압축하지 않아야 gltfio 가 바로 읽는다.
    androidResources { noCompress += listOf("vrm", "pcm") }
}

dependencies {
    implementation("com.google.android.filament:filament-android:$filament")
    implementation("com.google.android.filament:gltfio-android:$filament")
    implementation("com.google.android.filament:filament-utils-android:$filament")
}
