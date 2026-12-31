plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

val yoiyaVersionName = (
    findProperty("yoiyaVersionName")
        ?: findProperty("yoiya.versionName")
        ?: "1.0.0"
    ).toString().trim()

val desktopPackageVersion = yoiyaVersionName
    .substringBefore("-")
    .split(".")
    .let { parts ->
        val major = (parts.getOrNull(0)?.toIntOrNull() ?: 1).coerceAtLeast(1)
        val minor = (parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceAtLeast(0)
        val patch = (parts.getOrNull(2)?.toIntOrNull() ?: 0).coerceAtLeast(0)
        "$major.$minor.$patch"
    }

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation("org.slf4j:slf4j-nop:2.0.13")
    implementation("net.java.dev.jna:jna:5.14.0")
    implementation("net.java.dev.jna:jna-platform:5.14.0")

    testImplementation(kotlin("test"))
}

compose.desktop {
    application {
        mainClass = "com.yoiya.desktop.MainKt"
        jvmArgs(
            "-Djava.net.useSystemProxies=true",
            "--add-opens", "java.desktop/sun.awt=ALL-UNNAMED",
            "--add-opens", "java.desktop/java.awt.peer=ALL-UNNAMED"
        )
        nativeDistributions {
            packageName = "Yoiya"
            packageVersion = desktopPackageVersion
            description = "Yoiya - Japanese lyrics translation and offline dictionary workbench"
            vendor = "Yoiya"
            // jlink 按需裁剪：suggestRuntimeModules 结果 + 方案要求模块
            // + jdk.localedata(中/日 Locale 数据) + jdk.charsets(GBK/Shift_JIS 等歌词站点编码) + jdk.zipfs
            modules(
                "java.base", "java.desktop", "java.logging", "java.management", "java.naming",
                "java.net.http", "java.prefs", "java.sql", "java.xml", "java.instrument",
                "jdk.crypto.ec", "jdk.unsupported", "jdk.httpserver",
                "jdk.localedata", "jdk.charsets", "jdk.zipfs"
            )
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
            windows {
                iconFile.set(project.layout.projectDirectory.file("resources/windows/yoiya.ico"))
                menuGroup = "Yoiya"
                perUserInstall = true
            }
        }
    }
}
