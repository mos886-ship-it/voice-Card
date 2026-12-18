import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}


// Android、Wear OS 與 Apple 平台使用同一組發版設定。
val dylanReleaseVersion = providers.gradleProperty("dylanReleaseVersion").get()
val dylanReleaseBuild = providers.gradleProperty("dylanReleaseBuild").get().toInt()
val dylanStoreAppId = providers.gradleProperty("dylanStoreAppId").get()
val dylanPlayBuild = providers.gradleProperty("dylanPlayBuild").map(String::toBooleanStrict).getOrElse(false)
val dylanSimulationBuild = providers.gradleProperty("dylanSimulationBuild").map(String::toBooleanStrict).getOrElse(false)
require(!dylanSimulationBuild || !dylanPlayBuild) { "Simulation builds cannot be Play builds" }

val defaultHost = if (dylanSimulationBuild) "" else providers.gradleProperty("dylanDefaultHost")
    .orElse(if (dylanPlayBuild) providers.gradleProperty("dylanStoreHost") else providers.provider { "" })
    .get().trim().trimEnd('/')
require(defaultHost.isEmpty() || Regex("https://[A-Za-z0-9-]+(?:[.][A-Za-z0-9-]+)+(?::[0-9]{1,5})?")
    .matches(defaultHost) && defaultHost.substringAfter("https://").substringBefore(':').any(Char::isLetter)) {
    "dylanDefaultHost must be an HTTPS DNS origin"
}

/**
 * 來電推播（FCM）：Firebase 專案的設定放在 repo 根目錄的 firebase.properties；Play 使用依 application ID 命名的 firebase.play.*.properties（均不進 git）：
 *   fcm.appId=1:…:android:…   fcm.apiKey=…   fcm.projectId=…   fcm.senderId=…
 * 沒有這個檔 → 建出來的 App 不登記推播（App 開著才收得到來電，跟以前一樣）。
 */
val firebaseConfigName = if (dylanPlayBuild) "firebase.play.$dylanStoreAppId.properties" else "firebase.properties"
val fcm = Properties().apply {
    if (!dylanSimulationBuild) rootProject.file(firebaseConfigName).takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun fcmField(k: String) = "\"" + (fcm.getProperty(k) ?: "").replace("\"", "") + "\""

val hostSetupScheme = if (dylanSimulationBuild) "dylan-simulation" else if (dylanPlayBuild) "dylan-play-chat" else "dylan-local"

android {
    namespace = "com.example.wristai"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = if (dylanSimulationBuild) "com.example.wristai.simulation" else if (dylanPlayBuild) dylanStoreAppId else "com.example.wristai"
        manifestPlaceholders["hostSetupScheme"] = hostSetupScheme
        minSdk = 26
        targetSdk = 37
        versionCode = dylanReleaseBuild
        versionName = dylanReleaseVersion + if (dylanSimulationBuild) "-simulation" else ""

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // 商店版才有手錶版在 Play 商店；測試版（模擬、開發）的手錶 App 不在商店（套件名稱商店找不到）
        buildConfigField("boolean", "STORE_BUILD", dylanPlayBuild.toString())
        buildConfigField("String", "HOST_SETUP_SCHEME", "\"$hostSetupScheme\"")
        buildConfigField("String", "DEFAULT_DYLAN_HOST", "\"${defaultHost}\"")
        buildConfigField("String", "FCM_APP_ID", fcmField("fcm.appId"))
        buildConfigField("String", "FCM_API_KEY", fcmField("fcm.apiKey"))
        buildConfigField("String", "FCM_PROJECT_ID", fcmField("fcm.projectId"))
        buildConfigField("String", "FCM_SENDER_ID", fcmField("fcm.senderId"))
    }

    buildTypes {
        release {
            proguardFiles("proguard-rules.pro")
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
    packaging {
        resources {
            excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/*.kotlin_module")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

androidComponents {
    beforeVariants(selector().withBuildType("release")) { variant ->
        if (dylanSimulationBuild) variant.enable = false
    }
}

dependencies {
    implementation(project(":shared"))
    implementation("com.caverock:androidsvg-aar:1.4")
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.anthropic.java)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    // 扫大D的主機的配对 QR 码（Google 扫码画面，不用相机权限）
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    // 帳號註冊（V2）：系統 Passkey（FIDO2）建立，credential_id／public_key 送帳號服務
    implementation(libs.androidx.credentials)
    implementation("com.google.zxing:core:3.5.4")
    // Google 云端硬碟备份：帐号授权（Identity AuthorizationClient）＋ Task.await
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.androidx.wear.remote)   // 手錶版大D：在手錶上開 Play 商店安裝
    // 饮食同步到健康：Health Connect（Google 健康资料中心；Samsung Health 也跟它同步）
    implementation("androidx.health.connect:connect-client:1.1.0")
    // 即时翻译：装置端翻译（免费、离线，每种语言第一次用时下载约 30 MB）
    // Android 與 iOS 共用的遠距對話邏輯（Kotlin Multiplatform）
    implementation(project(":talkcore"))
    implementation("com.google.mlkit:translate:17.0.3")
    // 群組聊天：偵測打的字是什麼語言（裝置端、內建模型）
    implementation("com.google.mlkit:language-id:17.0.6")
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    // 車機（Android Auto）：媒體瀏覽服務＋媒體工作階段（CarMediaService）
    implementation("androidx.media:media:1.7.0")
    // 車機 GPS 共享（Android Auto 地點類範本）：地圖由車機系統畫，我們只給座標、標記與清單；導航交給 Google 地圖
    implementation("androidx.car.app:app:1.7.0")
    // 手機投影（Android Auto）與車上內建系統（Android Automotive）兩個套件不能放同一個 APK：
    // 平常建 Android Auto 版；-PdylanAutomotive=true 建車上內建系統版（同一個地圖畫面，給車機模擬器看）
    if (providers.gradleProperty("dylanAutomotive").orNull == "true") implementation("androidx.car.app:app-automotive:1.7.0")
    else implementation("androidx.car.app:app-projected:1.7.0")
    // 遠距對話點對點直連（WebRTC 資料通道；主機只做 STUN 跟信令）
    implementation("io.github.webrtc-sdk:android:150.7871.04")
    // 來電推播（App 關掉也響）：FCM，免費；沒有 firebase.properties 就不啟用
    implementation("com.google.firebase:firebase-messaging:24.1.2")
    testImplementation(libs.junit)
    // 单元测试用真正的 org.json（Android 的版本在 JVM 测试里是空壳）
    testImplementation("org.json:json:20240303")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
