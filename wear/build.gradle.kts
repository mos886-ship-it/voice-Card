plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}


// Android、Wear OS 與 Apple 平台使用同一組發版設定。
val dylanReleaseVersion = providers.gradleProperty("dylanReleaseVersion").get()
val dylanReleaseBuild = providers.gradleProperty("dylanReleaseBuild").get().toInt()
val dylanStoreAppId = providers.gradleProperty("dylanStoreAppId").get()
val dylanPlayBuild = providers.gradleProperty("dylanPlayBuild").map(String::toBooleanStrict).getOrElse(false)
// 模擬版（V2）：手機模擬版是 com.example.wristai.simulation，手錶也要同一個套件名稱才互通（Data Layer 只通同名 App）
val dylanSimulationBuild = providers.gradleProperty("dylanSimulationBuild").map(String::toBooleanStrict).getOrElse(false)
require(!dylanSimulationBuild || !dylanPlayBuild) { "Simulation builds cannot be Play builds" }

android {
    namespace = "com.example.wristai.wear"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        // 必须与手机 App 相同，Wear Data Layer 才会互通
        applicationId = if (dylanSimulationBuild) "com.example.wristai.simulation" else if (dylanPlayBuild) dylanStoreAppId else "com.example.wristai"
        minSdk = 26
        targetSdk = 37
        versionCode = dylanReleaseBuild
        versionName = if (dylanSimulationBuild) "$dylanReleaseVersion-simulation" else dylanReleaseVersion

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":talkcore"))   // 手錶版大D：摘要與動作的格式（V2Watch）
    implementation(libs.androidx.wear.complications)   // 錶面小元件：大D 待處理數
    implementation("com.caverock:androidsvg-aar:1.4")   // 手錶八畫面：原稿的藍鵲圖示（dd-mine）
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    // 手錶專用元件：彎曲時間、隨圓形螢幕縮放的清單、貼底邊的主要按鈕、旋鈕捲動
    implementation(libs.androidx.wear.compose.material3)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.input)   // 语音 / 键盘输入（报告书搜寻）
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}