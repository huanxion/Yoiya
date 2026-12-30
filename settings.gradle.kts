pluginManagement {
    val useMirrors = !System.getenv("CI").equals("true", ignoreCase = true) &&
        !System.getenv("GITHUB_ACTIONS").equals("true", ignoreCase = true)
    repositories {
        if (useMirrors) {
            maven { url = uri("https://maven.aliyun.com/repository/google") }
            maven { url = uri("https://maven.aliyun.com/repository/public") }
            maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
        }
        maven { url = uri("https://maven.pkg.jetbrains.space/public/p/compose/dev") }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
val isCi = System.getenv("CI").equals("true", ignoreCase = true) ||
    System.getenv("GITHUB_ACTIONS").equals("true", ignoreCase = true)

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (!isCi) {
            maven { url = uri("https://maven.aliyun.com/repository/google") }
            maven { url = uri("https://maven.aliyun.com/repository/public") }
        }
        maven { url = uri("https://maven.pkg.jetbrains.space/public/p/compose/dev") }
        google()
        mavenCentral()
        maven { url = uri("https://maven.scijava.org/content/repositories/public/") }
    }
}

rootProject.name = "Yoiya"
include(":shared", ":app", ":desktopApp")
