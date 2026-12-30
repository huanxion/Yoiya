package com.yoiya.ui.components.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yoiya.ui.components.ExpressiveDialog
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveTextField
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.desktopHandCursor

private val SEARCH_SYNTAX_EXAMPLES = listOf(
    Triple("通配符 * / ?", "愛*ない", "匹配「愛」与「ない」之间含任意字符"),
    Triple("空格 AND", "夜 空", "同时包含「夜」和「空」"),
    Triple("OR 或查询", "星 | 月", "包含「星」或「月」任意一个"),
    Triple("排除 -词", "星 -星空", "包含「星」但排除「星空」"),
    Triple("短语引号", "\"君の聲\"", "精确匹配完整短语"),
    Triple("字段前缀", "jp:夢 zh:梦", "支持 jp: / zh: / ruby: / title: / artist:"),
    Triple("正则表达式", "/(愛|恋)して/", "斜杠包裹标准正则（忽略大小写）")
)

@Composable
fun AdvancedSearchHelpDialog(
    onPickExample: (String) -> Unit,
    onDismiss: () -> Unit
) {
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
                            LucideIcons.HelpCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("高级检索语法", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    IconButton(onClick = requestDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(LucideIcons.X, contentDescription = "关闭", modifier = Modifier.size(18.dp))
                    }
                }

                Text(
                    text = "点击任意示例可自动填入搜索框。同时开启「词形匹配」时，普通日文词仍支持原形展开，通配符与正则按模式匹配。",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SEARCH_SYNTAX_EXAMPLES.forEach { (label, example, desc) ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .desktopHandCursor()
                                .clickable { onPickExample(example) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(desc, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = example,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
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
                    ExpressiveOutlinedButton(text = "知道了", height = 36.dp, onClick = requestDismiss)
                }
            }
        }
    }
}

@Composable
fun RenameAiSessionDialog(
    initialTitle: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(initialTitle) { mutableStateOf(initialTitle) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    ExpressiveDialog(
        visible = true,
        onDismissRequest = onDismiss
    ) { requestDismiss ->
        Surface(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            shadowElevation = 12.dp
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            LucideIcons.Pencil,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("重命名对话", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    IconButton(onClick = requestDismiss, modifier = Modifier.size(30.dp).desktopHandCursor()) {
                        Icon(LucideIcons.X, contentDescription = "关闭", modifier = Modifier.size(17.dp))
                    }
                }

                ExpressiveTextField(
                    value = draft,
                    onValueChange = { draft = it.take(80) },
                    placeholder = "输入新的对话标题…",
                    focusRequester = focusRequester,
                    height = 42.dp,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExpressiveOutlinedButton(
                        text = "取消",
                        height = 36.dp,
                        onClick = requestDismiss
                    )
                    ExpressiveFilledButton(
                        text = "保存",
                        height = 36.dp,
                        enabled = draft.trim().isNotEmpty(),
                        onClick = { onConfirm(draft.trim()) }
                    )
                }
            }
        }
    }
}
