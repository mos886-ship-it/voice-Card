import java.util.Properties
plugins { alias(libs.plugins.android.application) }
val beta = Properties().apply { rootProject.file("voice-engine/beta.properties").inputStream().use { load(it) } }
android {
    namespace = "app.bluemagpie.voice"
    compileSdk = 36
    ndkVersion = "28.2.13676358"
    defaultConfig {
        applicationId = "app.bluemagpie.voice.prototype"
        minSdk = 31
        targetSdk = 36
        versionCode = beta.getProperty("voiceBetaBuild").toInt()
        versionName = beta.getProperty("voiceBetaVersion")
        ndk { abiFilters += listOf("x86_64", "arm64-v8a") }
        externalNativeBuild.cmake {
            targets += "qwen3_tts_jni"
            arguments += listOf("-DANDROID_STL=c++_shared", "-DGGML_NATIVE=OFF")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    externalNativeBuild.cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" }
    sourceSets.getByName("main").assets.srcDir("../shared/src/main/assets")
}
androidComponents.beforeVariants(androidComponents.selector().withBuildType("release")) { it.enable = false }
