package com.yoiya.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.yoiya.app.model.AppSettings
import com.yoiya.ui.components.ExpressiveCard
import com.yoiya.ui.components.ExpressiveFormField
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveSubCard
import com.yoiya.ui.components.ExpressiveSwitch
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.DesktopTooltip
import com.yoiya.ui.platform.DesktopVerticalScrollbar
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.platform.platformNoFontPaddingStyle
import com.yoiya.ui.state.AppStore
import com.yoiya.ui.theme.YoiyaBorder
import com.yoiya.ui.theme.YoiyaControlSize
import com.yoiya.ui.theme.YoiyaLineStyles
import com.yoiya.ui.theme.YoiyaSpacing

private val LYRIC_SOURCE_META = mapOf(
    "vocaWiki" to ("VocaWiki" to "voca.wiki · 术力口中文百科，自带 Ruby 标音与段落格式（推荐）"),
    "hmiku" to ("初音ミク Wiki" to "老牌日文歌词库（可能触发 Cloudflare 验证）"),
    "vocaloidWiki" to ("Vocaloid Lyrics" to "Miraheze 英文维基（可能触发 Cloudflare 验证）"),
    "qq" to ("QQ 音乐" to "参考 MusicTag 接口，曲库全、响应快"),
    "netease" to ("网易云音乐" to "自动匹配日文原词，部分曲目含翻译"),
    "lrclib" to ("LRCLIB" to "免密钥开源歌词库，匹配 iTunes 元数据"),
    "youtube" to ("YouTube 简介区" to "尝试从 VocaDB 关联的官方 MV 简介提取原文"),
    "vocadb" to ("VocaDB 内置歌词" to "直接读取 VocaDB 歌曲详情里的歌词字段"),
    "utaten" to ("UtaTen（标音）" to "辅助抓取汉字假名标音（可能需手动验证）"),
    "lyricfind" to ("LyricFind" to "商业歌词库，需自填 API Key 或手动打开")
)

@Composable
fun LyricSourcesSettingsSection(
    store: AppStore,
    isCompact: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val s = store.settings
    val order = remember(s.defaultLyricSourceOrder) { normalizeSourceOrder(s.defaultLyricSourceOrder) }
    val enabled = remember(s.enabledLyricSources) { s.enabledLyricSources.toSet() }
    val scrollState = rememberScrollState()
    val showLyricFindKey = "lyricfind" in enabled

    fun saveOrder(next: List<String>) {
        val arr = JsonArray().apply { next.forEach { add(it) } }
        store.updateSettings(
            { it.copy(defaultLyricSourceOrder = next) },
            JsonObject().apply { add("defaultLyricSourceOrder", arr) }
        )
    }

    fun saveEnabled(next: Set<String>) {
        val list = next.toList()
        val arr = JsonArray().apply { list.forEach { add(it) } }
        store.updateSettings(
            { it.copy(enabledLyricSources = list) },
            JsonObject().apply { add("enabledLyricSources", arr) }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(contentPadding)
        ) {
            ExpressiveCard(
                modifier = Modifier
                    .widthIn(max = 860.dp)
                    .fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.SubCardGap)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            LucideIcons.Globe,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "歌词抓取源与优先级",
                            fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                            fontSize = 16.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        ExpressiveOutlinedButton(
                            text = "恢复默认",
                            icon = LucideIcons.RotateCcw,
                            height = YoiyaControlSize.Pill,
                            onClick = {
                                val patch = JsonObject().apply {
                                    add("defaultLyricSourceOrder", JsonArray().apply { AppSettings.DEFAULT_SOURCE_ORDER.forEach { add(it) } })
                                    add("enabledLyricSources", JsonArray().apply { AppSettings.DEFAULT_ENABLED_SOURCES.forEach { add(it) } })
                                }
                                store.updateSettings(
                                    {
                                        it.copy(
                                            defaultLyricSourceOrder = AppSettings.DEFAULT_SOURCE_ORDER,
                                            enabledLyricSources = AppSettings.DEFAULT_ENABLED_SOURCES
                                        )
                                    },
                                    patch
                                )
                                store.notify("已恢复默认歌词源配置")
                            }
                        )
                    }

                    Text(
                        "仅会请求已启用的来源，并按从上到下的顺序优先选用为主源。",
                        style = LocalTextStyle.current.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            platformStyle = platformNoFontPaddingStyle(),
                            lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                        ),
                        modifier = Modifier.padding(bottom = 2.dp)
                    )

                    order.forEachIndexed { idx, sid ->
                        val (label, desc) = LYRIC_SOURCE_META[sid] ?: (sid to "")
                        val isOn = sid in enabled
                        ExpressiveSubCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.TitleToSubtitle)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier.width(28.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Text(
                                            "#${idx + 1}",
                                            style = LocalTextStyle.current.copy(
                                                fontSize = 11.5.sp,
                                                lineHeight = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                platformStyle = platformNoFontPaddingStyle(),
                                                lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                                            ),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    Text(
                                        label,
                                        style = LocalTextStyle.current.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            lineHeight = 18.sp,
                                            platformStyle = platformNoFontPaddingStyle(),
                                            lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    DesktopTooltip("提高优先级") {
                                        IconButton(
                                            enabled = idx > 0,
                                            onClick = {
                                                val copy = order.toMutableList()
                                                val tmp = copy[idx - 1]
                                                copy[idx - 1] = copy[idx]
                                                copy[idx] = tmp
                                                saveOrder(copy)
                                            },
                                            modifier = Modifier.size(28.dp).desktopHandCursor()
                                        ) {
                                            Icon(LucideIcons.ArrowUp, contentDescription = "提高优先级", modifier = Modifier.size(15.dp))
                                        }
                                    }
                                    DesktopTooltip("降低优先级") {
                                        IconButton(
                                            enabled = idx < order.lastIndex,
                                            onClick = {
                                                val copy = order.toMutableList()
                                                val tmp = copy[idx + 1]
                                                copy[idx + 1] = copy[idx]
                                                copy[idx] = tmp
                                                saveOrder(copy)
                                            },
                                            modifier = Modifier.size(28.dp).desktopHandCursor()
                                        ) {
                                            Icon(LucideIcons.ArrowDown, contentDescription = "降低优先级", modifier = Modifier.size(15.dp))
                                        }
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    ExpressiveSwitch(
                                        checked = isOn,
                                        onCheckedChange = { checked ->
                                            val next = enabled.toMutableSet()
                                            if (!checked) {
                                                if (next.size <= 1) {
                                                    store.notify("至少需要保留一个启用的歌词源")
                                                    return@ExpressiveSwitch
                                                }
                                                next.remove(sid)
                                            } else {
                                                next.add(sid)
                                            }
                                            saveEnabled(next)
                                        }
                                    )
                                }
                                Text(
                                    desc,
                                    style = LocalTextStyle.current.copy(
                                        fontSize = 12.sp,
                                        lineHeight = 17.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        platformStyle = platformNoFontPaddingStyle(),
                                        lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                                    ),
                                    modifier = Modifier.padding(start = 28.dp)
                                )
                            }
                        }
                    }

                    if (showLyricFindKey) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = YoiyaBorder.HairlineAlpha),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                        ExpressiveFormField(
                            value = s.lyricfindApiKey,
                            onValueChange = { key ->
                                store.updateSettings(
                                    { it.copy(lyricfindApiKey = key) },
                                    JsonObject().apply { addProperty("lyricfindApiKey", key) }
                                )
                            },
                            label = "LyricFind API Key（可选）",
                            placeholder = "留空则显示手动打开链接，填入有效商业 Key 后自动抓取",
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        if (!isCompact) {
            DesktopVerticalScrollbar(scrollState)
        }
    }
}

private fun normalizeSourceOrder(saved: List<String>): List<String> {
    val out = linkedSetOf<String>()
    saved.forEach { if (it in LYRIC_SOURCE_META) out.add(it) }
    AppSettings.DEFAULT_SOURCE_ORDER.forEach { out.add(it) }
    return out.toList()
}
