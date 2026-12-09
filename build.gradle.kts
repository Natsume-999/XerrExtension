@file:Suppress("PropertyName", "SpellCheckingInspection")

import io.izzel.taboolib.gradle.*
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    java
    id("io.izzel.taboolib") version "3.0.1"
    kotlin("jvm") version "2.1.0"
}

group = "com.beautiful.xerr.extension"
version = "1.2.0"

taboolib {
    description {
        contributors { name("Beautiful") }
        dependencies {
            name("Xerr")
            name("CraftEngine")
            name("packetevents")
            name("Chemdah").optional(true)
        }
    }
    env { install(Bukkit, Basic) }
    version { taboolib = "6.5.0-9f44116" }
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.tabooproject.org/repository/releases") {
        content { includeGroup("io.izzel.taboolib") }
    }
}

dependencies {
    compileOnly(kotlin("stdlib"))
    compileOnly("io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT")

    // 仅用于编译，不打进插件 JAR。
    compileOnly(fileTree("compile-libs") { include("PacketEvents-*.jar", "PlaceholderAPI-*.jar", "Xerr-*.jar", "Chemdah-api-*.jar") })
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    jvmToolchain(21)
}

tasks {
    withType<Jar>().configureEach {
        from(rootProject.file("LICENSE-GPL-3.0.txt")) { into("META-INF") }
        archiveBaseName.set("XerrExtension")
    }
}

// ---------------------------------------------------------------------------
// 源码 jar（两份）
//
//   1. `XerrExtension-<版本>-sources-annotated.jar`：全注释，维护用
//   2. `XerrExtension-<版本>-sources.jar`         ：注释已剥掉，给服务器用
//
// 两份都只含 `.kt` / `.java` 源文件，不含 `config.yml`、`plugin.yml`、`lang/*.yml`
// 这些配置资源 —— 资源文件跟着打包好的插件走，源码包里不需要再带一份。
// ---------------------------------------------------------------------------

/**
 * 剥掉 Java / Kotlin 源码里的注释，字符串与字符字面量原样保留。
 *
 * 不能用正则：Kotlin 的块注释可以嵌套，字符串里也可能出现 `//`，
 * 正则一剪就会把代码剪坏，所以这里老老实实做一次扫描。
 */
fun stripComments(text: String): String {
    val out = StringBuilder(text.length)
    var i = 0
    val n = text.length

    fun isEscape(pos: Int): Boolean {
        var back = 0
        var k = pos - 1
        while (k >= 0 && text[k] == '\\') {
            back++
            k--
        }
        return back % 2 == 1
    }

    while (i < n) {
        val c = text[i]

        // Kotlin 三引号原始字符串：里面没有转义，直接找结束的三引号
        if (c == '"' && i + 2 < n && text[i + 1] == '"' && text[i + 2] == '"') {
            out.append("\"\"\"")
            i += 3
            while (i < n) {
                if (text[i] == '"' && i + 2 < n && text[i + 1] == '"' && text[i + 2] == '"') {
                    out.append("\"\"\"")
                    i += 3
                    break
                }
                out.append(text[i])
                i++
            }
            continue
        }

        // 普通字符串
        if (c == '"') {
            out.append(c)
            i++
            while (i < n) {
                val ch = text[i]
                if (ch == '\\' && i + 1 < n) {
                    out.append(ch).append(text[i + 1])
                    i += 2
                    continue
                }
                out.append(ch)
                i++
                if (ch == '"') break
            }
            continue
        }

        // 字符字面量
        if (c == '\'') {
            out.append(c)
            i++
            while (i < n) {
                val ch = text[i]
                if (ch == '\\' && i + 1 < n) {
                    out.append(ch).append(text[i + 1])
                    i += 2
                    continue
                }
                out.append(ch)
                i++
                if (ch == '\'') break
            }
            continue
        }

        // 行注释
        if (c == '/' && i + 1 < n && text[i + 1] == '/') {
            while (i < n && text[i] != '\n') i++
            continue
        }

        // 块注释（Kotlin 允许嵌套）
        if (c == '/' && i + 1 < n && text[i + 1] == '*') {
            var depth = 1
            i += 2
            while (i < n && depth > 0) {
                if (text[i] == '/' && i + 1 < n && text[i + 1] == '*') {
                    depth++
                    i += 2
                } else if (text[i] == '*' && i + 1 < n && text[i + 1] == '/') {
                    depth--
                    i += 2
                } else {
                    i++
                }
            }
            continue
        }

        out.append(c)
        i++
    }
    return out.toString()
}

val strippedSourcesDir = layout.buildDirectory.dir("stripped-sources")

val stripSources by tasks.registering {
    val srcDirs = listOf(
        layout.projectDirectory.dir("src/main/kotlin"),
        layout.projectDirectory.dir("src/main/java")
    )
    inputs.files(srcDirs.map { it.asFile }.map { f -> f.walkTopDown().filter { it.isFile }.toList() })
    outputs.dir(strippedSourcesDir)
    doLast {
        val target = strippedSourcesDir.get().asFile
        target.deleteRecursively()
        srcDirs.forEach { dir ->
            val root = dir.asFile
            if (!root.isDirectory) return@forEach
            root.walkTopDown().filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }
                .forEach { file ->
                    val rel = file.relativeTo(root).invariantSeparatorsPath
                    val dest = File(target, rel)
                    dest.parentFile.mkdirs()
                    dest.writeText(stripComments(file.readText()))
                }
        }
    }
}

val sourcesAnnotatedJar by tasks.registering(Jar::class) {
    archiveBaseName.set("XerrExtension")
    archiveClassifier.set("sources-annotated")
    from(layout.projectDirectory.dir("src/main/kotlin"))
    from(layout.projectDirectory.dir("src/main/java"))
    // 源码包里不放任何配置资源
    exclude("config.yml", "plugin.yml", "**/lang/**", "**/*.png", "**/defaults/**")
}

val sourcesStrippedJar by tasks.registering(Jar::class) {
    archiveBaseName.set("XerrExtension")
    archiveClassifier.set("sources")
    from(stripSources)
    exclude("config.yml", "plugin.yml", "**/lang/**", "**/*.png", "**/defaults/**")
}

tasks.named("build") {
    dependsOn(sourcesAnnotatedJar, sourcesStrippedJar)
}