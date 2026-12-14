// Android 與 iOS 共用的遠距對話邏輯（Kotlin Multiplatform）。
// Android：app 直接 implementation(project(":talkcore"))。
// iOS（要在 Mac 上建）：./gradlew :talkcore:assembleTalkCoreXCFramework → talkcore/build/XCFrameworks/release/TalkCore.xcframework，加進 Xcode。
// 測試：./gradlew :talkcore:jvmTest（Windows、Mac 都能跑）。
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    id("org.jetbrains.kotlin.plugin.serialization") version libs.versions.kotlin.get()
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
    androidLibrary {
        namespace = "com.example.voiceai.talkcore"
        compileSdk = 37
        minSdk = 26
    }
    jvm()   // 只給單元測試用（commonTest 在電腦上跑）
    val xcf = XCFramework("TalkCore")
    // watchOS：Apple Watch 版大D 用同一份 V2Watch（摘要、動作、模擬資料）。arm64_32＝Series 4–8，arm64＝Series 9 起與 Ultra 2。
    listOf(iosArm64(), iosSimulatorArm64(), iosX64(), watchosArm64(), watchosDeviceArm64(), watchosSimulatorArm64(), watchosX64()).forEach {
        it.binaries.framework {
            baseName = "TalkCore"
            isStatic = true
            xcf.add(this)
        }
    }
    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.serialization.json)
            api(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
