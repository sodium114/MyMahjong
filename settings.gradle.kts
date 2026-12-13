pluginManagement {
    repositories {
        // 国内加速源：Kotlin 插件从 Gradle Plugin Portal 官方源拉取较慢，阿里云有镜像。
        // fabric-loom 仍从 maven.fabricmc.net 取（含 1.6-SNAPSHOT）。
        if (System.getenv("GITHUB_ACTIONS") != "true") {
            maven(url = "https://maven.aliyun.com/repository/gradle-plugin")
            maven(url = "https://maven.aliyun.com/repository/public")
        }
        maven("https://maven.fabricmc.net") { name = "Fabric" }
        gradlePluginPortal()
    }
    plugins {
        val loomVersion: String by settings
        id("fabric-loom").version(loomVersion)
        val kotlinVersion: String by System.getProperties()
        kotlin("jvm").version(kotlinVersion)
    }
}