import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.zzu.zhizai"
    // 适配 Android 16 预测性返回、androidx.activity 1.13.0 与 Navigation 3
    compileSdk = 36

    defaultConfig {
        applicationId = "com.zzu.zhizai"
        minSdk = 31
        targetSdk = 36
        versionCode = 20
        versionName = "1.1.0-beta17"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    androidResources {
        localeFilters += listOf("zh-rCN", "en")
    }

    val signingPropsFile = listOf(
        rootProject.file("keystore.properties"),
        File("/mnt/d/Files/AGENTS/zhizai-signing/keystore.properties"),
        File("D:/Files/AGENTS/zhizai-signing/keystore.properties"),
    ).firstOrNull { it.exists() }
    val signingProps = signingPropsFile?.let { file ->
        Properties().apply { file.inputStream().use(::load) }
    }

    signingConfigs {
        if (signingPropsFile != null && signingProps != null) {
            create("release") {
                val rawStoreFile = signingProps.getProperty("storeFile")
                val resolvedStore = File(rawStoreFile).takeIf { it.isAbsolute && it.exists() }
                    ?: File(signingPropsFile.parentFile, rawStoreFile)
                storeFile = resolvedStore
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    // WorkManager (后台静默雷达巡检与电量采样)
    implementation(libs.androidx.work.runtime.ktx)

    // Jetpack Compose & Material 3 + Navigation 3
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Material You 配色生成
    implementation(libs.material.color.utilities)

    // Rive 矢量动画运行时（悬浮小球“灵犀”表情与思考动画）
    // 本项目只用 View 版 RiveAnimationView，排除 Compose 传递依赖以保持 BOM 统一管理。
    implementation(libs.rive.android) {
        exclude(group = "androidx.compose.runtime")
        exclude(group = "androidx.compose.ui")
        exclude(group = "androidx.compose.foundation")
        exclude(group = "androidx.compose.animation")
        exclude(group = "androidx.compose.material")
        exclude(group = "androidx.compose.material3")
        exclude(group = "androidx.lifecycle", module = "lifecycle-runtime-compose")
    }

    // 网络与序列化 (OkHttp + Jsoup + kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.jsoup)
    implementation(libs.kotlinx.serialization.json)

    // 本地数据库与安全存储 (Room + Keystore EncryptedSharedPreferences)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.security.crypto)

    // 单元测试
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
