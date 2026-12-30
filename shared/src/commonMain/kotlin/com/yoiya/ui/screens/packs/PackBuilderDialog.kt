package com.yoiya.ui.screens.packs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.yoiya.app.packs.PackBuildOptions
import com.yoiya.ui.components.ExpressiveAlertDialog
import com.yoiya.ui.components.ExpressiveCheckbox
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveProgressBar
import com.yoiya.ui.components.ExpressiveSwitch
import com.yoiya.ui.components.ExpressiveTextField
import com.yoiya.ui.components.ExpressiveTextPillButton
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.app.model.AppDisplayName
import com.yoiya.ui.platform.rememberDirectoryPicker
import com.yoiya.ui.platform.rememberLocalizedAppName
import com.yoiya.ui.state.AppStore
import kotlinx.coroutines.launch
import java.io.File

@Stable
class PackBuilderUiState {
    var includeReferences by mutableStateOf(true)
    var selectedDictIds by mutableStateOf<Set<String>>(emptySet())
    var catalogTitle by mutableStateOf("${AppDisplayName.current()} 推荐资源包")
    var catalogVersion by mutableStateOf("1.0.0")
    var presetTitle by mutableStateOf("一键推荐组合")
    var author by mutableStateOf("")
    var baseUrl by mutableStateOf("")
    var busy by mutableStateOf(false)
    var progressRatio by mutableStateOf(0f)
    var statusText by mutableStateOf("")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PackBuilderDialog(
    store: AppStore,
    onDismiss: () -> Unit,
    onPublished: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val state = remember { PackBuilderUiState() }
    val standaloneDicts = remember(store.installedDicts) {
        store.installedDicts.filter { it.storageVersion >= 1 }
    }

    fun currentOptions(): PackBuildOptions = PackBuildOptions(
        includeReferences = state.includeReferences,
        selectedDictIds = state.selectedDictIds.toList(),
        catalogTitle = state.catalogTitle.trim().ifBlank { "${AppDisplayName.current()} 推荐资源包" },
        catalogVersion = state.catalogVersion.trim().ifBlank { "1.0.0" },
        presetTitle = state.presetTitle.trim().ifBlank { "一键推荐组合" },
        author = state.author.trim(),
        baseUrl = state.baseUrl.trim()
    )

    fun exportToDir(targetDir: File, label: String) {
        if (state.busy) return
        if (!state.includeReferences && state.selectedDictIds.isEmpty()) {
            store.notify("请至少选择参考歌词库或一本独立分库词典")
            return
        }
        state.busy = true
        state.statusText = "正在生成 $label…"
        scope.launch {
            try {
                val res = store.repository.buildLocalPackDirectory(targetDir, currentOptions()) { p ->
                    scope.launch {
                        state.progressRatio = p.progress / 100f
                        state.statusText = p.message
                    }
                }
                val msg = "已导出 $label（${res.filesWritten} 个包 + catalog.json）→ ${res.outputDir.absolutePath}"
                state.statusText = msg
                store.notify("推荐包目录已生成（${res.filesWritten} 个文件）")
            } catch (err: Throwable) {
                state.statusText = "导出失败：${err.message}"
                store.notify("导出失败：${err.message}")
            } finally {
                state.busy = false
            }
        }
    }

    val pickOutputDir = rememberDirectoryPicker(title = "选择推荐包导出目录") { path ->
        if (!path.isNullOrBlank()) {
            exportToDir(File(path), "本地目录")
        }
    }

    ExpressiveAlertDialog(
        visible = true,
        onDismissRequest = { if (!state.busy) onDismiss() },
        dismissOnBackPress = !state.busy,
        dismissOnClickOutside = !state.busy,
        maxWidth = 640.dp,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(LucideIcons.Save, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Text("作者制包与发布（桌面端）", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "硬性脱敏保护：参考库仅导出 kind='reference' 的歌词与引用封面，绝不包含你的私人翻译项目、应用设置、API 密钥或设备同步凭据。",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("打包参考歌词库（.yypack.zip）", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                            Text("当前参考库共 ${store.referenceItems.size} 篇", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        ExpressiveSwitch(
                            checked = state.includeReferences,
                            onCheckedChange = { state.includeReferences = it }
                        )
                    }
                }

                PackBuilderMetaFields(state)

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Text(
                    "选择预编译词典（仅显示已迁移独立分库，共 ${standaloneDicts.size} 本）",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp
                )
                if (standaloneDicts.isEmpty()) {
                    Text(
                        "暂无已迁移的独立分库词典，请等待后台迁移完成。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        standaloneDicts.forEach { d ->
                            val checked = d.id in state.selectedDictIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !state.busy) {
                                        state.selectedDictIds = if (checked) state.selectedDictIds - d.id else state.selectedDictIds + d.id
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ExpressiveCheckbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        if (!state.busy) {
                                            state.selectedDictIds = if (checked) state.selectedDictIds - d.id else state.selectedDictIds + d.id
                                        }
                                    }
                                )
                                Text(d.title, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text("${d.termCount} 词", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                if (state.busy && state.progressRatio > 0f) {
                    ExpressiveProgressBar(progress = state.progressRatio, modifier = Modifier.fillMaxWidth())
                }
                if (state.statusText.isNotBlank()) {
                    Text(state.statusText, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ExpressiveOutlinedButton(
                        text = "导出到本地目录",
                        icon = LucideIcons.Folder,
                        enabled = !state.busy,
                        height = 36.dp,
                        onClick = { pickOutputDir() }
                    )
                    ExpressiveTonalButton(
                        text = "写入局域网共享目录",
                        icon = LucideIcons.Upload,
                        enabled = !state.busy,
                        height = 36.dp,
                        onClick = {
                            val lanPacksDir = File(store.repository.dataDir, "published_packs")
                            exportToDir(lanPacksDir, "局域网共享目录")
                        }
                    )
                    ExpressiveFilledButton(
                        text = "增量发布到同步源",
                        icon = LucideIcons.CloudDownload,
                        enabled = !state.busy,
                        height = 36.dp,
                        onClick = {
                            if (!state.includeReferences && state.selectedDictIds.isEmpty()) {
                                store.notify("请至少选择参考歌词库或一本词典")
                                return@ExpressiveFilledButton
                            }
                            state.busy = true
                            state.statusText = "正在对比远端 MD5 并增量发布…"
                            scope.launch {
                                try {
                                    val res = store.repository.publishPackToSyncBackend(currentOptions()) { p ->
                                        scope.launch {
                                            state.progressRatio = p.progress / 100f
                                            state.statusText = p.message
                                        }
                                    }
                                    store.notify("发布完成：上传 ${res.uploadedCount} 个，跳过 ${res.skippedCount} 个")
                                    onPublished()
                                } catch (err: Throwable) {
                                    state.statusText = "发布失败：${err.message}"
                                    store.notify("发布失败：${err.message}")
                                } finally {
                                    state.busy = false
                                }
                            }
                        }
                    )
                }
            }
        },
        confirmButton = { requestDismiss ->
            ExpressiveTextPillButton(text = "关闭", height = 36.dp, enabled = !state.busy, onClick = requestDismiss)
        }
    )
}

@Composable
private fun PackBuilderMetaFields(state: PackBuilderUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ExpressiveTextField(
            value = state.catalogTitle,
            onValueChange = { state.catalogTitle = it },
            placeholder = "目录标题（如：${rememberLocalizedAppName()} 官方推荐包）",
            height = 36.dp,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ExpressiveTextField(
                value = state.catalogVersion,
                onValueChange = { state.catalogVersion = it },
                placeholder = "版本 (1.0.0)",
                height = 36.dp,
                modifier = Modifier.weight(1f)
            )
            ExpressiveTextField(
                value = state.presetTitle,
                onValueChange = { state.presetTitle = it },
                placeholder = "预设名称",
                height = 36.dp,
                modifier = Modifier.weight(1.4f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ExpressiveTextField(
                value = state.author,
                onValueChange = { state.author = it },
                placeholder = "作者署名（可选）",
                height = 36.dp,
                modifier = Modifier.weight(1f)
            )
            ExpressiveTextField(
                value = state.baseUrl,
                onValueChange = { state.baseUrl = it },
                placeholder = "托管 baseUrl（可选，如 https://cdn.xxx/packs）",
                height = 36.dp,
                modifier = Modifier.weight(1.6f)
            )
        }
    }
}
