// 저장소 빌드에 넣지 않는 독립 빌드다. 저장소 루트에서 `./gradlew -p spikes/avatar-filament installDebug` 로 돈다.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "avatar-filament"
