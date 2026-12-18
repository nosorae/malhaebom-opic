plugins {
    alias(libs.plugins.aiopicKmpCompose)
}

kotlin {
    sourceSets.commonMain.dependencies {
        // 입 모양과 몸짓은 공통 코드가 정하고 렌더러는 받은 값을 건다(ADR 0050).
        implementation(project(":libs:lipsync"))
    }
    sourceSets.androidMain.dependencies {
        implementation(libs.filament.android)
        implementation(libs.filament.gltfio)
    }
}
