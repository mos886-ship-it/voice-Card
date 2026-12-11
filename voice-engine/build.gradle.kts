plugins { alias(libs.plugins.android.application) }
android {
    namespace = "app.bluemagpie.voice"
    compileSdk = 36
    ndkVersion = "28.2.13676358"
    defaultConfig {
        applicationId = "app.bluemagpie.voice.prototype"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "0.1-prototype"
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
