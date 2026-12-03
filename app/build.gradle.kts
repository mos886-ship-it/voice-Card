import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}


/**
 * 大D 的版本号（手机、手表一样）：
 * - versionName = gradle.properties 的 dylanVersion ＋ 第几个 commit，例如 1.1.63（设定 →「關於與授權」看得到）；
 * - versionCode = commit 数，每次提交自动加一，不会再忘记更新。
 * 改大版本（1.1 → 1.2）只要改 gradle.properties。没有 git 时退回 1。
 */
val dylanBuild: Int = runCatching {
    providers.exec {
        commandLine("git", "rev-list", "--count", "HEAD")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().toIntOrNull()
}.getOrNull() ?: 1
val dylanVersion: String = (findProperty("dylanVersion") as String?) ?: "1.0"

/**
 * 來電推播（FCM）：Firebase 專案的設定放在 repo 根目錄的 firebase.properties（不進 git，見 交接/HANDOFF.md「來電推播」）：
 *   fcm.appId=1:…:android:…   fcm.apiKey=…   fcm.projectId=…   fcm.senderId=…
 * 沒有這個檔 → 建出來的 App 不登記推播（App 開著才收得到來電，跟以前一樣）。
 */
val fcm = Properties().apply {
    rootProject.file("firebase.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun fcmField(k: String) = "\"" + (fcm.getProperty(k) ?: "").replace("\"", "") + "\""

android {
    namespace = "com.example.wristai"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.wristai"
        minSdk = 26
        targetSdk = 37
        versionCode = dylanBuild
        versionName = "$dylanVersion.$dylanBuild"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "FCM_APP_ID", fcmField("fcm.appId"))
        buildConfigField("String", "FCM_API_KEY", fcmField("fcm.apiKey"))
        buildConfigField("String", "FCM_PROJECT_ID", fcmField("fcm.projectId"))
        buildConfigField("String", "FCM_SENDER_ID", fcmField("fcm.senderId"))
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

dependencies {
    implementation(project(":shared"))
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
    implementation("com.google.zxing:core:3.5.4")
    // Google 云端硬碟备份：帐号授权（Identity AuthorizationClient）＋ Task.await
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    implementation(libs.kotlinx.coroutines.play.services)
    // 饮食同步到健康：Health Connect（Google 健康资料中心；Samsung Health 也跟它同步）
    implementation("androidx.health.connect:connect-client:1.1.0")
    // 即时翻译：装置端翻译（免费、离线，每种语言第一次用时下载约 30 MB）
    // Android 與 iOS 共用的遠距對話邏輯（Kotlin Multiplatform）
    implementation(project(":talkcore"))
    implementation("com.google.mlkit:translate:17.0.3")
    // 群組聊天：偵測打的字是什麼語言（裝置端、內建模型）
    implementation("com.google.mlkit:language-id:17.0.6")
    // 車機（Android Auto）：媒體瀏覽服務＋媒體工作階段（CarMediaService）
    implementation("androidx.media:media:1.7.0")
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
