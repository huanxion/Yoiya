package com.yoiya.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yoiya.app.backup.BackupCategory
import com.yoiya.app.backup.BackupExportOptions
import com.yoiya.app.backup.BackupInspectResult
import com.yoiya.app.backup.RestorePointInfo
import com.yoiya.app.sync.SyncBackendType
import com.yoiya.app.sync.SyncConfig
import com.yoiya.app.sync.SyncDiffPreview
import com.yoiya.ui.components.AdaptiveSettingRow
import com.yoiya.ui.components.ExpressiveCard
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveProgressBar
import com.yoiya.ui.components.ExpressiveSegmentedControl
import com.yoiya.ui.components.ExpressiveSwitch
import com.yoiya.ui.components.ExpressiveTextField
import com.yoiya.ui.components.ExpressiveTogglePill
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.components.SettingSwitchRow
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.DesktopVerticalScrollbar
import com.yoiya.ui.platform.PickedBinaryFile
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.getLanUrls
import com.yoiya.ui.platform.rememberBinaryFilePicker
import com.yoiya.ui.platform.rememberBinaryFileSaver
import com.yoiya.ui.state.AppStore
import com.yoiya.ui.theme.YoiyaBorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Stable
class SyncBackupUiState {
    var config by mutableStateOf(SyncConfig())
    var loaded by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var statusText by mutableStateOf("")
    var progressRatio by mutableStateOf(0f)

    var pairPinInput by mutableStateOf("")
    var lanRunning by mutableStateOf(false)
    var lanUrls by mutableStateOf<List<String>>(emptyList())
    var activeHostPin by mutableStateOf<String?>(null)

    var exportCategories by mutableStateOf(
        setOf(
            BackupCategory.PROJECTS,
            BackupCategory.REFERENCES,
            BackupCategory.VOCAB_PROGRESS,
            BackupCategory.SETTINGS
        )
    )
    var exportIncludeSecrets by mutableStateOf(false)

    var pendingImportFile by mutableStateOf<PickedBinaryFile?>(null)
    var pendingImportInspect by mutableStateOf<BackupInspectResult?>(null)

    var diffPreview by mutableStateOf<SyncDiffPreview?>(null)
    var showRestorePointsDialog by mutableStateOf(false)
    var restorePoints by mutableStateOf<List<RestorePointInfo>>(emptyList())
}

@Composable
fun SyncBackupSettingsSection(
    store: AppStore,
    isCompact: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val scope = rememberCoroutineScope()
    val state = remember { SyncBackupUiState() }
    val scrollState = rememberScrollState()

    fun persistConfig(next: SyncConfig) {
        state.config = next
        scope.launch {
            runCatching { store.repository.saveSyncConfig(next) }
        }
    }

    LaunchedEffect(Unit) {
        val loadedCfg = store.repository.getSyncConfig()
        state.config = loadedCfg
        state.lanRunning = store.repository.isLanHostRunning()
        state.activeHostPin = store.repository.currentLanPairingPin()
        val p = if (state.lanRunning && store.repository.lanHostBoundPort() > 0) {
            store.repository.lanHostBoundPort()
        } else loadedCfg.lanServerPort
        state.lanUrls = withContext(Dispatchers.IO) { getLanUrls(p) }
        state.restorePoints = runCatching { store.repository.listRestorePoints() }.getOrDefault(emptyList())
        state.loaded = true
    }

    val saveBackupFile = rememberBinaryFileSaver { savedName, error ->
        if (error != null) {
            store.notify("导出备份失败：$error")
        } else if (savedName != null) {
            store.notify("已保存备份：$savedName")
        }
    }

    val pickBackupFile = rememberBinaryFilePicker(
        mimeTypes = listOf("application/zip", "application/octet-stream", "*/*"),
        extensions = listOf("zip"),
        tmpDir = store.repository.localDb.tmpDir
    ) { picked, error ->
        if (error != null) {
            store.notify("读取备份文件失败：$error")
            return@rememberBinaryFilePicker
        }
        val f = picked ?: return@rememberBinaryFilePicker
        scope.launch {
            try {
                val inspected = store.repository.inspectBackup(f.file)
                state.pendingImportFile = f
                state.pendingImportInspect = inspected
            } catch (err: Throwable) {
                if (f.isTempCopy) runCatching { f.file.delete() }
                store.notify("无法识别备份包：${err.message}")
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SyncMethodCard(
                store = store,
                state = state,
                isCompact = isCompact,
                onConfigChange = ::persistConfig
            )

            LanHostServerCard(
                store = store,
                state = state,
                isCompact = isCompact,
                onConfigChange = ::persistConfig
            )

            SyncOptionsCard(
                store = store,
                state = state,
                isCompact = isCompact,
                onConfigChange = ::persistConfig
            )

            LocalBackupCard(
                store = store,
                state = state,
                isCompact = isCompact,
                onExportClick = {
                    if (state.busy) return@LocalBackupCard
                    if (state.exportCategories.isEmpty()) {
                        store.notify("请至少选择一个备份类别")
                        return@LocalBackupCard
                    }
                    state.busy = true
                    scope.launch {
                        try {
                            val ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                            val suggested = "Yoiya-backup-$ts.yybackup.zip"
                            val tmpZip = File(store.repository.localDb.tmpDir, suggested)
                            val opts = BackupExportOptions(
                                categories = state.exportCategories,
                                includeSecrets = state.exportIncludeSecrets
                            )
                            val res = store.repository.exportBackup(tmpZip, opts) { p ->
                                scope.launch {
                                    state.progressRatio = p.progress / 100f
                                    state.statusText = p.message
                                }
                            }
                            state.statusText = "备份已生成（${formatBytesCompact(res.sizeBytes)}）"
                            saveBackupFile(suggested, "application/zip", res.file, true)
                        } catch (err: Throwable) {
                            store.notify("导出失败：${err.message}")
                            state.statusText = "导出失败：${err.message}"
                        } finally {
                            state.busy = false
                        }
                    }
                },
                onImportClick = { pickBackupFile() }
            )

            RestorePointsAndStorageCard(
                store = store,
                state = state,
                onOpenPoints = {
                    scope.launch {
                        state.restorePoints = runCatching { store.repository.listRestorePoints() }.getOrDefault(emptyList())
                        state.showRestorePointsDialog = true
                    }
                },
                onCreateSnapshot = {
                    if (state.busy) return@RestorePointsAndStorageCard
                    state.busy = true
                    scope.launch {
                        try {
                            store.repository.createRestorePoint("manual", "手动快照")
                            state.restorePoints = store.repository.listRestorePoints()
                            store.notify("已创建手动还原点")
                        } catch (err: Throwable) {
                            store.notify("创建还原点失败：${err.message}")
                        } finally {
                            state.busy = false
                        }
                    }
                }
            )
        }

        if (!isCompact) {
            DesktopVerticalScrollbar(scrollState)
        }
    }

    val pendingFile = state.pendingImportFile
    val pendingInspect = state.pendingImportInspect
    if (pendingFile != null && pendingInspect != null) {
        BackupImportConfirmDialog(
            inspected = pendingInspect,
            fileName = pendingFile.displayName,
            busy = state.busy,
            onDismiss = {
                if (pendingFile.isTempCopy) runCatching { pendingFile.file.delete() }
                state.pendingImportFile = null
                state.pendingImportInspect = null
            },
            onMerge = { policy ->
                state.busy = true
                scope.launch {
                    try {
                        val res = store.repository.restoreBackupMerge(pendingFile.file, conflictPolicy = policy) { p ->
                            scope.launch {
                                state.progressRatio = p.progress / 100f
                                state.statusText = p.message
                            }
                        }
                        store.refreshProjects(bumpCoverRevision = true)
                        store.refreshAiHistoryAsync()
                        store.refreshDictSettingsAsync(forceRefresh = true)
                        store.ensureDictStylesLoaded(forceRefresh = true)
                        store.notify("合并完成：项目 +${res.projectsImported} / 参考 +${res.referencesImported} / 词典 +${res.dictsImported}")
                    } catch (err: Throwable) {
                        store.notify("合并导入失败：${err.message}")
                    } finally {
                        if (pendingFile.isTempCopy) runCatching { pendingFile.file.delete() }
                        state.pendingImportFile = null
                        state.pendingImportInspect = null
                        state.busy = false
                    }
                }
            },
            onOverwrite = {
                state.busy = true
                scope.launch {
                    try {
                        val res = store.repository.restoreBackupOverwrite(pendingFile.file) { p ->
                            scope.launch {
                                state.progressRatio = p.progress / 100f
                                state.statusText = p.message
                            }
                        }
                        state.config = store.repository.getSyncConfig()
                        store.refreshProjects(bumpCoverRevision = true)
                        store.refreshAiHistoryAsync()
                        store.refreshDictSettingsAsync(forceRefresh = true)
                        store.ensureDictStylesLoaded(forceRefresh = true)
                        store.notify("覆盖恢复完成（已自动保本机同步配置，词典 +${res.dictsImported}）")
                    } catch (err: Throwable) {
                        store.notify("覆盖恢复失败：${err.message}")
                    } finally {
                        if (pendingFile.isTempCopy) runCatching { pendingFile.file.delete() }
                        state.pendingImportFile = null
                        state.pendingImportInspect = null
                        state.busy = false
                    }
                }
            }
        )
    }

    val preview = state.diffPreview
    if (preview != null) {
        SyncCompareDialog(
            preview = preview,
            busy = state.busy,
            onDismiss = { state.diffPreview = null },
            onExecute = { overrides ->
                state.diffPreview = null
                state.busy = true
                scope.launch {
                    try {
                        val report = store.repository.runSync(overrides = overrides) { p ->
                            scope.launch {
                                state.statusText = p.message
                                state.progressRatio = if (p.total > 0) p.current.toFloat() / p.total else 0f
                            }
                        }
                        state.config = store.repository.getSyncConfig()
                        if (report.hasChanges) {
                            store.refreshProjects(bumpCoverRevision = true)
                            store.refreshAiHistoryAsync()
                            if (report.dictsPulled > 0) {
                                store.refreshDictSettingsAsync(forceRefresh = true)
                                store.ensureDictStylesLoaded(forceRefresh = true)
                            }
                        }
                        store.notify(report.summaryLine())
                    } catch (err: Throwable) {
                        store.notify("同步失败：${err.message}")
                    } finally {
                        state.busy = false
                    }
                }
            }
        )
    }

    if (state.showRestorePointsDialog) {
        RestorePointsDialog(
            points = state.restorePoints,
            busy = state.busy,
            onDismiss = { state.showRestorePointsDialog = false },
            onCreateNow = {
                state.busy = true
                scope.launch {
                    try {
                        store.repository.createRestorePoint("manual", "手动快照")
                        state.restorePoints = store.repository.listRestorePoints()
                        store.notify("已创建快照")
                    } catch (err: Throwable) {
                        store.notify("创建失败：${err.message}")
                    } finally {
                        state.busy = false
                    }
                }
            },
            onRollback = { ptId ->
                state.busy = true
                scope.launch {
                    try {
                        store.repository.rollbackToRestorePoint(ptId)
                        state.restorePoints = store.repository.listRestorePoints()
                        store.refreshProjects(bumpCoverRevision = true)
                        store.refreshAiHistoryAsync()
                        store.refreshDictSettingsAsync(forceRefresh = true)
                        store.notify("已回滚到还原点 $ptId")
                    } catch (err: Throwable) {
                        store.notify("回滚失败：${err.message}")
                    } finally {
                        state.busy = false
                    }
                }
            },
            onDelete = { ptId ->
                scope.launch {
                    runCatching { store.repository.deleteRestorePoint(ptId) }
                    state.restorePoints = runCatching { store.repository.listRestorePoints() }.getOrDefault(emptyList())
                }
            }
        )
    }
}

@Composable
private fun SyncMethodCard(
    store: AppStore,
    state: SyncBackupUiState,
    isCompact: Boolean,
    onConfigChange: (SyncConfig) -> Unit
) {
    val scope = rememberCoroutineScope()
    val cfg = state.config
    ExpressiveCard(modifier = Modifier.widthIn(max = 860.dp).fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(LucideIcons.RefreshCw, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    "同步方式",
                    fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                    fontSize = 17.sp
                )
            }

            ExpressiveSegmentedControl(
                options = SyncBackendType.entries.map { it to it.label },
                selected = cfg.backendType,
                onSelect = { onConfigChange(cfg.copy(backendType = it)) },
                scrollable = isCompact,
                fullWidth = false,
                height = 36.dp
            )

            ExpressiveTextField(
                value = cfg.deviceName,
                onValueChange = { onConfigChange(cfg.copy(deviceName = it)) },
                placeholder = "本设备名称（用于冲突副本标记）",
                modifier = Modifier.fillMaxWidth()
            )

            when (cfg.backendType) {
                SyncBackendType.NONE -> {
                    Text(
                        "当前未启用云端或局域网同步。选择 WebDAV、S3 / Cloudflare R2 或局域网互联即可跨设备同步项目与词典。",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SyncBackendType.WEBDAV -> {
                    ExpressiveTextField(
                        value = cfg.webdavUrl,
                        onValueChange = { onConfigChange(cfg.copy(webdavUrl = it)) },
                        placeholder = "WebDAV 地址（如 https://dav.jianguoyun.com/dav）",
                        modifier = Modifier.fillMaxWidth()
                    )
                    ExpressiveTextField(
                        value = cfg.webdavUsername,
                        onValueChange = { onConfigChange(cfg.copy(webdavUsername = it)) },
                        placeholder = "用户名",
                        modifier = Modifier.fillMaxWidth()
                    )
                    ExpressiveTextField(
                        value = cfg.webdavPassword,
                        onValueChange = { onConfigChange(cfg.copy(webdavPassword = it)) },
                        placeholder = "密码 / 应用授权码",
                        modifier = Modifier.fillMaxWidth()
                    )
                    ExpressiveTextField(
                        value = cfg.webdavRootPath,
                        onValueChange = { onConfigChange(cfg.copy(webdavRootPath = it)) },
                        placeholder = "同步子目录（默认 yoiya-sync）",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                SyncBackendType.S3 -> {
                    ExpressiveTextField(
                        value = cfg.s3Endpoint,
                        onValueChange = { onConfigChange(cfg.copy(s3Endpoint = it)) },
                        placeholder = "Endpoint（如 https://<account>.r2.cloudflarestorage.com）",
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExpressiveTextField(
                            value = cfg.s3Bucket,
                            onValueChange = { onConfigChange(cfg.copy(s3Bucket = it)) },
                            placeholder = "Bucket 名称",
                            modifier = Modifier.weight(1f)
                        )
                        ExpressiveTextField(
                            value = cfg.s3Region,
                            onValueChange = { onConfigChange(cfg.copy(s3Region = it)) },
                            placeholder = "Region（R2 填 auto）",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    ExpressiveTextField(
                        value = cfg.s3AccessKey,
                        onValueChange = { onConfigChange(cfg.copy(s3AccessKey = it)) },
                        placeholder = "Access Key ID",
                        modifier = Modifier.fillMaxWidth()
                    )
                    ExpressiveTextField(
                        value = cfg.s3SecretKey,
                        onValueChange = { onConfigChange(cfg.copy(s3SecretKey = it)) },
                        placeholder = "Secret Access Key",
                        modifier = Modifier.fillMaxWidth()
                    )
                    ExpressiveTextField(
                        value = cfg.s3Prefix,
                        onValueChange = { onConfigChange(cfg.copy(s3Prefix = it)) },
                        placeholder = "前缀目录（默认 yoiya-sync）",
                        modifier = Modifier.fillMaxWidth()
                    )
                    SettingSwitchRow(
                        title = "Path-Style 路径风格",
                        subtitle = "Cloudflare R2 / MinIO 建议开启；部分云 OSS 需关闭",
                        checked = cfg.s3PathStyle,
                        onCheckedChange = { onConfigChange(cfg.copy(s3PathStyle = it)) }
                    )
                }
                SyncBackendType.LAN -> {
                    ExpressiveTextField(
                        value = cfg.lanHostUrl,
                        onValueChange = { onConfigChange(cfg.copy(lanHostUrl = it)) },
                        placeholder = "局域网主机地址（如 http://192.168.1.10:3457）",
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExpressiveTextField(
                            value = state.pairPinInput,
                            onValueChange = { state.pairPinInput = it },
                            placeholder = "输入主机 6 位配对码",
                            modifier = Modifier.weight(1f)
                        )
                        ExpressiveTonalButton(
                            text = "配对",
                            height = 36.dp,
                            enabled = !state.busy && cfg.lanHostUrl.isNotBlank() && state.pairPinInput.isNotBlank(),
                            onClick = {
                                state.busy = true
                                scope.launch {
                                    try {
                                        val peer = store.repository.pairLanHost(cfg.lanHostUrl, state.pairPinInput)
                                        onConfigChange(
                                            cfg.copy(
                                                lanAuthToken = peer.token,
                                                lanHostName = peer.deviceName
                                            )
                                        )
                                        state.pairPinInput = ""
                                        store.notify("已配对主机：${peer.deviceName}")
                                    } catch (err: Throwable) {
                                        store.notify("配对失败：${err.message}")
                                    } finally {
                                        state.busy = false
                                    }
                                }
                            }
                        )
                    }
                    if (cfg.lanAuthToken.isNotBlank()) {
                        Text(
                            "已配对：${cfg.lanHostName.ifBlank { cfg.lanHostUrl }}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (cfg.backendType != SyncBackendType.NONE) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExpressiveOutlinedButton(
                        text = "测试连接",
                        height = 36.dp,
                        enabled = !state.busy,
                        onClick = {
                            state.busy = true
                            scope.launch {
                                try {
                                    store.repository.saveSyncConfig(cfg)
                                    val msg = store.repository.testSyncConnection(cfg)
                                    store.notify(msg)
                                    state.statusText = msg
                                } catch (err: Throwable) {
                                    store.notify("连接失败：${err.message}")
                                    state.statusText = "连接失败：${err.message}"
                                } finally {
                                    state.busy = false
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun LanHostServerCard(
    store: AppStore,
    state: SyncBackupUiState,
    isCompact: Boolean,
    onConfigChange: (SyncConfig) -> Unit
) {
    val scope = rememberCoroutineScope()
    val cfg = state.config
    ExpressiveCard(modifier = Modifier.widthIn(max = 860.dp).fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(LucideIcons.Smartphone, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    "本机局域网主机",
                    fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
            SettingSwitchRow(
                title = "启用局域网同步主机",
                subtitle = "让同一 Wi-Fi 下的手机/电脑免流量直传项目与百 MB 词典库",
                checked = state.lanRunning || cfg.lanServerEnabled,
                onCheckedChange = { enable ->
                    scope.launch {
                        try {
                            if (enable) {
                                val bound = withContext(Dispatchers.IO) {
                                    store.repository.startLanHostServer(cfg.lanServerPort)
                                }
                                state.lanRunning = true
                                state.activeHostPin = store.repository.currentLanPairingPin()
                                state.lanUrls = withContext(Dispatchers.IO) { getLanUrls(bound) }
                                onConfigChange(cfg.copy(lanServerEnabled = true))
                                store.notify("局域网主机已启动（端口 $bound）")
                            } else {
                                store.repository.stopLanHostServer()
                                state.lanRunning = false
                                onConfigChange(cfg.copy(lanServerEnabled = false))
                                store.notify("局域网主机已停止")
                            }
                        } catch (err: Throwable) {
                            store.notify("启动主机失败：${err.message}")
                        }
                    }
                }
            )
            if (state.lanRunning) {
                state.lanUrls.forEach { url ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = url,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                AdaptiveSettingRow(
                    title = "一次性配对码（5 分钟有效）",
                    subtitle = "已配对设备：${cfg.pairedPeers.size} 台",
                    isCompact = isCompact
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            state.activeHostPin ?: "------",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        ExpressiveTonalButton(
                            text = "刷新配对码",
                            height = 36.dp,
                            onClick = { state.activeHostPin = store.repository.generateLanPairingPin() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncOptionsCard(
    store: AppStore,
    state: SyncBackupUiState,
    isCompact: Boolean,
    onConfigChange: (SyncConfig) -> Unit
) {
    val scope = rememberCoroutineScope()
    val cfg = state.config
    ExpressiveCard(modifier = Modifier.widthIn(max = 860.dp).fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "同步内容与操作",
                fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                fontSize = 17.sp
            )
            SettingSwitchRow(
                title = "同步翻译项目",
                subtitle = "双端并发编辑自动保留冲突副本，绝不丢失译文",
                checked = cfg.syncProjects,
                onCheckedChange = { onConfigChange(cfg.copy(syncProjects = it)) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = YoiyaBorder.HairlineAlpha))
            SettingSwitchRow(
                title = "同步参考歌词库",
                subtitle = "含注音与本地封面图自动去重补齐",
                checked = cfg.syncReferences,
                onCheckedChange = { onConfigChange(cfg.copy(syncReferences = it)) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = YoiyaBorder.HairlineAlpha))
            SettingSwitchRow(
                title = "同步设置与生词本",
                subtitle = "仅同步可移植偏好，API 密钥永不出境",
                checked = cfg.syncSettingsAndVocab,
                onCheckedChange = { onConfigChange(cfg.copy(syncSettingsAndVocab = it)) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = YoiyaBorder.HairlineAlpha))
            SettingSwitchRow(
                title = "同步词典库（大文件）",
                subtitle = "通过预编译 .yydict.zip 与 MD5 校验按需双向镜像",
                checked = cfg.syncDictionaries,
                onCheckedChange = { onConfigChange(cfg.copy(syncDictionaries = it)) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = YoiyaBorder.HairlineAlpha))
            SettingSwitchRow(
                title = "启动时自动同步",
                subtitle = "后台静默增量同步，不阻塞首屏",
                checked = cfg.autoSyncEnabled,
                onCheckedChange = { onConfigChange(cfg.copy(autoSyncEnabled = it)) }
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExpressiveFilledButton(
                    text = if (state.busy) "处理中…" else "立即同步",
                    height = 36.dp,
                    enabled = !state.busy && cfg.backendType != SyncBackendType.NONE,
                    onClick = {
                        state.busy = true
                        scope.launch {
                            try {
                                store.repository.saveSyncConfig(cfg)
                                val report = store.repository.runSync { p ->
                                    scope.launch {
                                        state.statusText = p.message
                                        state.progressRatio = if (p.total > 0) p.current.toFloat() / p.total else 0f
                                    }
                                }
                                state.config = store.repository.getSyncConfig()
                                if (report.hasChanges) {
                                    store.refreshProjects(bumpCoverRevision = true)
                                    store.refreshAiHistoryAsync()
                                    if (report.dictsPulled > 0) {
                                        store.refreshDictSettingsAsync(forceRefresh = true)
                                        store.ensureDictStylesLoaded(forceRefresh = true)
                                    }
                                }
                                store.notify(report.summaryLine())
                            } catch (err: Throwable) {
                                store.notify("同步失败：${err.message}")
                                state.statusText = "同步失败：${err.message}"
                            } finally {
                                state.busy = false
                            }
                        }
                    }
                )
                ExpressiveOutlinedButton(
                    text = "同步对比",
                    height = 36.dp,
                    enabled = !state.busy && cfg.backendType != SyncBackendType.NONE,
                    onClick = {
                        state.busy = true
                        scope.launch {
                            try {
                                store.repository.saveSyncConfig(cfg)
                                state.diffPreview = store.repository.computeSyncDiff()
                            } catch (err: Throwable) {
                                store.notify("获取差异失败：${err.message}")
                            } finally {
                                state.busy = false
                            }
                        }
                    }
                )
            }

            if (state.busy && state.progressRatio > 0f) {
                ExpressiveProgressBar(progress = state.progressRatio, modifier = Modifier.fillMaxWidth())
            }
            val summary = state.statusText.ifBlank { cfg.lastSyncSummary }
            if (summary.isNotBlank()) {
                Text(
                    summary,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalBackupCard(
    store: AppStore,
    state: SyncBackupUiState,
    isCompact: Boolean,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit
) {
    ExpressiveCard(modifier = Modifier.widthIn(max = 860.dp).fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(LucideIcons.Save, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    "本地备份与恢复",
                    fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                    fontSize = 17.sp
                )
            }

            Text("导出类别", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BackupCategory.entries.forEach { cat ->
                    val selected = cat in state.exportCategories
                    ExpressiveTogglePill(
                        text = cat.label,
                        selected = selected,
                        onClick = {
                            state.exportCategories = if (selected) {
                                state.exportCategories - cat
                            } else {
                                state.exportCategories + cat
                            }
                        }
                    )
                }
            }

            SettingSwitchRow(
                title = "包含 API 密钥（仅限个人迁移）",
                subtitle = "默认剥离全部 AI / DeepL / 代理凭据，保障分享安全",
                checked = state.exportIncludeSecrets,
                onCheckedChange = { state.exportIncludeSecrets = it }
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExpressiveFilledButton(
                    text = "导出备份",
                    height = 36.dp,
                    enabled = !state.busy,
                    onClick = onExportClick
                )
                ExpressiveOutlinedButton(
                    text = "导入备份 / 资源包",
                    height = 36.dp,
                    enabled = !state.busy,
                    onClick = onImportClick
                )
                ExpressiveTonalButton(
                    text = "推荐包中心",
                    icon = LucideIcons.Sparkles,
                    height = 36.dp,
                    enabled = !state.busy,
                    onClick = { store.openPackCenter() }
                )
            }
        }
    }
}

@Composable
private fun RestorePointsAndStorageCard(
    store: AppStore,
    state: SyncBackupUiState,
    onOpenPoints: () -> Unit,
    onCreateSnapshot: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var authorTapCount by remember { mutableStateOf(0) }
    ExpressiveCard(modifier = Modifier.widthIn(max = 860.dp).fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "自动还原点与本地存储",
                fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                fontSize = 17.sp
            )
            Text(
                "当前共有 ${state.restorePoints.size} 份主库轻量还原点（不含 GB 级词典副本，上限 12 份 / 200 MB）。",
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExpressiveTonalButton(
                    text = "管理还原点",
                    height = 36.dp,
                    enabled = !state.busy,
                    onClick = onOpenPoints
                )
                ExpressiveOutlinedButton(
                    text = "立即快照",
                    height = 36.dp,
                    enabled = !state.busy,
                    onClick = onCreateSnapshot
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = YoiyaBorder.HairlineAlpha))
            InfoRowCompact(
                label = "运行环境",
                value = "${store.repository.runtimeLabel} · ${PlatformInfo.name}",
                onLabelClick = if (PlatformInfo.isDesktop) {
                    {
                        val next = authorTapCount + 1
                        if (next >= 5) {
                            authorTapCount = 0
                            scope.launch {
                                runCatching { store.repository.unlockPackAuthorMode() }
                                store.notify("已开启桌面端作者制包模式")
                            }
                        } else {
                            authorTapCount = next
                        }
                    }
                } else null
            )
            InfoRowCompact("主数据库", store.repository.localDb.dbFile.absolutePath)
            InfoRowCompact("独立词典目录", store.repository.localDb.dictsDir.absolutePath)
            InfoRowCompact("封面目录", store.repository.coversDir.absolutePath)
        }
    }
}

@Composable
private fun InfoRowCompact(label: String, value: String, onLabelClick: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = if (onLabelClick != null) Modifier.clickable { onLabelClick() } else Modifier
        )
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = value,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.5.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}
