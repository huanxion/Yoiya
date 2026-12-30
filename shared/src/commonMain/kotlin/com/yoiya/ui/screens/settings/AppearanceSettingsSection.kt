package com.yoiya.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.yoiya.app.model.EditorToolbarItemConfig
import com.yoiya.app.model.ResolvedThemeSeedInfo
import com.yoiya.ui.components.AdaptiveSettingRow
import com.yoiya.ui.components.ExpressiveCard
import com.yoiya.ui.components.ExpressiveFormField
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveSegmentedControl
import com.yoiya.ui.components.ExpressiveSlider
import com.yoiya.ui.components.ExpressiveSubCard
import com.yoiya.ui.components.ExpressiveSwitch
import com.yoiya.ui.components.SettingSwitchRow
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
import com.yoiya.ui.theme.colorToHex
import com.yoiya.ui.theme.parseHexColor
import kotlin.math.roundToInt

private val PRESET_SEEDS = listOf(
    "#6750A4", "#39C5BB", "#E91E63", "#006A6A", "#FF7043", "#2962FF", "#7CB342"
)

private val TOOLBAR_META = mapOf(
    "undo" to ("撤回" to "撤回上一步歌词、译文或注音修改"),
    "rubyEdit" to ("改 Ruby" to "进入内联修改假名注音模式"),
    "toggleRuby" to ("显示/隐藏假名" to "快捷切换当前页 Ruby 显隐"),
    "sources" to ("抓取源" to "切换多源歌词快照或手动粘贴"),
    "deepl" to ("DeepL 全文翻译" to "调用 DeepL 逐行翻译整曲并预览回填"),
    "ai" to ("AI 助手" to "展开/收起右侧分屏 AI 面板"),
    "export" to ("导出" to "预览并复制/导出 TXT 或 Markdown"),
    "save" to ("保存" to "手动保存当前翻译")
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettingsSection(
    store: AppStore,
    resolvedThemeInfo: ResolvedThemeSeedInfo,
    isCompact: Boolean,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val s = store.settings
    var hexInput by remember(s.customSeedColor) { mutableStateOf(s.customSeedColor) }
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = YoiyaBorder.HairlineAlpha)
    val scrollState = rememberScrollState()

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(contentPadding)
    ) {
    Column(
        modifier = Modifier.widthIn(max = 860.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        LucideIcons.Palette,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        "外观与动态取色",
                        fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                        fontSize = 17.sp
                    )
                }

                AdaptiveSettingRow(
                    title = "明暗模式",
                    isCompact = isCompact
                ) {
                    ExpressiveSegmentedControl(
                        options = listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色"),
                        selected = s.themeMode,
                        onSelect = { mode ->
                            store.updateSettings(
                                { it.copy(themeMode = mode) },
                                JsonObject().apply { addProperty("themeMode", mode) }
                            )
                        },
                        fullWidth = isCompact
                    )
                }

                HorizontalDivider(color = dividerColor)

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AdaptiveSettingRow(
                        title = "动态取色来源",
                        isCompact = isCompact,
                        subtitleContent = {
                            ThemeSeedSubtitleRow(info = resolvedThemeInfo)
                        }
                    ) {
                        ExpressiveSegmentedControl(
                            options = listOf("system" to "跟随系统", "cover" to "封面取色", "custom" to "自定义"),
                            selected = s.colorSource,
                            onSelect = { src ->
                                store.updateSettings(
                                    { it.copy(colorSource = src) },
                                    JsonObject().apply { addProperty("colorSource", src) }
                                )
                            },
                            fullWidth = isCompact
                        )
                    }

                    if (s.colorSource == "custom") {
                        Column(
                            modifier = if (isCompact) Modifier.fillMaxWidth() else Modifier.widthIn(max = 440.dp).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PRESET_SEEDS.forEach { hex ->
                                    val selected = s.customSeedColor.equals(hex, ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(parseHexColor(hex))
                                            .border(
                                                width = if (selected) 3.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                hexInput = hex
                                                store.updateSettings(
                                                    { it.copy(customSeedColor = hex) },
                                                    JsonObject().apply { addProperty("customSeedColor", hex) }
                                                )
                                            }
                                    )
                                }
                            }

                            val curColor = parseHexColor(s.customSeedColor)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ExpressiveFormField(
                                    value = hexInput,
                                    onValueChange = { raw ->
                                        hexInput = raw
                                        val normalized = if (raw.startsWith("#")) raw else "#$raw"
                                        if (Regex("^#[0-9a-fA-F]{6}$").matches(normalized)) {
                                            val upper = normalized.uppercase()
                                            store.updateSettings(
                                                { it.copy(customSeedColor = upper) },
                                                JsonObject().apply { addProperty("customSeedColor", upper) }
                                            )
                                        }
                                    },
                                    label = "自定义 Hex",
                                    singleLine = true,
                                    modifier = Modifier.width(156.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(curColor)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                                )
                            }

                            RgbMiniSlider("R", curColor.red, Color(0xFFE53935)) { r ->
                                val hex = colorToHex(Color(r, curColor.green, curColor.blue))
                                hexInput = hex
                                store.updateSettings(
                                    { it.copy(customSeedColor = hex) },
                                    JsonObject().apply { addProperty("customSeedColor", hex) }
                                )
                            }
                            RgbMiniSlider("G", curColor.green, Color(0xFF43A047)) { g ->
                                val hex = colorToHex(Color(curColor.red, g, curColor.blue))
                                hexInput = hex
                                store.updateSettings(
                                    { it.copy(customSeedColor = hex) },
                                    JsonObject().apply { addProperty("customSeedColor", hex) }
                                )
                            }
                            RgbMiniSlider("B", curColor.blue, Color(0xFF1E88E5)) { b ->
                                val hex = colorToHex(Color(curColor.red, curColor.green, b))
                                hexInput = hex
                                store.updateSettings(
                                    { it.copy(customSeedColor = hex) },
                                    JsonObject().apply { addProperty("customSeedColor", hex) }
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = dividerColor)

                AdaptiveSettingRow(
                    title = "调色风格",
                    subtitle = when {
                        resolvedThemeInfo.isAchromatic && s.colorSource == "cover" -> "当前黑白封面已自动切换为中性灰"
                        s.colorVariant == "tonalSpot" -> "柔和克制，色相贴近源色"
                        s.colorVariant == "vibrant" -> "高饱和鲜明活力"
                        s.colorVariant == "expressive" -> "大胆旋转色相，强调撞色个性"
                        else -> "忠实还原源色与系统原生色板"
                    },
                    isCompact = isCompact
                ) {
                    ExpressiveSegmentedControl(
                        options = listOf(
                            "fidelity" to "还原",
                            "tonalSpot" to "Tonal Spot",
                            "vibrant" to "Vibrant",
                            "expressive" to "Expressive"
                        ),
                        selected = s.colorVariant,
                        onSelect = { v ->
                            store.updateSettings(
                                { it.copy(colorVariant = v) },
                                JsonObject().apply { addProperty("colorVariant", v) }
                            )
                        },
                        scrollable = isCompact,
                        fullWidth = false,
                        horizontalPadding = if (isCompact) 12.dp else 14.dp
                    )
                }

                HorizontalDivider(color = dividerColor)

                val sliderValue = s.rubyFontScale.coerceIn(0.44f, 0.78f)
                val pctLabel = "${(s.rubyFontScale * 100f).roundToInt()}%"
                val rubySlider: @Composable (Modifier) -> Unit = { mod ->
                    ExpressiveSlider(
                        value = sliderValue,
                        onValueChange = { v ->
                            val snapped = (v * 50f).roundToInt() / 50f
                            store.updateSettings(
                                { it.copy(rubyFontScale = snapped) },
                                JsonObject().apply { addProperty("rubyFontScale", snapped) }
                            )
                        },
                        valueRange = 0.44f..0.78f,
                        modifier = mod
                    )
                }

                if (!isCompact) {
                    AdaptiveSettingRow(
                        title = "Ruby 注音假名大小",
                        isCompact = false
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rubySlider(Modifier.width(220.dp))
                            Text(
                                pctLabel,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.width(38.dp)
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Ruby 注音假名大小",
                                style = androidx.compose.material3.LocalTextStyle.current.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    lineHeight = 18.sp,
                                    platformStyle = platformNoFontPaddingStyle(),
                                    lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                                )
                            )
                            Text(
                                pctLabel,
                                style = androidx.compose.material3.LocalTextStyle.current.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    platformStyle = platformNoFontPaddingStyle(),
                                    lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                                )
                            )
                        }
                        rubySlider(Modifier.fillMaxWidth())
                    }
                }

                HorizontalDivider(color = dividerColor)

                SettingSwitchRow(
                    title = "默认显示 Ruby 假名注音",
                    subtitle = "控制打开翻译页与检索页时是否默认显示汉字上方假名",
                    checked = s.showRuby,
                    onCheckedChange = { v ->
                        store.updateSettings(
                            { it.copy(showRuby = v) },
                            JsonObject().apply { addProperty("showRuby", v) }
                        )
                    }
                )

                HorizontalDivider(color = dividerColor)

                SettingSwitchRow(
                    title = "编辑页歌词使用霞鹜文楷",
                    subtitle = "仅作用于编辑页的日文原文、假名注音与中文译文，其余界面保持默认字体",
                    checked = s.useLxgwLyricFont,
                    onCheckedChange = { v ->
                        store.updateSettings(
                            { it.copy(useLxgwLyricFont = v) },
                            JsonObject().apply { addProperty("useLxgwLyricFont", v) }
                        )
                    }
                )

                HorizontalDivider(color = dividerColor)

                SettingSwitchRow(
                    title = "自动滑回上次编辑位置",
                    subtitle = "再次打开歌曲时自动平滑滚动到上次编辑或浏览的位置（电脑端同时恢复光标）",
                    checked = s.editorAutoRestorePosition,
                    onCheckedChange = { v ->
                        store.updateSettings(
                            { it.copy(editorAutoRestorePosition = v) },
                            JsonObject().apply { addProperty("editorAutoRestorePosition", v) }
                        )
                    }
                )

                HorizontalDivider(color = dividerColor)

                AdaptiveSettingRow(
                    title = "项目列表布局",
                    subtitle = when (s.projectListLayout) {
                        "card" -> "电脑与手机均显示方形封面卡片网格"
                        "list" -> "电脑与手机均显示紧凑长条列表"
                        else -> "默认跟随设备（电脑卡片 / 手机长条）"
                    },
                    isCompact = isCompact
                ) {
                    ExpressiveSegmentedControl(
                        options = listOf("auto" to "跟随设备", "card" to "卡片", "list" to "长条"),
                        selected = s.projectListLayout,
                        onSelect = { layout ->
                            store.updateSettings(
                                { it.copy(projectListLayout = layout) },
                                JsonObject().apply { addProperty("projectListLayout", layout) }
                            )
                        },
                        fullWidth = isCompact
                    )
                }

                HorizontalDivider(color = dividerColor)

                AdaptiveSettingRow(
                    title = "导出排版方式",
                    subtitle = if (s.exportLayout == "interleaved") "每句原词紧跟该句译文，段落间仍保留空行分段"
                    else "每段先列完整日文原词，再列对应中文译文",
                    isCompact = isCompact
                ) {
                    ExpressiveSegmentedControl(
                        options = listOf("stanza" to "一段一段", "interleaved" to "一句一句"),
                        selected = s.exportLayout,
                        onSelect = { layout ->
                            store.updateSettings(
                                { it.copy(exportLayout = layout) },
                                JsonObject().apply { addProperty("exportLayout", layout) }
                            )
                        },
                        fullWidth = isCompact
                    )
                }
            }
        }

        // Editor toolbar customizer
        val toolbarItems = s.editorToolbarItems.ifEmpty { EditorToolbarItemConfig.DEFAULT }
        fun saveToolbar(next: List<EditorToolbarItemConfig>) {
            val arr = JsonArray().apply { next.forEach { add(it.toJson()) } }
            store.updateSettings(
                { it.copy(editorToolbarItems = next) },
                JsonObject().apply { add("editorToolbarItems", arr) }
            )
        }

        ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.SubCardGap)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        LucideIcons.SlidersHorizontal,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        "翻译页工具栏",
                        fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    ExpressiveOutlinedButton(
                        text = "恢复默认",
                        icon = LucideIcons.RotateCcw,
                        height = YoiyaControlSize.Pill,
                        onClick = {
                            saveToolbar(EditorToolbarItemConfig.DEFAULT)
                            store.notify("已恢复默认工具栏顺序")
                        }
                    )
                }

                SettingSwitchRow(
                    title = "工具栏按钮显示文字",
                    subtitle = "关闭时仅显示紧凑纯图标（默认），开启后显示图标与文字",
                    checked = s.editorToolbarShowLabels,
                    onCheckedChange = { v ->
                        store.updateSettings(
                            { it.copy(editorToolbarShowLabels = v) },
                            JsonObject().apply { addProperty("editorToolbarShowLabels", v) }
                        )
                    }
                )

                toolbarItems.forEachIndexed { idx, item ->
                    val (label, desc) = TOOLBAR_META[item.id] ?: (item.id to "")
                    ExpressiveSubCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.TitleToSubtitle)
                            ) {
                                Text(
                                    label,
                                    style = androidx.compose.material3.LocalTextStyle.current.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        lineHeight = 18.sp,
                                        platformStyle = platformNoFontPaddingStyle(),
                                        lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                                    )
                                )
                                Text(
                                    desc,
                                    style = androidx.compose.material3.LocalTextStyle.current.copy(
                                        fontSize = 12.sp,
                                        lineHeight = 17.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        platformStyle = platformNoFontPaddingStyle(),
                                        lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                                    )
                                )
                            }
                            DesktopTooltip("上移") {
                                IconButton(
                                    enabled = idx > 0,
                                    onClick = {
                                        val copy = toolbarItems.toMutableList()
                                        val tmp = copy[idx - 1]
                                        copy[idx - 1] = copy[idx]
                                        copy[idx] = tmp
                                        saveToolbar(copy)
                                    },
                                    modifier = Modifier.size(30.dp).desktopHandCursor()
                                ) {
                                    Icon(LucideIcons.ArrowUp, contentDescription = "上移", modifier = Modifier.size(15.dp))
                                }
                            }
                            DesktopTooltip("下移") {
                                IconButton(
                                    enabled = idx < toolbarItems.lastIndex,
                                    onClick = {
                                        val copy = toolbarItems.toMutableList()
                                        val tmp = copy[idx + 1]
                                        copy[idx + 1] = copy[idx]
                                        copy[idx] = tmp
                                        saveToolbar(copy)
                                    },
                                    modifier = Modifier.size(30.dp).desktopHandCursor()
                                ) {
                                    Icon(LucideIcons.ArrowDown, contentDescription = "下移", modifier = Modifier.size(15.dp))
                                }
                            }
                            Spacer(Modifier.width(2.dp))
                            ExpressiveSwitch(
                                checked = item.visible,
                                onCheckedChange = { checked ->
                                    saveToolbar(toolbarItems.map {
                                        if (it.id == item.id) it.copy(visible = checked) else it
                                    })
                                }
                            )
                        }
                    }
                }
            }
        }
    }
    }
    if (!isCompact) {
        DesktopVerticalScrollbar(scrollState)
    }
    }
}

@Composable
private fun ThemeSeedSubtitleRow(info: ResolvedThemeSeedInfo) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(parseHexColor(info.hex))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), CircleShape)
        )
        Text(
            text = "${info.hex} · ${info.sourceLabel}",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = androidx.compose.material3.LocalTextStyle.current.copy(
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                platformStyle = platformNoFontPaddingStyle(),
                lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
            )
        )
    }
}

@Composable
private fun RgbMiniSlider(
    label: String,
    value: Float,
    tint: Color,
    onChange: (Float) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = tint, modifier = Modifier.width(16.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.weight(1f).height(26.dp)
        )
        Text("${(value * 255).roundToInt()}", fontSize = 11.sp, modifier = Modifier.width(28.dp))
    }
}
