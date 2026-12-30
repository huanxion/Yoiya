package com.yoiya.ui.screens.packs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.yoiya.app.packs.PackCatalog
import com.yoiya.app.packs.PackCatalogItem
import com.yoiya.app.packs.PackItemKind
import com.yoiya.app.packs.PackPreset
import com.yoiya.app.packs.PackSourceConfig
import com.yoiya.ui.components.ExpressiveAlertDialog
import com.yoiya.ui.components.ExpressiveCheckbox
import com.yoiya.ui.components.ExpressiveChip
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveProgressBar
import com.yoiya.ui.components.ExpressiveSegmentedControl
import com.yoiya.ui.components.ExpressiveTextField
import com.yoiya.ui.components.ExpressiveTextPillButton
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.rememberBinaryFilePicker
import com.yoiya.ui.state.AppStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

@Stable
class PackCenterUiState {
    var loading by mutableStateOf(true)
    var installing by mutableStateOf(false)
    var catalog by mutableStateOf(PackCatalog())
    var sourceConfig by mutableStateOf(PackSourceConfig())
    var categoryFilter by mutableStateOf("all") // all | reference_pack | dictionary_pack
    var selectedIds by mutableStateOf<Set<String>>(emptySet())
    var showSources by mutableStateOf(false)
    var newSourceUrl by mutableStateOf("")
    var showBuilderDialog by mutableStateOf(false)

    var progressRatio by mutableStateOf(0f)
    var statusMessage by mutableStateOf("")
    var errorMessage by mutableStateOf("")
    var cancelFlag: AtomicBoolean = AtomicBoolean(false)
}

@Composable
fun RecommendedPackCenterDialog(
    store: AppStore,
    onDismiss: () -> Unit,
    visible: Boolean = true
) {
    val scope = rememberCoroutineScope()
    val state = remember { PackCenterUiState() }

    fun reloadCatalog() {
        state.loading = true
        state.errorMessage = ""
        scope.launch {
            try {
                state.sourceConfig = store.repository.getPackSourceConfig()
                val loaded = store.repository.loadPackCatalog()
                state.catalog = loaded
                val validIds = loaded.items.map { it.id }.toSet()
                state.selectedIds = state.selectedIds.intersect(validIds)
            } catch (err: Throwable) {
                state.errorMessage = err.message ?: "加载推荐包目录失败"
            } finally {
                state.loading = false
            }
        }
    }

    LaunchedEffect(Unit) { reloadCatalog() }

    val pickOfflinePack = rememberBinaryFilePicker(
        mimeTypes = listOf("application/zip", "application/octet-stream", "*/*"),
        extensions = listOf("zip"),
        tmpDir = store.repository.localDb.tmpDir
    ) { picked, error ->
        if (error != null) {
            store.notify("读取离线包失败：$error")
            return@rememberBinaryFilePicker
        }
        val p = picked ?: return@rememberBinaryFilePicker
        state.installing = true
        state.statusMessage = "正在离线导入 ${p.displayName}…"
        state.progressRatio = 0.5f
        scope.launch {
            try {
                val res = store.repository.installOfflinePackFile(p.file, p.displayName)
                store.notify(res.message)
                state.statusMessage = res.message
                if (res.kind == PackItemKind.REFERENCE_PACK) {
                    store.refreshProjects(notifyBridge = true)
                }
                store.refreshDictSettingsAsync(forceRefresh = true)
                store.ensureDictStylesLoaded(forceRefresh = true)
                reloadCatalog()
            } catch (err: Throwable) {
                state.statusMessage = "离线导入失败：${err.message}"
                store.notify("离线导入失败：${err.message}")
            } finally {
                if (p.isTempCopy) runCatching { p.file.delete() }
                state.installing = false
                state.progressRatio = 0f
            }
        }
    }

    fun startBatchInstall() {
        val targets = state.catalog.items.filter { it.id in state.selectedIds }
        if (targets.isEmpty() || state.installing) return
        state.cancelFlag = AtomicBoolean(false)
        state.installing = true
        state.errorMessage = ""
        val flag = state.cancelFlag
        scope.launch {
            var okCount = 0
            var refTouched = false
            var dictTouched = false
            try {
                targets.forEachIndexed { idx, item ->
                    if (flag.get()) throw CancellationException("已取消安装")
                    val res = store.repository.installPackItem(
                        item = item,
                        isCancelled = { flag.get() }
                    ) { p ->
                        scope.launch {
                            val overall = (idx.toFloat() + (p.progress / 100f)) / targets.size.toFloat()
                            state.progressRatio = overall.coerceIn(0f, 1f)
                            state.statusMessage = "[${idx + 1}/${targets.size}] ${p.message}"
                        }
                    }
                    okCount++
                    if (res.kind == PackItemKind.REFERENCE_PACK) refTouched = true
                    if (res.kind == PackItemKind.DICTIONARY_PACK) dictTouched = true
                }
                state.statusMessage = "已完成安装 $okCount / ${targets.size} 项"
                store.notify("推荐包安装完成（$okCount 项）")
                state.selectedIds = emptySet()
            } catch (_: CancellationException) {
                state.statusMessage = "已暂停/取消（已下载部分支持下次断点续传）"
                store.notify("已取消下载，已完成 $okCount 项")
            } catch (err: Throwable) {
                state.errorMessage = err.message ?: err.toString()
                state.statusMessage = "安装中断：${err.message}"
                store.notify("安装失败：${err.message}")
            } finally {
                if (refTouched) store.refreshProjects(notifyBridge = true)
                if (dictTouched) {
                    store.refreshDictSettingsAsync(forceRefresh = true)
                    store.ensureDictStylesLoaded(forceRefresh = true)
                }
                state.installing = false
                reloadCatalog()
            }
        }
    }

    val authorActive = state.sourceConfig.isAuthorModeActive(PlatformInfo.isDesktop)
    val filteredItems = remember(state.catalog.items, state.categoryFilter) {
        when (state.categoryFilter) {
            PackItemKind.REFERENCE_PACK.key -> state.catalog.items.filter { it.kind == PackItemKind.REFERENCE_PACK }
            PackItemKind.DICTIONARY_PACK.key -> state.catalog.items.filter { it.kind == PackItemKind.DICTIONARY_PACK }
            else -> state.catalog.items
        }
    }

    ExpressiveAlertDialog(
        visible = visible,
        onDismissRequest = { if (!state.installing) onDismiss() },
        dismissOnBackPress = !state.installing,
        dismissOnClickOutside = !state.installing,
        maxWidth = 720.dp,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(LucideIcons.Sparkles, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        state.catalog.title.ifBlank { "推荐资源包中心" },
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.catalog.author.isNotBlank() || state.catalog.description.isNotBlank()) {
                        Text(
                            state.catalog.description.ifBlank { "作者：${state.catalog.author}" },
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = { if (!state.installing) reloadCatalog() }, enabled = !state.loading && !state.installing) {
                    Icon(LucideIcons.RefreshCw, contentDescription = "刷新目录", modifier = Modifier.size(18.dp))
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                PackCenterToolbar(
                    state = state,
                    authorActive = authorActive,
                    onImportOffline = { pickOfflinePack() },
                    onOpenBuilder = { state.showBuilderDialog = true }
                )

                if (state.showSources) {
                    PackSourcesPanel(
                        sourceConfig = state.sourceConfig,
                        newUrl = state.newSourceUrl,
                        onNewUrlChange = { state.newSourceUrl = it },
                        onAddUrl = {
                            val u = state.newSourceUrl.trim()
                            if (u.startsWith("http://", true) || u.startsWith("https://", true)) {
                                val next = state.sourceConfig.copy(catalogUrls = (state.sourceConfig.catalogUrls + u).distinct())
                                state.sourceConfig = next
                                state.newSourceUrl = ""
                                scope.launch {
                                    store.repository.savePackSourceConfig(next)
                                    reloadCatalog()
                                }
                            } else {
                                store.notify("请输入有效的 http:// 或 https:// 目录地址")
                            }
                        },
                        onRemoveUrl = { url ->
                            val next = state.sourceConfig.copy(catalogUrls = state.sourceConfig.catalogUrls - url)
                            state.sourceConfig = next
                            scope.launch {
                                store.repository.savePackSourceConfig(next)
                                reloadCatalog()
                            }
                        }
                    )
                }

                if (state.catalog.presets.isNotEmpty()) {
                    PackPresetsRow(
                        presets = state.catalog.presets,
                        onSelectPreset = { preset ->
                            state.selectedIds = preset.itemIds.toSet()
                            store.notify("已勾选「${preset.title}」（${preset.itemIds.size} 项）")
                        }
                    )
                }

                if (state.installing || state.statusMessage.isNotBlank() || state.errorMessage.isNotBlank()) {
                    PackCenterProgressBanner(
                        installing = state.installing,
                        progress = state.progressRatio,
                        statusMessage = state.statusMessage,
                        errorMessage = state.errorMessage,
                        onCancel = { state.cancelFlag.set(true) }
                    )
                }

                if (state.catalog.warnings.isNotEmpty()) {
                    Text(
                        "提示：${state.catalog.warnings.first()}",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                if (state.loading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                } else if (filteredItems.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("当前分类暂无可下载资源包", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredItems, key = { it.id }) { item ->
                            PackItemRow(
                                item = item,
                                checked = item.id in state.selectedIds,
                                enabled = !state.installing,
                                onToggle = {
                                    state.selectedIds = if (item.id in state.selectedIds) {
                                        state.selectedIds - item.id
                                    } else {
                                        state.selectedIds + item.id
                                    }
                                }
                            )
                        }
                    }
                }
            }
        },
        dismissButton = null,
        confirmButton = { requestDismiss ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExpressiveTextPillButton(
                    text = "关闭",
                    height = 36.dp,
                    enabled = !state.installing,
                    onClick = requestDismiss
                )
                ExpressiveFilledButton(
                    text = if (state.installing) "安装中…" else "安装选中 (${state.selectedIds.size})",
                    icon = LucideIcons.CloudDownload,
                    enabled = !state.installing && state.selectedIds.isNotEmpty(),
                    height = 36.dp,
                    onClick = ::startBatchInstall
                )
            }
        }
    )

    if (state.showBuilderDialog && authorActive) {
        PackBuilderDialog(
            store = store,
            onDismiss = { state.showBuilderDialog = false },
            onPublished = {
                state.showBuilderDialog = false
                reloadCatalog()
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PackCenterToolbar(
    state: PackCenterUiState,
    authorActive: Boolean,
    onImportOffline: () -> Unit,
    onOpenBuilder: () -> Unit
) {
    val refCount = state.catalog.items.count { it.kind == PackItemKind.REFERENCE_PACK }
    val dictCount = state.catalog.items.count { it.kind == PackItemKind.DICTIONARY_PACK }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        ExpressiveSegmentedControl(
            options = listOf(
                "all" to "全部 (${state.catalog.items.size})",
                PackItemKind.REFERENCE_PACK.key to "参考库 ($refCount)",
                PackItemKind.DICTIONARY_PACK.key to "词典 ($dictCount)"
            ),
            selected = state.categoryFilter,
            onSelect = { state.categoryFilter = it },
            scrollable = true,
            height = 36.dp
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            ExpressiveOutlinedButton(
                text = "离线包",
                icon = LucideIcons.Upload,
                height = 36.dp,
                enabled = !state.installing,
                onClick = onImportOffline
            )
            ExpressiveOutlinedButton(
                text = "订阅源",
                icon = if (state.showSources) LucideIcons.ChevronUp else LucideIcons.ChevronDown,
                height = 36.dp,
                enabled = !state.installing,
                onClick = { state.showSources = !state.showSources }
            )
            if (authorActive) {
                ExpressiveTonalButton(
                    text = "制作 / 发布",
                    icon = LucideIcons.Save,
                    height = 36.dp,
                    enabled = !state.installing,
                    onClick = onOpenBuilder
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PackPresetsRow(
    presets: List<PackPreset>,
    onSelectPreset: (PackPreset) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        presets.forEach { preset ->
            ExpressiveTonalButton(
                text = "${preset.title} (${preset.itemIds.size})",
                icon = LucideIcons.Sparkles,
                height = 36.dp,
                onClick = { onSelectPreset(preset) }
            )
        }
    }
}

@Composable
private fun PackSourcesPanel(
    sourceConfig: PackSourceConfig,
    newUrl: String,
    onNewUrlChange: (String) -> Unit,
    onAddUrl: () -> Unit,
    onRemoveUrl: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "自定义 catalog.json 订阅源（自动优先于内置开源目录；已配置的同步源 packs/catalog.json 优先级最高）",
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                ExpressiveTextField(
                    value = newUrl,
                    onValueChange = onNewUrlChange,
                    placeholder = "https://example.com/packs/catalog.json",
                    height = 36.dp,
                    modifier = Modifier.weight(1f)
                )
                ExpressiveTonalButton(text = "添加", icon = LucideIcons.Plus, height = 36.dp, onClick = onAddUrl)
            }
            sourceConfig.catalogUrls.forEach { url ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        url,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onRemoveUrl(url) }, modifier = Modifier.size(26.dp)) {
                        Icon(LucideIcons.Trash2, contentDescription = "移除", modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PackCenterProgressBanner(
    installing: Boolean,
    progress: Float,
    statusMessage: String,
    errorMessage: String,
    onCancel: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (errorMessage.isNotBlank()) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    statusMessage.ifBlank { errorMessage },
                    fontSize = 12.sp,
                    color = if (errorMessage.isNotBlank()) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (installing) {
                    TextButton(onClick = onCancel) {
                        Text("取消", fontSize = 12.sp)
                    }
                }
            }
            if (installing) {
                ExpressiveProgressBar(progress = progress, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PackItemRow(
    item: PackCatalogItem,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    val sizeText = when {
        item.sizeBytes > 0L -> formatPackBytes(item.sizeBytes)
        item.estimatedSize.isNotBlank() -> item.estimatedSize
        else -> ""
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onToggle() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Spacer(Modifier.height(2.dp))
            ExpressiveCheckbox(
                checked = checked,
                onCheckedChange = { if (enabled) onToggle() }
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    item.title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.subtitle.isNotBlank() || item.description.isNotBlank()) {
                    Text(
                        item.description.ifBlank { item.subtitle },
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ExpressiveChip(
                        text = item.kind.label,
                        tone = if (item.kind == PackItemKind.REFERENCE_PACK) "tertiary" else "secondary"
                    )
                    if (sizeText.isNotBlank()) {
                        ExpressiveChip(text = sizeText, tone = "default")
                    }
                    if (item.originLabel.isNotBlank()) {
                        ExpressiveChip(text = item.originLabel, tone = "default")
                    }
                    when {
                        item.needsRepair -> ExpressiveChip(text = "需修复", tone = "tertiary")
                        item.installed -> ExpressiveChip(text = "已安装", tone = "primary")
                        item.recommended -> ExpressiveChip(text = "推荐", tone = "secondary")
                    }
                }
            }
        }
    }
}

private fun formatPackBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format("%.1f MB", mb)
    return String.format("%.2f GB", mb / 1024.0)
}
