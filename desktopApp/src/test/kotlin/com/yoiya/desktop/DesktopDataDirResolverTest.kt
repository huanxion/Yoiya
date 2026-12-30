package com.yoiya.desktop

import com.yoiya.app.data.LocalDb
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopDataDirResolverTest {

    private fun tempDir(prefix: String): File =
        Files.createTempDirectory(prefix).toFile()

    @Test
    fun portableMarkerTakesPrecedenceWithoutExistingDb() {
        val root = tempDir("yoiya-portable")
        try {
            val installDir = File(root, "portable-app").apply { mkdirs() }
            File(installDir, DesktopDataDirResolver.PORTABLE_MARKER_FILE).createNewFile()
            val localAppData = File(root, "localappdata").apply { mkdirs() }

            val resolved = DesktopDataDirResolver.resolve(
                env = mapOf("LOCALAPPDATA" to localAppData.absolutePath),
                userHome = root.absolutePath,
                workingDir = File(root, "empty-wd").apply { mkdirs() },
                appInstallDirOverride = installDir
            )

            assertEquals(File(installDir, "data").canonicalFile, resolved.canonicalFile)
            assertTrue(resolved.isDirectory)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun devCheckoutDataDirDetectedWhenDbExists() {
        val root = tempDir("yoiya-dev")
        try {
            val devData = File(root, "data").apply { mkdirs() }
            File(devData, LocalDb.DB_FILENAME).writeBytes(byteArrayOf(1))
            val localAppData = File(root, "localappdata").apply { mkdirs() }

            val resolved = DesktopDataDirResolver.resolve(
                env = mapOf("LOCALAPPDATA" to localAppData.absolutePath),
                userHome = root.absolutePath,
                workingDir = root,
                appInstallDirOverride = File(root, "install-dir")
            )

            assertEquals(devData.canonicalFile, resolved.canonicalFile)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun validBootstrapDataRootWithUtf8BomIsUsed() {
        val root = tempDir("yoiya-bootstrap-ok")
        try {
            val localAppData = File(root, "localappdata").apply { mkdirs() }
            val yoiyaMeta = File(localAppData, "Yoiya").apply { mkdirs() }
            val customData = File(root, "D_YoiyaData")
            val installDir = File(root, "Programs/Yoiya").apply { mkdirs() }

            File(yoiyaMeta, DesktopDataDirResolver.DATA_ROOT_BOOTSTRAP_FILE)
                .writeText("\uFEFF${customData.absolutePath}\n", Charsets.UTF_8)

            val resolved = DesktopDataDirResolver.resolve(
                env = mapOf("LOCALAPPDATA" to localAppData.absolutePath),
                userHome = root.absolutePath,
                workingDir = File(root, "wd").apply { mkdirs() },
                appInstallDirOverride = installDir
            )

            assertEquals(customData.canonicalFile, resolved.canonicalFile)
            assertTrue(resolved.isDirectory)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun invalidOrOverlappingBootstrapDataRootFallsBackToDefault() {
        val root = tempDir("yoiya-bootstrap-bad")
        try {
            val localAppData = File(root, "localappdata").apply { mkdirs() }
            val yoiyaMeta = File(localAppData, "Yoiya").apply { mkdirs() }
            val installDir = File(root, "Programs/Yoiya").apply { mkdirs() }
            val defaultExpected = File(yoiyaMeta, "data")
            val bootstrapFile = File(yoiyaMeta, DesktopDataDirResolver.DATA_ROOT_BOOTSTRAP_FILE)

            // 1. Relative path must be rejected
            bootstrapFile.writeText("relative\\path", Charsets.UTF_8)
            val r1 = DesktopDataDirResolver.resolve(
                env = mapOf("LOCALAPPDATA" to localAppData.absolutePath),
                userHome = root.absolutePath,
                workingDir = File(root, "wd").apply { mkdirs() },
                appInstallDirOverride = installDir
            )
            assertEquals(defaultExpected.canonicalFile, r1.canonicalFile)

            // 2. Path inside installDir must be rejected
            bootstrapFile.writeText(File(installDir, "data").absolutePath, Charsets.UTF_8)
            val r2 = DesktopDataDirResolver.resolve(
                env = mapOf("LOCALAPPDATA" to localAppData.absolutePath),
                userHome = root.absolutePath,
                workingDir = File(root, "wd2").apply { mkdirs() },
                appInstallDirOverride = installDir
            )
            assertEquals(defaultExpected.canonicalFile, r2.canonicalFile)

            // 3. Ancestor of installDir must be rejected
            bootstrapFile.writeText(installDir.parentFile.absolutePath, Charsets.UTF_8)
            val r3 = DesktopDataDirResolver.resolve(
                env = mapOf("LOCALAPPDATA" to localAppData.absolutePath),
                userHome = root.absolutePath,
                workingDir = File(root, "wd3").apply { mkdirs() },
                appInstallDirOverride = installDir
            )
            assertEquals(defaultExpected.canonicalFile, r3.canonicalFile)
        } finally {
            root.deleteRecursively()
        }
    }
}
