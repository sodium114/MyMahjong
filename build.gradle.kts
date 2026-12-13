plugins {
    id("fabric-loom")
    val kotlinVersion: String by System.getProperties()
    kotlin("jvm").version(kotlinVersion)
    kotlin("plugin.serialization").version(kotlinVersion)
}

base {
    val minecraftVersion: String by project
    val archivesBaseName: String by project
    archivesName.set("$archivesBaseName-mc$minecraftVersion")
}

val modVersion: String by project
version = modVersion
val mavenGroup: String by project
group = mavenGroup

repositories {
    // 国内加速源：本机到 Maven Central 官方约 300 KB/s，阿里云约 6 MB/s。
    // 找不到的 artifact 会自动回落到后面的官方源。
    if (System.getenv("GITHUB_ACTIONS") != "true") {
        maven(url = "https://maven.aliyun.com/repository/public")
        maven(url = "https://maven.aliyun.com/repository/gradle-plugin")
        maven(url = "https://mirrors.cloud.tencent.com/nexus/repository/maven-public")
    }
    // CottonMC 官方 maven（server.bbkr.space）域名已注销，LibGui 无法再从原址获取。
    // 改用项目内离线镜像 local-maven/，artifact 取自官方发布包的 JiJ，来源见各 .pom 注释。
    maven {
        name = "LocalMirror"
        url = uri("local-maven")
    }
    mavenCentral()
    maven(url = "https://jitpack.io")  //Mahjong4j
    maven(url = "https://maven.shedaniel.me/") //Cloth Config
    maven(url = "https://maven.terraformersmc.com/") //Mod Menu
}

dependencies {
    val minecraftVersion: String by project
    minecraft("com.mojang:minecraft:$minecraftVersion")
    val yarnMappings: String by project
    mappings("net.fabricmc:yarn:$yarnMappings:v2")
    val loaderVersion: String by project
    modImplementation("net.fabricmc:fabric-loader:$loaderVersion")
    val fabricVersion: String by project
    modImplementation("net.fabricmc.fabric-api:fabric-api:$fabricVersion")
    val fabricKotlinVersion: String by project
    modImplementation("net.fabricmc:fabric-language-kotlin:$fabricKotlinVersion")
    // Mahjong4J (https://github.com/mahjong4j/mahjong4j)
    include("com.github.mahjong4j:mahjong4j:0.3.2")?.let { modImplementation(it) }
    // LibGui (https://github.com/cottonmc/libgui)
    val libguiVersion: String by project
    include("io.github.cottonmc:LibGui:$libguiVersion")?.let { modImplementation(it) }
    val clothConfigVersion: String by project
    // Cloth Config API (https://www.curseforge.com/minecraft/mc-mods/cloth-config)
    modApi("me.shedaniel.cloth:cloth-config-fabric:$clothConfigVersion") {
        exclude(group = "net.fabricmc.fabric-api")
    }
    // Mod Menu (https://www.curseforge.com/minecraft/mc-mods/modmenu)
    val modMenuVersion: String by project
    modImplementation("com.terraformersmc:modmenu:$modMenuVersion")

    // 規則邏輯的單元測試。四川麻將的判定/算分是純 Kotlin、不碰 Minecraft 類別，
    // 所以可以直接用 JUnit 跑，不需要開遊戲。
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks {
    val javaVersion = JavaVersion.VERSION_21
    compileJava {
        options.encoding = "UTF-8"
        options.release.set(javaVersion.toString().toInt())
        sourceCompatibility = "$javaVersion"
        targetCompatibility = "$javaVersion"
    }

    test {
        useJUnitPlatform()
        testLogging {
            events("passed", "failed", "skipped")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }

    jar { from("LICENSE") { rename { "${it}_${base.archivesName}" } } }
    processResources {
        inputs.property("version", project.version)
        filesMatching("fabric.mod.json") { expand(mutableMapOf("version" to project.version)) }
    }
    java {
        sourceCompatibility = javaVersion
        targetCompatibility = javaVersion
        withSourcesJar()
    }
}
// Optional standalone voice pack. Replaces the original voice files without changing other sounds.
val voicePack by tasks.registering(Zip::class) {
    archiveFileName.set("MyMahjong-Mandarin-mc1.20.6.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    from("voice-pack/pack.mcmeta")
    from("src/main/resources/assets/mymahjong/sounds/mandarin") {
        into("assets/mymahjong/sounds")
        eachFile {
            if (name.startsWith("discard.")) {
                relativePath = RelativePath(true, "assets", "mymahjong", "sounds", "discard", name.removePrefix("discard."))
            }
        }
    }
}
tasks.assemble { dependsOn(voicePack) }
