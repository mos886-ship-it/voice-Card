pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "WristAI_Project"
include(":app")
include(":wear")
include(":shared")
// Android 與 iOS 共用的程式（Kotlin Multiplatform）：遠距對話的邏輯寫一次，兩邊都用
include(":talkcore")
// Isolated research APK; never bundled into the production app.
include(":voice-engine")
