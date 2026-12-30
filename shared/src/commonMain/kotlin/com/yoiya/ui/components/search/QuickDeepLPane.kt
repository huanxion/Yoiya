package com.yoiya.ui.components.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.DesktopVerticalScrollbar
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.theme.YoiyaBorder
import com.yoiya.ui.theme.YoiyaControlSize
import com.yoiya.ui.theme.YoiyaRadius
import com.yoiya.ui.theme.YoiyaSpacing

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickDeepLPane(
    state: SearchScreenState,
    isSinglePane: Boolean,
    bottomContentPadding: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val inputScroll = rememberScrollState()
    val outputScroll = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header row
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
                    LucideIcons.Languages,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "DeepL 快捷翻译",
                    fontWeight = if (PlatformInfo.isDesktop) FontWeight.SemiBold else FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                Surface(
                    onClick = { state.deeplDir = if (state.deeplDir == "JA2ZH") "ZH2JA" else "JA2ZH" },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.height(YoiyaControlSize.Pill).desktopHandCursor()
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxHeight().padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = if (state.deeplDir == "JA2ZH") "日 → 中" else "中 → 日",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Input box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 210.dp)
                .clip(RoundedCornerShape(YoiyaRadius.Field))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
                    RoundedCornerShape(YoiyaRadius.Field)
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    runCatching { state.deeplFocus.requestFocus() }
                }
                .padding(12.dp)
        ) {
            if (state.deeplInput.isEmpty()) {
                Text(
                    text = if (PlatformInfo.isDesktop) "输入要翻译的歌词…（Ctrl+Enter 翻译）" else "输入要翻译的歌词…",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                )
            }
            BasicTextField(
                value = state.deeplInput,
                onValueChange = { state.deeplInput = it },
                textStyle = LocalTextStyle.current.copy(
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp)
                    .padding(end = if (state.deeplInput.isNotEmpty()) 26.dp else 0.dp)
                    .verticalScroll(inputScroll)
                    .focusRequester(state.deeplFocus)
                    .onPreviewKeyEvent { ev ->
                        if (PlatformInfo.isDesktop && ev.type == KeyEventType.KeyDown && ev.key == Key.Enter && ev.isCtrlPressed) {
                            state.runDeepL()
                            true
                        } else false
                    }
            )
            if (state.deeplInput.isNotEmpty()) {
                IconButton(
                    onClick = {
                        state.deeplInput = ""
                        state.deeplOutput = ""
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(26.dp)
                        .desktopHandCursor()
                ) {
                    Icon(
                        LucideIcons.X,
                        contentDescription = "清空",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        // Action row
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExpressiveFilledButton(
                text = if (state.deeplLoading) "翻译中…" else "立即翻译",
                icon = LucideIcons.Languages,
                height = 36.dp,
                enabled = !state.deeplLoading && state.deeplInput.isNotBlank(),
                onClick = { state.runDeepL() }
            )
            if (state.deeplOutput.isNotEmpty()) {
                ExpressiveOutlinedButton(
                    text = "复制结果",
                    icon = LucideIcons.Copy,
                    height = 36.dp,
                    onClick = {
                        clipboard.setText(AnnotatedString(state.deeplOutput))
                        state.store.notify("已复制 DeepL 译文")
                    }
                )
                ExpressiveTonalButton(
                    text = "交给 AI 润色",
                    icon = LucideIcons.Sparkles,
                    height = 36.dp,
                    onClick = { state.handoffDeepLToAi(isSinglePane) }
                )
            }
        }

        // Full remaining-height output area
        Surface(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            shape = RoundedCornerShape(YoiyaRadius.Field),
            color = if (state.deeplOutput.isNotEmpty()) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            border = YoiyaBorder.hairline()
        ) {
            if (state.deeplOutput.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (state.deeplLoading) "正在调用 DeepL…" else "译文将显示在此处，可一键交给 AI 润色",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                    )
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    SelectionContainer {
                        Text(
                            text = state.deeplOutput,
                            fontSize = 14.5.sp,
                            lineHeight = 23.sp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(outputScroll)
                                .padding(
                                    start = 14.dp,
                                    top = 14.dp,
                                    bottom = 14.dp,
                                    end = if (PlatformInfo.isDesktop) 14.dp + YoiyaSpacing.DesktopScrollbarGutter else 14.dp
                                )
                        )
                    }
                    DesktopVerticalScrollbar(outputScroll)
                }
            }
        }
    }
}
