import com.android.build.api.variant.FilterConfiguration
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

val yoiyaVersionName = (
    findProperty("yoiyaVersionName")
        ?: findProperty("yoiya.versionName")
        ?: "1.0.0"
    ).toString().trim()

val yoiyaVersionCode = (
    findProperty("yoiyaVersionCode")
        ?: findProperty("yoiya.versionCode")
        ?: "1"
    ).toString().trim().toIntOrNull() ?: 1

val enableAbiSplit = (findProperty("yoiyaSplitAbi") ?: "false")
    .toString()
    .equals("true", ignoreCase = true)

val releaseSigningProps = Properties().apply {
    val propsFile = rootProject.file("keystore.properties")
    if (propsFile.isFile) {
        propsFile.inputStream().use { load(it) }
    }
}

val ksStoreFile = (
    releaseSigningProps.getProperty("storeFile")
        ?: System.getenv("ANDROID_KEYSTORE_PATH")
    )?.trim().orEmpty()
val ksStorePassword = (
    releaseSigningProps.getProperty("storePassword")
        ?: System.getenv("ANDROID_KEYSTORE_PASSWORD")
    )?.trim().orEmpty()
val ksKeyAlias = (
    releaseSigningProps.getProperty("keyAlias")
        ?: System.getenv("ANDROID_KEY_ALIAS")
    )?.trim().orEmpty()
val ksKeyPassword = (
    releaseSigningProps.getProperty("keyPassword")
        ?: System.getenv("ANDROID_KEY_PASSWORD")
    )?.trim().orEmpty()

val resolvedKeystoreFile = if (ksStoreFile.isNotEmpty()) rootProject.file(ksStoreFile) else null
val hasReleaseSigning = resolvedKeystoreFile != null &&
    resolvedKeystoreFile.isFile &&
    ksStorePassword.isNotEmpty() &&
    ksKeyAlias.isNotEmpty() &&
    ksKeyPassword.isNotEmpty()

val abiVersionCodes = mapOf(
    "armeabi-v7a" to 2,
    "arm64-v8a" to 3,
    "x86_64" to 4
)

android {
    namespace = "com.yoiya.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.yoiya.app"
        minSdk = 26
        targetSdk = 35
        versionCode = yoiyaVersionCode
        versionName = yoiyaVersionName

        if (!enableAbiSplit) {
            ndk {
                abiFilters += listOf("arm64-v8a")
            }
        }
    }

    if (enableAbiSplit) {
        splits {
            abi {
                isEnable = true
                reset()
                include("arm64-v8a", "armeabi-v7a", "x86_64")
                isUniversalApk = false
            }
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = resolvedKeystoreFile
                storePassword = ksStorePassword
                keyAlias = ksKeyAlias
                keyPassword = ksKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            isDebuggable = true
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            isDebuggable = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                logger.warn(
                    "[Yoiya] Release keystore not configured (keystore.properties or ANDROID_KEYSTORE_* env vars). " +
                        "Falling back to debug signing."
                )
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += listOf(
                "META-INF/INDEX.LIST",
                "META-INF/io.netty.versions.properties",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/LICENSE.md",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/NOTICE.md",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "META-INF/*.kotlin_module",
                "META-INF/CONTRIBUTORS.md",
                "META-INF/README.md",
                "META-INF/CHANGES",
                "META-INF/ASL-2.0.txt",
                "META-INF/LGPL-3.0.txt",
                "CONTRIBUTORS.md"
            )
            // Keep kuromoji binary dictionaries intact
            pickFirsts += listOf("META-INF/services/**")
        }
        jniLibs {
            useLegacyPackaging = true
        }
    }

    androidResources {
        noCompress += listOf("dat", "gz")
    }
}

if (enableAbiSplit) {
    androidComponents {
        onVariants { variant ->
            variant.outputs.forEach { output ->
                val abi = output.filters.find { it.filterType == FilterConfiguration.FilterType.ABI }?.identifier
                val offset = abiVersionCodes[abi] ?: 0
                if (offset > 0) {
                    output.versionCode.set(yoiyaVersionCode * 10 + offset)
                }
            }
        }
    }
}

dependencies {
    implementation(project(":shared"))

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Native ZSTD decompression for Fushi v3 blobs
    implementation("com.github.luben:zstd-jni:1.5.6-6@aar")
    implementation("org.slf4j:slf4j-nop:2.0.13")
}
