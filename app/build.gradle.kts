plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "vn.adas"
    compileSdk = 35
    defaultConfig {
        applicationId = "vn.adas"
        minSdk = 29
        targetSdk = 35
        versionCode = 3
        versionName = "0.3"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    // Khoá ký cố định do GitHub tạo một lần rồi giữ trong bộ nhớ đệm, không nằm trong kho mã.
    // Không có tệp khoá thì dùng khoá gỡ lỗi mặc định.
    val ks = rootProject.file("vietadas.keystore")
    if (ks.exists()) {
        signingConfigs {
            create("fixed") {
                storeFile = ks
                storePassword = System.getenv("KS_PASS") ?: "vietadas-ci"
                keyAlias = "vietadas"
                keyPassword = System.getenv("KS_PASS") ?: "vietadas-ci"
            }
        }
        buildTypes {
            getByName("debug") { signingConfig = signingConfigs.getByName("fixed") }
        }
    }
    androidResources { noCompress += listOf("tflite", "onnx") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-rtsp:1.5.1")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")
    implementation("com.google.mediapipe:tasks-vision:0.10.20")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
}
