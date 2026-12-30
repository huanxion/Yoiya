import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.library")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        val commonMain by getting {
            dependencies {
                api(compose.runtime)
                api(compose.foundation)
                api(compose.material3)
                api(compose.materialIconsExtended)
                api(compose.ui)
                implementation(compose.components.resources)

                api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
                implementation("com.materialkolor:material-kolor:2.0.2")
                implementation("io.coil-kt.coil3:coil-compose:3.0.4")
                implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")

                api("com.squareup.okhttp3:okhttp:4.12.0")
                api("org.jsoup:jsoup:1.18.3")
                api("com.google.code.gson:gson:2.11.0")
                api("com.atilika.kuromoji:kuromoji-ipadic:0.9.0")
                compileOnly("com.github.luben:zstd-jni:1.5.6-6")
            }
        }
        val androidMain by getting {
            dependencies {
                api("androidx.core:core-ktx:1.15.0")
                api("androidx.activity:activity-compose:1.9.3")
                api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
                api("com.github.luben:zstd-jni:1.5.6-6@aar")
            }
        }
        val desktopMain by getting {
            dependencies {
                api(compose.desktop.currentOs)
                api("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
                api("org.xerial:sqlite-jdbc:3.47.1.0")
                api("com.github.luben:zstd-jni:1.5.6-6")
                api("io.github.kevinnzou:compose-webview-multiplatform:1.9.40")
                implementation("net.java.dev.jna:jna:5.14.0")
                implementation("net.java.dev.jna:jna-platform:5.14.0")
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}

android {
    namespace = "com.yoiya.shared"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets["main"].resources.srcDirs("src/commonMain/resources")
}
