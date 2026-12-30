package com.yoiya.ui.components.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yoiya.app.model.LyricBlock
import com.yoiya.ui.components.ExpressiveDialog
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveFormField
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveTogglePill
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.desktopHandCursor

private val SECTION_PRESET_TITLES = listOf(
    "1番", "2番", "Aメロ", "Bメロ", "副歌", "Bridge", "间奏", "尾声"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GroupIntoSectionDialog(
    stanzaBlocks: List<LyricBlock.StanzaBlock>,
    anchorBlockId: String,
    onConfirm: (selectedIds: Set<String>, title: String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(anchorBlockId) { mutableStateOf("1番") }
    var selectedIds by remember(anchorBlockId) { mutableStateOf(setOf(anchorBlockId)) }

    ExpressiveDialog(
        visible = true,
        onDismissRequest = onDismiss
    ) { requestDismiss ->
        Surface(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            LucideIcons.FolderPlus,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("收入歌词分区", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    IconButton(onClick = requestDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(LucideIcons.X, contentDescription = "关闭", modifier = Modifier.size(18.dp))
                    }
                }

                ExpressiveFormField(
                    value = title,
                    onValueChange = { title = it },
                    label = "分区名称",
                    placeholder = "例如：1番 / 副歌 / Bridge",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SECTION_PRESET_TITLES.forEach { preset ->
                        ExpressiveTogglePill(
                            text = preset,
                            selected = title == preset,
                            height = 36.dp,
                            onClick = { title = preset }
                        )
                    }
                }

                Text(
                    text = "选择要收入同一分区的段落（已选 ${selectedIds.size} 段）",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    stanzaBlocks.forEach { blk ->
                        val checked = blk.id in selectedIds
                        val preview = blk.stanza.lines.firstOrNull { it.plainText.isNotBlank() }?.plainText ?: "（空段落）"
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .desktopHandCursor()
                                .clickable {
                                    selectedIds = if (checked) selectedIds - blk.id else selectedIds + blk.id
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedIds = if (isChecked) selectedIds + blk.id else selectedIds - blk.id
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = blk.stanza.title.ifBlank { "段落" } + " · ${blk.stanza.lines.size} 行",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = preview,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExpressiveOutlinedButton(text = "取消", height = 36.dp, onClick = requestDismiss)
                    ExpressiveFilledButton(
                        text = "收入分区",
                        icon = LucideIcons.Check,
                        height = 36.dp,
                        enabled = selectedIds.isNotEmpty(),
                        onClick = { onConfirm(selectedIds, title.trim().ifBlank { "分区" }) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeleteSectionConfirmDialog(
    sectionTitle: String,
    stanzaCount: Int,
    onDissolveOnly: () -> Unit,
    onDeleteAll: () -> Unit,
    onDismiss: () -> Unit
) {
    ExpressiveDialog(
        visible = true,
        onDismissRequest = onDismiss
    ) { requestDismiss ->
        Surface(
            modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            shadowElevation = 10.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("管理分区「$sectionTitle」", fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    IconButton(onClick = requestDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(LucideIcons.X, null, modifier = Modifier.size(18.dp))
                    }
                }
                Text(
                    text = "该分区包含 $stanzaCount 个子段落。推荐「仅解散分区」，所有段落和歌词都会完整保留在原位；若选择「删除全部」，分区内所有歌词也将被删除（可用撤回恢复）。",
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExpressiveOutlinedButton(text = "取消", height = 36.dp, onClick = requestDismiss)
                    ExpressiveTonalButton(text = "仅解散分区", height = 36.dp, onClick = onDissolveOnly)
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                        Surface(
                            onClick = onDeleteAll,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                            modifier = Modifier.height(36.dp).desktopHandCursor()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxHeight().padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                            ) {
                                Icon(LucideIcons.Trash2, null, modifier = Modifier.size(14.dp))
                                Text(
                                    text = "删除全部",
                                    fontSize = 12.5.sp,
                                    lineHeight = (12.5f * 1.25f).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
