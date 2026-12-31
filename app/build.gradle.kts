plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.mera.assistant"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.mera.assistant"
        minSdk = 29
        targetSdk = 34
        versionCode = 10
        versionName = "3.2"
    }
    flavorDimensions += "size"
    productFlavors {
        create("lite") { dimension = "size" }
        create("full") { dimension = "size" }
    }
    // Ek hi key, taaki naya APK purane ke upar update ho sake
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("debug.keystore")
            storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false }
}
dependencies {
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    testImplementation("junit:junit:4.13.2")
}
