import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URL
import java.security.MessageDigest
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val yuNetModelFile = layout.projectDirectory
    .file("src/main/assets/yunet/face_detection_yunet_2023mar.onnx").asFile

val yuNetModelUrl =
    "https://huggingface.co/opencv/opencv_zoo/resolve/d4938dfc9d4ec5d098bfa33e98b3f3345a236586/models/face_detection_yunet/face_detection_yunet_2023mar.onnx"

val yuNetModelSha256 =
    "8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4"

val prepareYuNetModel by tasks.registering {
    inputs.property("yuNetModelUrl", yuNetModelUrl)
    inputs.property("yuNetModelSha256", yuNetModelSha256)

    doLast {
        fun sha256(file: File): String =
            MessageDigest.getInstance("SHA-256")
                .digest(file.readBytes())
                .joinToString("") { byte -> "%02x".format(byte) }

        if (yuNetModelFile.exists() &&
            sha256(yuNetModelFile) == yuNetModelSha256
        ) return@doLast

        yuNetModelFile.parentFile.mkdirs()

        val temporary = File(
            yuNetModelFile.parentFile,
            yuNetModelFile.name + ".download"
        )

        temporary.delete()

        URL(yuNetModelUrl).openConnection().apply {
            connectTimeout = 20000
            readTimeout = 30000
        }.getInputStream().use { input: InputStream ->
            temporary.outputStream().use { output: OutputStream ->
                input.copyTo(output)
            }
        }

        val actualSha = sha256(temporary)

        if (actualSha != yuNetModelSha256) {
            temporary.delete()
            throw GradleException("YuNet SHA-256 mismatch: $actualSha")
        }

        if (yuNetModelFile.exists()) yuNetModelFile.delete()

        check(temporary.renameTo(yuNetModelFile)) {
            "Could not install verified YuNet model"
        }
    }
}

tasks.named("preBuild") {
    dependsOn(prepareYuNetModel)
}

android {
    namespace = "com.blurcam.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.blurcam.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner =
            "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }

        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.camera:camera-camera2:1.6.2")
    implementation("androidx.camera:camera-lifecycle:1.6.2")
    implementation("androidx.camera:camera-view:1.6.2")

    implementation("com.google.mlkit:face-detection:16.1.7")
    implementation("org.opencv:opencv:4.14.0")

    implementation("androidx.activity:activity:1.13.0")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    testImplementation("junit:junit:4.13.2")
}
