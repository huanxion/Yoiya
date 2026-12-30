package com.yoiya.ui.components.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yoiya.app.model.ScrapedSourceSnapshot
import com.yoiya.ui.components.ExpressiveChip
import com.yoiya.ui.components.ExpressiveDialog
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveFormField
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.theme.YoiyaControlSize
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.platform.rememberExternalUrlOpener
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun RubySegmentEditDialog(
    initialText: String,
    initialRuby: String,
    canMergeNext: Boolean = false,
    nextSegmentPreview: String? = null,
    onMergeNext: (() -> Unit)? = null,
    onSplitByChar: (() -> Unit)? = null,
    onSave: (text: String, ruby: String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(initialText, initialRuby) { mutableStateOf(initialText) }
    var ruby by remember(initialText, initialRuby) { mutableStateOf(initialRuby) }
    val rubyFocus = remember { FocusRequester() }
    val canSplit = text.codePointCount(0, text.length) > 1 && onSplitByChar != null
    val showMerge = canMergeNext && onMergeNext != null

    LaunchedEffect(Unit) {
        try {
            rubyFocus.requestFocus()
        } catch (_: Throwable) {
        }
    }

    ExpressiveDialog(
        visible = true,
        onDismissRequest = onDismiss
    ) { requestDismiss ->
        Surface(
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            shadowElevation = 10.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown) {
                            when (ev.key) {
                                Key.Enter -> {
                                    onSave(text, ruby)
                                    true
                                }
                                Key.Escape -> {
                                    requestDismiss()
                                    true
                                }
                                else -> false
                            }
                        } else false
                    },
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "修改 Ruby 注音",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                ExpressiveFormField(
                    value = text,
                    onValueChange = { text = it },
                    label = "原文词块",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ExpressiveFormField(
                    value = ruby,
                    onValueChange = { ruby = it },
                    label = "注音假名（留空则清除）",
                    singleLine = true,
                    focusRequester = rubyFocus,
                    modifier = Modifier.fillMaxWidth()
                )
                if (showMerge || canSplit) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showMerge) {
                            val preview = nextSegmentPreview?.take(6)?.takeIf { it.isNotEmpty() }
                            val mergeLabel = if (preview != null) "合并下一词块 (+$preview)" else "合并下一词块"
                            ExpressiveTonalButton(
                                text = mergeLabel,
                                height = YoiyaControlSize.Pill,
                                onClick = { onMergeNext?.invoke() }
                            )
                        }
                        if (canSplit) {
                            ExpressiveOutlinedButton(
                                text = "按字拆分",
                                height = YoiyaControlSize.Pill,
                                onClick = { onSplitByChar?.invoke() }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    ExpressiveOutlinedButton(text = "取消", onClick = requestDismiss, height = YoiyaControlSize.Pill)
                    ExpressiveFilledButton(text = "确定", onClick = { onSave(text, ruby) }, height = YoiyaControlSize.Pill)
                }
            }
        }
    }
}

@Composable
fun ReAnnotateConfirmDialog(
    stanzaTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    ExpressiveDialog(
        visible = true,
        onDismissRequest = onDismiss
    ) { requestDismiss ->
        Surface(
            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth(),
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
                    Text("确认重新自动注音", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    IconButton(onClick = requestDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(LucideIcons.X, null, modifier = Modifier.size(18.dp))
                    }
                }
                Text(
                    text = "重新自动注音将覆盖「$stanzaTitle」中所有手动修改过的 Ruby 读音，确定继续吗？（执行后可点击「撤回」恢复）",
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExpressiveOutlinedButton(text = "取消", onClick = requestDismiss, height = YoiyaControlSize.Pill)
                    ExpressiveFilledButton(
                        text = "重新注音",
                        icon = LucideIcons.RefreshCw,
                        height = YoiyaControlSize.Pill,
                        onClick = onConfirm
                    )
                }
            }
        }
    }
}

@Composable
fun EditLineTextDialog(
    initialValue: String,
    saving: Boolean,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: Throwable) {
        }
    }

    ExpressiveDialog(
        visible = true,
        onDismissRequest = onDismiss
    ) { requestDismiss ->
        Surface(
            modifier = Modifier.widthIn(max = 500.dp).fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            shadowElevation = 10.dp
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("编辑本行原文（保存后自动重算注音）", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    IconButton(onClick = requestDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(LucideIcons.X, null, modifier = Modifier.size(18.dp))
                    }
                }
                ExpressiveFormField(
                    value = value,
                    onValueChange = { value = it },
                    placeholder = "输入日文原句…",
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4,
                    focusRequester = focusRequester,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    ExpressiveOutlinedButton(text = "取消", onClick = requestDismiss, enabled = !saving)
                    ExpressiveFilledButton(
                        text = if (saving) "注音中…" else "保存并注音",
                        icon = LucideIcons.Check,
                        enabled = !saving,
                        onClick = { onSave(value) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeleteStanzaConfirmDialog(
    stanzaTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    ExpressiveDialog(
        visible = true,
        onDismissRequest = onDismiss
    ) { requestDismiss ->
        Surface(
            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth(),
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
                    Text("确认删除段落", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    IconButton(onClick = requestDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(LucideIcons.X, null, modifier = Modifier.size(18.dp))
                    }
                }
                Text(
                    text = "确定要删除「$stanzaTitle」吗？删除后也可点击工具栏的「撤回」恢复。",
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExpressiveOutlinedButton(text = "取消", onClick = requestDismiss, height = YoiyaControlSize.Pill)
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                        Surface(
                            onClick = onConfirm,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                            modifier = Modifier.height(YoiyaControlSize.Pill).desktopHandCursor()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxHeight().padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                            ) {
                                Icon(LucideIcons.Trash2, null, modifier = Modifier.size(15.dp))
                                Text(
                                    text = "确认删除",
                                    fontSize = 12.5.sp,
                                    lineHeight = 15.5.sp,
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

@Composable
fun LongPressMenuDialog(
    label: String,
    text: String,
    onAskAi: () -> Unit,
    onDeepL: () -> Unit,
    onLookup: () -> Unit,
    onEditRuby: (() -> Unit)?,
    onCopy: () -> Unit,
    onDismiss: () -> Unit
) {
    ExpressiveDialog(
        visible = true,
        onDismissRequest = onDismiss
    ) { requestDismiss ->
        Surface(
            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            shadowElevation = 10.dp
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(label, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    IconButton(onClick = requestDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(LucideIcons.X, null, modifier = Modifier.size(18.dp))
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 110.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(text = text, fontSize = 14.sp, lineHeight = 20.sp)
                }

                ExpressiveFilledButton(
                    text = "发送到 AI 精翻",
                    icon = LucideIcons.Sparkles,
                    modifier = Modifier.fillMaxWidth(),
                    height = 40.dp,
                    onClick = { onDismiss(); onAskAi() }
                )
                ExpressiveTonalButton(
                    text = "DeepL 翻译",
                    icon = LucideIcons.Languages,
                    modifier = Modifier.fillMaxWidth(),
                    height = 40.dp,
                    onClick = { onDismiss(); onDeepL() }
                )
                ExpressiveOutlinedButton(
                    text = "词典查词",
                    icon = LucideIcons.BookOpen,
                    modifier = Modifier.fillMaxWidth(),
                    height = 40.dp,
                    onClick = { onDismiss(); onLookup() }
                )
                if (onEditRuby != null) {
                    ExpressiveOutlinedButton(
                        text = "编辑本行原文",
                        icon = LucideIcons.Pencil,
                        modifier = Modifier.fillMaxWidth(),
                        height = 40.dp,
                        onClick = { onDismiss(); onEditRuby() }
                    )
                }
                ExpressiveOutlinedButton(
                    text = "复制原文",
                    icon = LucideIcons.Copy,
                    modifier = Modifier.fillMaxWidth(),
                    height = 40.dp,
                    onClick = { onDismiss(); onCopy() }
                )
            }
        }
    }
}

data class DeepLTargetData(
    val text: String,
    val label: String,
    val onApply: ((String) -> Unit)? = null
)

@Composable
fun DeepLDialog(
    target: DeepLTargetData,
    translateFn: suspend (text: String, targetLang: String, sourceLang: String) -> String,
    onNotify: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var dir by remember { mutableStateOf("JA2ZH") }
    var result by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var copied by remember(result) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600L)
            copied = false
        }
    }

    fun runTranslate(direction: String) {
        if (target.text.isBlank()) return
        loading = true
        error = ""
        result = ""
        scope.launch {
            try {
                result = translateFn(
                    target.text,
                    if (direction == "JA2ZH") "ZH" else "JA",
                    if (direction == "JA2ZH") "JA" else "ZH"
                )
            } catch (err: Throwable) {
                error = err.message ?: "DeepL 翻译失败"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(target.text) {
        runTranslate("JA2ZH")
    }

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
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        LucideIcons.Languages,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (target.label.isNotBlank()) "DeepL · ${target.label}" else "DeepL 直译",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                        Surface(
                            onClick = {
                                val next = if (dir == "JA2ZH") "ZH2JA" else "JA2ZH"
                                dir = next
                                runTranslate(next)
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.height(32.dp).desktopHandCursor()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxHeight().padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    text = if (dir == "JA2ZH") "日 → 中" else "中 → 日",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    IconButton(onClick = requestDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(LucideIcons.X, null, modifier = Modifier.size(18.dp))
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 160.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(text = target.text, fontSize = 14.sp, lineHeight = 22.sp)
                }

                val resBg = if (error.isNotEmpty()) MaterialTheme.colorScheme.errorContainer
                else MaterialTheme.colorScheme.secondaryContainer
                val resFg = if (error.isNotEmpty()) MaterialTheme.colorScheme.onErrorContainer
                else MaterialTheme.colorScheme.onSecondaryContainer

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 84.dp, max = 240.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(resBg)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    when {
                        loading -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = resFg
                            )
                            Text("正在调用 DeepL…", color = resFg, fontSize = 14.sp)
                        }
                        error.isNotEmpty() -> Text(error, color = resFg, fontSize = 14.sp, lineHeight = 21.sp)
                        else -> SelectionContainer {
                            Text(
                                text = result.ifEmpty { "等待翻译结果…" },
                                color = resFg,
                                fontSize = 15.sp,
                                lineHeight = 23.sp
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    if (result.isNotEmpty()) {
                        ExpressiveOutlinedButton(
                            text = "复制",
                            icon = if (copied) LucideIcons.Check else LucideIcons.Copy,
                            onClick = {
                                clipboard.setText(AnnotatedString(result))
                                copied = true
                            }
                        )
                    }
                    ExpressiveTonalButton(
                        text = "重新翻译",
                        enabled = !loading,
                        onClick = { runTranslate(dir) }
                    )
                    if (result.isNotEmpty() && target.onApply != null) {
                        ExpressiveFilledButton(
                            text = "回填译文",
                            icon = LucideIcons.Check,
                            onClick = {
                                target.onApply.invoke(result)
                                onNotify("已回填译文")
                                requestDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ScrapedSourcesDialog(
    snapshots: List<ScrapedSourceSnapshot>,
    onSelectSnapshot: (ScrapedSourceSnapshot) -> Unit,
    onParseManualLyrics: suspend (String) -> Boolean,
    onDismiss: () -> Unit
) {
    val openUrl = rememberExternalUrlOpener()
    val scope = rememberCoroutineScope()
    var pasteText by remember { mutableStateOf("") }
    var parsing by remember { mutableStateOf(false) }

    ExpressiveDialog(
        visible = true,
        onDismissRequest = onDismiss
    ) { requestDismiss ->
        Surface(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("多源歌词快照对比", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    IconButton(onClick = requestDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(LucideIcons.X, null, modifier = Modifier.size(18.dp))
                    }
                }

                snapshots.forEach { s ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(s.label, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    if (s.status == "needs_manual") {
                                        ExpressiveChip("需手动验证", tone = "tertiary")
                                    }
                                    if (s.hasRuby) {
                                        ExpressiveChip("含 Ruby", tone = "primary")
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val link = s.manualUrl ?: s.url
                                    if (!link.isNullOrBlank()) {
                                        ExpressiveOutlinedButton(
                                            text = if (s.status == "ok") "原网页" else "手动打开",
                                            icon = LucideIcons.ExternalLink,
                                            height = YoiyaControlSize.Pill,
                                            onClick = { openUrl(link) }
                                        )
                                    }
                                    if (s.status == "ok" && s.lineCount > 0) {
                                        ExpressiveTonalButton(
                                            text = "使用此源",
                                            height = YoiyaControlSize.Pill,
                                            onClick = { onSelectSnapshot(s) }
                                        )
                                    }
                                }
                            }
                            Text(
                                text = if (s.status == "ok") "抓取成功 · ${s.lineCount} 行" else (s.message ?: "无结果"),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "手动验证后粘贴歌词 / HTML（支持 Ruby）",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 96.dp, max = 180.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(10.dp)
                        ) {
                            if (pasteText.isEmpty()) {
                                Text(
                                    "粘贴含 <ruby>、<span class='ruby'> 或 漢字(かんじ) 的歌词，自动替换原词并保留 Ruby…",
                                    fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                )
                            }
                            BasicTextField(
                                value = pasteText,
                                onValueChange = { pasteText = it },
                                textStyle = LocalTextStyle.current.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            ExpressiveFilledButton(
                                text = if (parsing) "解析中…" else "提取并应用",
                                icon = LucideIcons.Sparkles,
                                height = YoiyaControlSize.Pill,
                                enabled = !parsing && pasteText.isNotBlank(),
                                onClick = {
                                    parsing = true
                                    scope.launch {
                                        val ok = onParseManualLyrics(pasteText)
                                        parsing = false
                                        if (ok) {
                                            pasteText = ""
                                            requestDismiss()
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
