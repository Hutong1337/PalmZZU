pluginManagement {
    repositories {
        // gradlePluginPortal 放最前：KSP、Kotlin Compose 等纯 Gradle 插件的权威源在这里，
        // 阿里云镜像不一定收录（如 com.google.devtools.ksp:2.0.21-1.0.28），
        // CI 的 Linux runner 直连官方源，必须保证能解析到。
        // 国内镜像：华为云综合镜像（实测 ~18MB/s，覆盖 google + central + 常见插件；
        // 放最前，避免先请求 plugins.gradle.org 因网络/TLS 问题直接失败）
        maven("https://repo.huaweicloud.com/repository/maven/")

        // 官方插件仓库兜底（CI 的 Linux runner 直连官方源）
        gradlePluginPortal()

        // 国内镜像：中国大陆直连 google()/mavenCentral() 经常超时，作为加速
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
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // 华为云综合镜像（实测 ~18MB/s，覆盖 google + central）
        maven("https://repo.huaweicloud.com/repository/maven/")
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/central")
        maven("https://maven.aliyun.com/repository/public")
        google()
        mavenCentral()
    }
}

rootProject.name = "PalmZZU"
include(":app")
