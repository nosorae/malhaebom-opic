rootProject.name = "AiOpicSelfStudy"

pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

include(
    ":apps:opic:shared",
    ":apps:opic:androidApp",
    ":ui:design",
    ":ui:navigation",
    ":ui:feature-onboarding",
    ":ui:feature-settings",
    ":ui:feature-live",
    ":ui:feature-talk",
    ":ui:avatar",
    ":packs:opic-en",
    ":engine:session",
    ":engine:answer",
    ":engine:question",
    ":engine:talk",
    ":engine:ai-gemini",
    ":libs:duplex-audio",
    ":libs:lipsync",
    ":libs:llm-gemini",
    ":libs:live-gemini",
    ":libs:work-queue",
    ":libs:keyvault",
    ":libs:haptics",
    ":libs:debug",
    ":libs:debug-noop",
)
