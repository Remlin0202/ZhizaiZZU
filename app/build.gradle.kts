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
    // rive-android 的传递依赖会拉高 Compose 版本，要求 compileSdk >= 35
    compileSdk = 35

    defaultConfig {
        applicationId = "com.zzu.zhizai"
        minSdk = 31
        targetSdk = 35
        versionCode = 13
        versionName = "1.1.0-beta10"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
            isMinifyEnabled = false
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
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    // WorkManager (后台静默雷达巡检与电量采样)
    implementation(libs.androidx.work.runtime.ktx)

    // Jetpack Compose & Material 3
    // 使用 enforcedPlatform：rive-android 的 POM 里 import 了 compose-bom 2025.11.01，
    // 会以“约束”形式把项目 Compose 抬到 1.9.x（连带 core 1.17 要求 AGP 8.9+/SDK 36）。
    // 强制平台可以让本项目既定的 BOM 版本优先，保持 AGP 8.7.3 与现有版本栈不变。
    implementation(enforcedPlatform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Material You 配色生成
    implementation(libs.material.color.utilities)

    // Rive 矢量动画运行时（悬浮小球“灵犀”表情与思考动画）
    // 说明：rive-android 11.x 的 POM 引入了 compose-bom 2025.11.01，会把整个项目的
    // Compose / androidx.core 抬到 AGP 8.9+、compileSdk 36 的版本栈上。
    // 本项目只用它的 View 版 RiveAnimationView（不碰 app.rive 的 Compose API），
    // 因此排除这些传递依赖，沿用项目原有的 Compose 1.7 / core 1.13 版本组合。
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

    // 本地数据库与安全存储 (Room + DataStore + Keystore EncryptedSharedPreferences)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.security.crypto)

    // 单元测试
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

/**
 * rive-android 11.x 直接依赖 androidx.core 1.17.0 / lifecycle 2.9.4，
 * 这两个版本要求 AGP 8.9.1+ 与 compileSdk 36。本项目只用到它的 View 版动画视图，
 * 用不到这些新 API，这里把 core 与 lifecycle 压回项目既有版本，保持构建工具链不变。
 */
configurations.configureEach {
    resolutionStrategy {
        force(
            "androidx.core:core:1.13.1",
            "androidx.core:core-ktx:1.13.1",
        )
        eachDependency {
            if (requested.group == "androidx.lifecycle") {
                useVersion("2.8.7")
            }
        }
    }
}
