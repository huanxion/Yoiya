package com.yoiya.ui.screens.settings

import com.yoiya.ui.platform.rememberLocalizedAppName
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yoiya.app.backup.BackupInspectResult
import com.yoiya.app.backup.MergeConflictPolicy
import com.yoiya.app.backup.RestorePointInfo
import com.yoiya.app.sync.SyncCompareAction
import com.yoiya.app.sync.SyncDiffPreview
import com.yoiya.ui.components.ExpressiveAlertDialog
import com.yoiya.ui.components.ExpressiveAlertDialogHost
import com.yoiya.ui.components.ExpressiveDropdownMenu
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveMenuRow
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveSegmentedControl
import com.yoiya.ui.components.ExpressiveTextPillButton
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.icons.LucideIcons

internal fun formatBytesCompact(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format("%.1f MB", mb)
    return String.format("%.2f GB", mb / 1024.0)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupImportConfirmDialog(
    inspected: BackupInspectResult,
    fileName: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onMerge: (MergeConflictPolicy) -> Unit,
    onOverwrite: () -> Unit
) {
    var conflictPolicy by remember { mutableStateOf(MergeConflictPolicy.KEEP_NEWER) }
    val meta = inspected.meta

    ExpressiveAlertDialog(
        visible = true,
        onDismissRequest = { if (!busy) onDismiss() },
        dismissOnBackPress = !busy,
        dismissOnClickOutside = !busy,
        maxWidth = 480.dp,
        title = {
            Text(
                if (meta.kind == "pack") "导入资源包" else "导入备份包",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "$fileName（${formatBytesCompact(inspected.fileSizeBytes)}）",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace
                )
                if (inspected.isFromNewerApp) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            "此备份来自更新版本的 ${rememberLocalizedAppName()}，无法安全导入，请先升级应用。",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("翻译项目：${meta.projectCount} 首 · 参考歌词：${meta.referenceCount} 首", fontSize = 13.sp)
                        Text("封面：${meta.coverCount} 张 · 生词本：${meta.vocabCount} 条 · 词典：${meta.dictCount} 本", fontSize = 13.sp)
                        if (inspected.dictTitles.isNotEmpty()) {
                            Text(
                                "词典列表：${inspected.dictTitles.joinToString("、")}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (meta.includesSecrets) {
                            Text(
                                "注意：该备份包内含 API 密钥。",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }

                Text("合并冲突策略", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                ExpressiveSegmentedControl(
                    options = listOf(
                        MergeConflictPolicy.KEEP_NEWER to "较新优先",
                        MergeConflictPolicy.SKIP_EXISTING to "跳过已有",
                        MergeConflictPolicy.KEEP_BOTH to "保留两份"
                    ),
                    selected = conflictPolicy,
                    onSelect = { conflictPolicy = it },
                    height = 36.dp
                )
                Text(
                    "覆盖恢复前会自动创建「覆盖前还原点」，且本设备同步凭据与配对配置将完整保留。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        dismissButton = null,
        confirmButton = { requestDismiss ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExpressiveTextPillButton(
                    text = "取消",
                    height = 36.dp,
                    enabled = !busy,
                    onClick = requestDismiss
                )
                ExpressiveOutlinedButton(
                    text = "覆盖恢复",
                    height = 36.dp,
                    enabled = !busy && !inspected.isFromNewerApp,
                    onClick = onOverwrite
                )
                ExpressiveFilledButton(
                    text = "合并导入",
                    height = 36.dp,
                    enabled = !busy && !inspected.isFromNewerApp,
                    onClick = { onMerge(conflictPolicy) }
                )
            }
        }
    )
}

@Composable
fun SyncCompareDialog(
    preview: SyncDiffPreview,
    busy: Boolean,
    onDismiss: () -> Unit,
    onExecute: (Map<String, SyncCompareAction>) -> Unit
) {
    val overrides = remember(preview) {
        mutableStateMapOf<String, SyncCompareAction>().apply {
            preview.items.forEach { put(it.id, it.recommendedAction) }
        }
    }

    ExpressiveAlertDialog(
        visible = true,
        onDismissRequest = { if (!busy) onDismiss() },
        dismissOnBackPress = !busy,
        dismissOnClickOutside = !busy,
        maxWidth = 520.dp,
        title = {
            Text("同步差异预览", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (preview.errors.isNotEmpty()) {
                    Text(
                        "读取差异时出现错误：${preview.errors.joinToString("；")}",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (preview.items.isEmpty()) {
                    Text(
                        "双端内容一致，暂无待同步变更。",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    preview.items.forEach { item ->
                        val chosen = overrides[item.id] ?: item.recommendedAction
                        var menuOpen by remember { mutableStateOf(false) }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (item.isConflict) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        item.title,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${item.kind} · ${item.subtitle}",
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Box {
                                    ExpressiveTonalButton(
                                        text = chosen.label,
                                        height = 36.dp,
                                        onClick = { menuOpen = true }
                                    )
                                    ExpressiveDropdownMenu(
                                        expanded = menuOpen,
                                        onDismissRequest = { menuOpen = false }
                                    ) {
                                        SyncCompareAction.entries.forEach { act ->
                                            ExpressiveMenuRow(
                                                icon = if (act == chosen) LucideIcons.Check else LucideIcons.ArrowLeftRight,
                                                label = act.label,
                                                tint = if (act == chosen) MaterialTheme.colorScheme.primary else null,
                                                onClick = {
                                                    overrides[item.id] = act
                                                    menuOpen = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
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
                    enabled = !busy,
                    onClick = requestDismiss
                )
                ExpressiveFilledButton(
                    text = "执行同步",
                    height = 36.dp,
                    enabled = !busy && preview.items.isNotEmpty(),
                    onClick = { onExecute(overrides.toMap()) }
                )
            }
        }
    )
}

@Composable
fun RestorePointsDialog(
    points: List<RestorePointInfo>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onCreateNow: () -> Unit,
    onRollback: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    var confirmRollbackId by remember { mutableStateOf<String?>(null) }

    ExpressiveAlertDialog(
        visible = true,
        onDismissRequest = { if (!busy) onDismiss() },
        dismissOnBackPress = !busy,
        dismissOnClickOutside = !busy,
        maxWidth = 500.dp,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("自动还原点", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                ExpressiveTonalButton(
                    text = "立即快照",
                    height = 36.dp,
                    enabled = !busy,
                    onClick = onCreateNow
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (points.isEmpty()) {
                    Text(
                        "暂无还原点。软件会在覆盖恢复前与定时自动生成主库快照。",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    points.forEach { pt ->
                        val kindLabel = when (pt.kind) {
                            "pre_restore" -> "恢复前"
                            "pre_rollback" -> "回滚前"
                            "scheduled" -> "定时快照"
                            else -> "手动快照"
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        "$kindLabel · ${pt.createdAt.take(19).replace('T', ' ')}",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        "项目 ${pt.projectCount} / 参考 ${pt.referenceCount} / 词典 ${pt.dictCount} · ${formatBytesCompact(pt.sizeBytes)}",
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (pt.note.isNotBlank()) {
                                        Text(pt.note, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                ExpressiveOutlinedButton(
                                    text = "回滚",
                                    height = 36.dp,
                                    enabled = !busy,
                                    onClick = { confirmRollbackId = pt.id }
                                )
                                IconButton(
                                    onClick = { onDelete(pt.id) },
                                    enabled = !busy,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        LucideIcons.Trash2,
                                        contentDescription = "删除还原点",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { requestDismiss ->
            ExpressiveTextPillButton(text = "关闭", height = 36.dp, enabled = !busy, onClick = requestDismiss)
        }
    )

    ExpressiveAlertDialogHost(
        target = confirmRollbackId,
        onDismissRequest = { confirmRollbackId = null },
        title = { Text("确认回滚？", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        text = {
            Text(
                "回滚将把主库恢复到该快照状态，操作前会自动备份当前主库，且本机同步凭据会完整保留。",
                fontSize = 13.sp
            )
        },
        confirmButton = { pendingRollback, requestDismiss ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExpressiveTextPillButton(
                    text = "取消",
                    height = 36.dp,
                    onClick = requestDismiss
                )
                ExpressiveFilledButton(
                    text = "确认回滚",
                    height = 36.dp,
                    onClick = {
                        requestDismiss()
                        onRollback(pendingRollback)
                    }
                )
            }
        }
    )
}
