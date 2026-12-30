package com.yoiya.desktop

import com.yoiya.app.data.LocalDb
import java.io.File

/**
 * Resolves the Desktop app data directory with strict code/data separation.
 *
 * Priority order:
 * 1. Explicit `YOIYA_DATA_DIR` environment variable override.
 * 2. Portable mode: `.portable` marker file next to the app executable / working dir -> `<portableRoot>/data`.
 * 3. Local dev checkout: `./data` or `../data` already containing `yoiya.db` or legacy `transeasy.db`.
 * 4. Installer bootstrap file: `%LOCALAPPDATA%\Yoiya\data-root.txt` (validated absolute & non-overlapping).
 * 5. Default per-user directory: `%LOCALAPPDATA%\Yoiya\data` (or `~/.yoiya/data`), migrating legacy TransEasy dirs.
 */
object DesktopDataDirResolver {
    const val PORTABLE_MARKER_FILE = ".portable"
    const val DATA_ROOT_BOOTSTRAP_FILE = "data-root.txt"

    fun resolve(
        env: Map<String, String> = System.getenv(),
        userHome: String = System.getProperty("user.home").orEmpty(),
        workingDir: File = File("."),
        appResourcesDir: String? = System.getProperty("compose.application.resources.dir"),
        appInstallDirOverride: File? = null
    ): File {
        val envDataDir = env["YOIYA_DATA_DIR"]?.trim().orEmpty()
        if (envDataDir.isNotEmpty() && isAbsolutePathString(envDataDir)) {
            return File(envDataDir).apply { mkdirs() }
        }

        val installDir = appInstallDirOverride ?: detectInstallDir(appResourcesDir)
        val portableRoot = findPortableRoot(installDir, workingDir)
        if (portableRoot != null) {
            return File(portableRoot, "data").apply { mkdirs() }
        }

        val devCandidates = listOf(
            File(workingDir, "data"),
            File(workingDir, "../data")
        )
        for (c in devCandidates) {
            if (File(c, LocalDb.DB_FILENAME).exists() || File(c, LocalDb.LEGACY_DB_FILENAME).exists()) {
                return runCatching { c.canonicalFile }.getOrElse { c.absoluteFile }
            }
        }

        val localAppData = env["LOCALAPPDATA"]?.trim().orEmpty()
        if (localAppData.isNotEmpty()) {
            val yoiyaRoot = File(localAppData, "Yoiya")
            val bootstrapFile = File(yoiyaRoot, DATA_ROOT_BOOTSTRAP_FILE)
            val customRoot = readValidBootstrapDataDir(bootstrapFile, installDir)
            if (customRoot != null) {
                return customRoot.apply { mkdirs() }
            }

            val yoiyaData = File(yoiyaRoot, "data")
            val legacyRoot = File(localAppData, "TransEasy")
            val legacyData = File(legacyRoot, "data")
            return if (!File(yoiyaData, LocalDb.DB_FILENAME).exists() &&
                File(legacyData, LocalDb.LEGACY_DB_FILENAME).exists()
            ) {
                if (!yoiyaRoot.exists() && runCatching { legacyRoot.renameTo(yoiyaRoot) }.getOrDefault(false)) {
                    yoiyaData
                } else {
                    legacyData
                }
            } else {
                yoiyaData.apply { mkdirs() }
            }
        }

        val yoiyaRoot = File(userHome, ".yoiya")
        val yoiyaData = File(yoiyaRoot, "data")
        val legacyRoot = File(userHome, ".transeasy")
        val legacyData = File(legacyRoot, "data")
        return if (!File(yoiyaData, LocalDb.DB_FILENAME).exists() &&
            File(legacyData, LocalDb.LEGACY_DB_FILENAME).exists()
        ) {
            if (!yoiyaRoot.exists() && runCatching { legacyRoot.renameTo(yoiyaRoot) }.getOrDefault(false)) {
                yoiyaData
            } else {
                legacyData
            }
        } else {
            yoiyaData.apply { mkdirs() }
        }
    }

    internal fun detectInstallDir(appResourcesDir: String?): File? {
        val raw = appResourcesDir?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val resDir = File(raw)
        // Compose Desktop jpackage layout: <installDir>/app/resources
        val parent = resDir.parentFile ?: return null
        return if (parent.name.equals("app", ignoreCase = true) && parent.parentFile != null) {
            parent.parentFile
        } else {
            parent
        }
    }

    internal fun findPortableRoot(installDir: File?, workingDir: File): File? {
        val candidates = buildList {
            if (installDir != null) add(installDir)
            add(workingDir)
        }
        for (dir in candidates) {
            if (File(dir, PORTABLE_MARKER_FILE).isFile) {
                return runCatching { dir.canonicalFile }.getOrElse { dir.absoluteFile }
            }
        }
        return null
    }

    internal fun readValidBootstrapDataDir(bootstrapFile: File, installDir: File?): File? {
        if (!bootstrapFile.isFile) return null
        val rawLine = runCatching {
            bootstrapFile.readText(Charsets.UTF_8)
                .removePrefix("\uFEFF")
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
        }.getOrNull() ?: return null

        val cleaned = rawLine.trimEnd('\\', '/').ifEmpty { rawLine }
        if (!isAbsolutePathString(cleaned)) {
            System.err.println("[Yoiya] Ignoring non-absolute data-root.txt path: $rawLine")
            return null
        }

        val candidate = File(cleaned)
        if (installDir != null && pathsOverlap(candidate, installDir)) {
            System.err.println(
                "[Yoiya] Ignoring data-root.txt path overlapping install directory: $rawLine (installDir=${installDir.absolutePath})"
            )
            return null
        }
        return candidate
    }

    internal fun isAbsolutePathString(path: String): Boolean {
        if (path.length >= 3 && path[0].isLetter() && path[1] == ':' && (path[2] == '\\' || path[2] == '/')) {
            return true
        }
        if (path.startsWith("\\\\") && path.length >= 4) {
            return true
        }
        return path.startsWith("/")
    }

    internal fun pathsOverlap(a: File, b: File): Boolean {
        val normA = normalizeForComparison(a)
        val normB = normalizeForComparison(b)
        if (normA == normB) return true
        val prefixA = if (normA.endsWith("\\")) normA else "$normA\\"
        val prefixB = if (normB.endsWith("\\")) normB else "$normB\\"
        return normA.startsWith(prefixB) || normB.startsWith(prefixA)
    }

    private fun normalizeForComparison(file: File): String {
        val raw = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
        return raw.replace('/', '\\').trimEnd('\\').lowercase()
    }
}
