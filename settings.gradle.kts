pluginManagement {
    repositories {
        // 国内镜像优先：加速 Gradle 插件下载
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/central")
        maven("https://maven.aliyun.com/repository/public")

        // 官方源兜底
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // 本地离线仓库：存放 .gradle 缓存里还没有的构件（当前只有 jsoup 1.18.3）。
        // 本机 Gradle(Java TLS) 访问 maven 源时握手失败，缺件用 python 下载到 local-maven/ 再离线解析。
        // 该目录不入库（见 .gitignore），所以只在它存在时注册，避免别人 clone 下来后报仓库不存在。
        val localMaven = file("local-maven")
        if (localMaven.isDirectory) maven(url = localMaven)
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/central")
        maven("https://maven.aliyun.com/repository/public")
        google()
        mavenCentral()
    }
}

rootProject.name = "ZhizaiZZU"
include(":app")
