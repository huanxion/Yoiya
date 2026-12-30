package com.yoiya.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonObject
import com.yoiya.app.model.DICT_WEB_SEARCH_ENGINES
import com.yoiya.app.model.DictionaryInfo
import com.yoiya.ui.components.AdaptiveSettingRow
import com.yoiya.ui.components.ExpressiveAlertDialogHost
import com.yoiya.ui.components.ExpressiveCard
import com.yoiya.ui.components.ExpressiveCheckbox
import com.yoiya.ui.components.ExpressiveChip
import com.yoiya.ui.components.ExpressiveDropdownMenu
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveFormField
import com.yoiya.ui.components.ExpressiveMenuRow
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveProgressBar
import com.yoiya.ui.components.ExpressiveSegmentedControl
import com.yoiya.ui.components.ExpressiveSwitch
import com.yoiya.ui.components.ExpressiveTextField
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.components.SettingSwitchRow
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.DesktopTooltip
import com.yoiya.ui.platform.DesktopVerticalScrollbar
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.platform.rememberDirectoryPicker
import com.yoiya.ui.platform.rememberMultiFilePicker
import com.yoiya.ui.state.AppStore
import com.yoiya.ui.state.NavTab
import com.yoiya.ui.state.SettingsSection
import com.yoiya.ui.theme.YoiyaControlSize
import com.yoiya.ui.theme.YoiyaRadius
import com.yoiya.ui.theme.YoiyaSpacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val CATEGORY_LABELS = mapOf(
    "zh" to "日中",
    "en" to "日英",
    "ja" to "日日/百科",
    "grammar" to "语法句型",
    "pitch" to "音调 Pitch",
    "kanji" to "汉字",
    "freq" to "词频 Freq",
    "names" to "专有名词",
    "forms" to "异体/补充"
)

private fun inferBucket(d: DictionaryInfo): String {
    if (d.kanjiCount > 0 && d.termCount == 0) return "kanji"
    if (d.termCount == 0 && d.metaCount > 0) {
        return if (Regex("NHK|アクセント|大辞林|三省堂|新明解|pitch", RegexOption.IGNORE_CASE).containsMatchIn(d.title)) {
            "pitch"
        } else "freq"
    }
    return "term"
}

private fun bucketLabelAndTone(bucket: String): Pair<String, String> = when (bucket) {
    "pitch" -> "音调" to "tertiary"
    "freq" -> "词频" to "default"
    "kanji" -> "汉字" to "default"
    else -> "释义" to "primary"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DictionarySettingsSection(
    store: AppStore,
    isCompact: Boolean,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val s = store.settings
    val dicts = store.installedDicts
    val packs = store.recommendedPacks
    val jobs = store.dictJobs
    var bucket by remember { mutableStateOf("term") }
    var packFilter by remember { mutableStateOf("all") }
    var catalogExpanded by remember { mutableStateOf(false) }
    var selectedPacks by remember {
        mutableStateOf(setOf("jitendex-zh", "wty-ja-zh", "nico-pixiv", "nihongo-bunkei", "kanjium-pitch", "jpdb-freq"))
    }
    var localDirPath by remember { mutableStateOf("") }
    var dirImporting by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<DictionaryInfo?>(null) }
    var dictFilter by remember { mutableStateOf("") }
    var freqMenuExpanded by remember { mutableStateOf(false) }
    val dictFilterFocus = remember { FocusRequester() }

    val cardBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.48f)

    LaunchedEffect(store.focusSearchTick) {
        if (store.focusSearchTick > 0 && store.tab == NavTab.Settings && store.settingsSection == SettingsSection.Dictionaries && !isCompact) {
            runCatching { dictFilterFocus.requestFocus() }
        }
    }

    val pickDictDirectory = rememberDirectoryPicker(title = "选择词典文件夹") { path ->
        if (!path.isNullOrBlank()) localDirPath = path
    }

    // Use pre-warmed AppStore cache; only fetch if cold
    LaunchedEffect(Unit) {
        if (!store.dictSettingsLoaded) {
            store.loadDictSettingsData()
        }
    }

    val hasActiveJob = jobs.any { it.isActive }
    LaunchedEffect(hasActiveJob) {
        if (!hasActiveJob) return@LaunchedEffect
        var prevDone = jobs.count { it.phase == "done" }
        while (true) {
            delay(900)
            try {
                val next = store.repository.getDictJobs()
                val curDone = next.count { it.phase == "done" }
                store.updateDictJobs(next)
                if (curDone > prevDone) {
                    prevDone = curDone
                    store.updateInstalledDicts(store.repository.listDictionaries())
                    store.updateRecommendedPacks(store.repository.getRecommendedPacks())
                }
                if (next.none { it.isActive }) break
            } catch (_: Throwable) {
                break
            }
        }
    }

    val pickZipFiles = rememberMultiFilePicker(
        mimeTypes = listOf("application/zip", "application/octet-stream", "*/*"),
        extensions = listOf("zip")
    ) { picked ->
        val zips = picked.filter { it.name.lowercase().endsWith(".zip") }
        if (zips.isEmpty()) {
            store.notify("请选择 Yomitan .zip 或 Fushi .fushi.zip 词典文件")
            return@rememberMultiFilePicker
        }
        scope.launch {
            try {
                val created = store.repository.importLocalDictFiles(zips)
                store.updateDictJobs(created + store.dictJobs)
                store.notify("已加入 ${created.size} 个本地词典导入队列")
            } catch (err: Throwable) {
                store.notify("导入失败：${err.message}")
            }
        }
    }

    val countTerm = remember(dicts) { dicts.count { inferBucket(it) == "term" } }
    val countPitch = remember(dicts) { dicts.count { inferBucket(it) == "pitch" } }
    val countFreq = remember(dicts) { dicts.count { inferBucket(it) == "freq" } }
    val countKanji = remember(dicts) { dicts.count { inferBucket(it) == "kanji" } }
    val enabledCount = remember(dicts) { dicts.count { it.enabled } }

    val filteredDicts = remember(dicts, bucket, dictFilter) {
        val q = dictFilter.trim().lowercase()
        dicts.filter { d ->
            val inBucket = bucket == "all" || inferBucket(d) == bucket
            val matchQuery = q.isEmpty() || d.title.lowercase().contains(q)
            inBucket && matchQuery
        }
    }

    val filteredPacks = remember(packs, packFilter) {
        packs.filter { p ->
            when (packFilter) {
                "all" -> true
                "core" -> p.category == "zh" || p.category == "en"
                "ja" -> p.category == "ja"
                "grammar_pitch" -> p.category == "grammar" || p.category == "pitch"
                "kanji" -> p.category == "kanji"
                "freq" -> p.category == "freq"
                else -> p.category == "names" || p.category == "forms"
            }
        }
    }

    fun reorderSwap(dictId: String, dir: Int) {
        val visIdx = filteredDicts.indexOfFirst { it.id == dictId }
        val targetVisIdx = visIdx + dir
        if (visIdx < 0 || targetVisIdx !in filteredDicts.indices) return
        val neighborId = filteredDicts[targetVisIdx].id
        val idxA = dicts.indexOfFirst { it.id == dictId }
        val idxB = dicts.indexOfFirst { it.id == neighborId }
        if (idxA < 0 || idxB < 0) return
        val prev = dicts
        val next = dicts.toMutableList()
        val tmp = next[idxA]
        next[idxA] = next[idxB]
        next[idxB] = tmp
        store.updateInstalledDicts(next)
        scope.launch {
            try {
                store.updateInstalledDicts(store.repository.reorderDictionaries(next.map { it.id }))
                store.notify("已更新词典优先级")
            } catch (err: Throwable) {
                store.updateInstalledDicts(prev)
                store.notify("词典排序失败：${err.message}")
            }
        }
    }

    fun moveToTop(dictId: String) {
        if (filteredDicts.isEmpty() || filteredDicts.first().id == dictId) return
        val firstId = filteredDicts.first().id
        val idxFrom = dicts.indexOfFirst { it.id == dictId }
        if (idxFrom < 0) return
        val prev = dicts
        val next = dicts.toMutableList()
        val moved = next.removeAt(idxFrom)
        val idxTo = next.indexOfFirst { it.id == firstId }.coerceAtLeast(0)
        next.add(idxTo, moved)
        store.updateInstalledDicts(next)
        scope.launch {
            try {
                store.updateInstalledDicts(store.repository.reorderDictionaries(next.map { it.id }))
                store.notify("已将「${moved.title}」置顶")
            } catch (err: Throwable) {
                store.updateInstalledDicts(prev)
                store.notify("置顶失败：${err.message}")
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize()
        ) {
            // Display preferences card
            item(key = "__dict_display_prefs__") {
                ExpressiveCard(modifier = Modifier.widthIn(max = 860.dp).fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "词典显示",
                            fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                            fontSize = 17.sp
                        )
                        SettingSwitchRow(
                            title = "精简词头标签",
                            subtitle = "默认仅展示变形还原、第一个声调与第一个词频；关闭则显示全部",
                            checked = s.dictCompactMeta,
                            onCheckedChange = { v ->
                                store.updateSettings(
                                    { it.copy(dictCompactMeta = v) },
                                    JsonObject().apply { addProperty("dictCompactMeta", v) }
                                )
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        SettingSwitchRow(
                            title = "输入后自动查词",
                            subtitle = "输入词条后自动防抖查词，无需手动点击搜索或回车",
                            checked = s.dictAutoLookup,
                            onCheckedChange = { v ->
                                store.updateSettings(
                                    { it.copy(dictAutoLookup = v) },
                                    JsonObject().apply { addProperty("dictAutoLookup", v) }
                                )
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        SettingSwitchRow(
                            title = "语料检索点按查词",
                            subtitle = "开启后点击检索命中歌词可弹出查词卡；关闭时点击歌词直接跳转编辑器",
                            checked = s.searchTapLookup,
                            onCheckedChange = { v ->
                                store.updateSettings(
                                    { it.copy(searchTapLookup = v) },
                                    JsonObject().apply { addProperty("searchTapLookup", v) }
                                )
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        AdaptiveSettingRow(
                            title = "查词结果默认展开",
                            isCompact = isCompact
                        ) {
                            ExpressiveSegmentedControl(
                                options = listOf("first" to "仅展开第一本", "all" to "全部展开"),
                                selected = s.dictExpandMode,
                                onSelect = { m ->
                                    store.updateSettings(
                                        { it.copy(dictExpandMode = m) },
                                        JsonObject().apply { addProperty("dictExpandMode", m) }
                                    )
                                },
                                fullWidth = isCompact
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        AdaptiveSettingRow(
                            title = "词频排序方式",
                            subtitle = "默认按多本词频词典调和平均综合排序，避免单本词频缺词翻车",
                            isCompact = isCompact
                        ) {
                            ExpressiveSegmentedControl(
                                options = listOf(
                                    "harmonic" to "综合词频",
                                    "auto" to "词频顺序",
                                    "single" to "单本词频",
                                    "disabled" to "关闭"
                                ),
                                selected = s.dictFreqSortMode,
                                onSelect = { mode ->
                                    store.updateSettings(
                                        { it.copy(dictFreqSortMode = mode) },
                                        JsonObject().apply { addProperty("dictFreqSortMode", mode) }
                                    )
                                },
                                scrollable = isCompact,
                                fullWidth = false
                            )
                        }
                        if (s.dictFreqSortMode == "single") {
                            val freqDicts = dicts.filter { inferBucket(it) == "freq" && it.enabled }
                            val selectedFreqDict = freqDicts.firstOrNull { it.id == s.dictFreqSortDictId }
                            AdaptiveSettingRow(
                                title = "指定词频词典",
                                subtitle = "仅按所选词频词典的排名先后排序",
                                isCompact = isCompact
                            ) {
                                Box {
                                    ExpressiveOutlinedButton(
                                        text = selectedFreqDict?.title ?: (freqDicts.firstOrNull()?.title ?: "暂无已启用词频词典"),
                                        height = YoiyaControlSize.Pill,
                                        enabled = freqDicts.isNotEmpty(),
                                        onClick = { freqMenuExpanded = true }
                                    )
                                    ExpressiveDropdownMenu(
                                        expanded = freqMenuExpanded,
                                        onDismissRequest = { freqMenuExpanded = false }
                                    ) {
                                        freqDicts.forEach { fd ->
                                            ExpressiveMenuRow(
                                                icon = if (fd.id == s.dictFreqSortDictId) LucideIcons.Check else LucideIcons.ArrowUpDown,
                                                label = fd.title,
                                                tint = if (fd.id == s.dictFreqSortDictId) MaterialTheme.colorScheme.primary else null,
                                                onClick = {
                                                    freqMenuExpanded = false
                                                    store.updateSettings(
                                                        { it.copy(dictFreqSortDictId = fd.id) },
                                                        JsonObject().apply { addProperty("dictFreqSortDictId", fd.id) }
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        DictWebSearchSettingsBlock(store = store, isCompact = isCompact)
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            // Active download/import jobs
            if (jobs.isNotEmpty()) {
                item(key = "__dict_jobs__") {
                    ExpressiveCard(modifier = Modifier.widthIn(max = 860.dp).fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "下载与导入进度",
                                fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            jobs.take(8).forEach { j ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            j.title,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            j.message,
                                            fontSize = 12.sp,
                                            color = if (j.phase == "error") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.End
                                        )
                                    }
                                    ExpressiveProgressBar(
                                        progress = (j.progress / 100f).coerceIn(0f, 1f),
                                        height = 5.dp,
                                        fillColor = when (j.phase) {
                                            "error" -> MaterialTheme.colorScheme.error
                                            "done" -> MaterialTheme.colorScheme.tertiary
                                            else -> MaterialTheme.colorScheme.primary
                                        }
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }

            // Installed dictionaries card header (real ExpressiveCard — no drawBehind lines)
            item(key = "__installed_dicts_header__") {
                ExpressiveCard(
                    modifier = Modifier
                        .widthIn(max = 860.dp)
                        .fillMaxWidth()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.Md)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "已安装词典（$enabledCount/${dicts.size}）",
                                fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                                fontSize = 15.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            ExpressiveOutlinedButton(
                                text = "全部启用",
                                height = YoiyaControlSize.Pill,
                                onClick = {
                                    scope.launch {
                                        dicts.forEach { store.repository.toggleDictionary(it.id, true) }
                                        store.updateInstalledDicts(store.repository.listDictionaries())
                                        store.notify("已全部启用")
                                    }
                                }
                            )
                        }

                        ExpressiveSegmentedControl(
                            options = listOf(
                                "term" to "释义 ($countTerm)",
                                "pitch" to "音调 ($countPitch)",
                                "freq" to "词频 ($countFreq)",
                                "kanji" to "汉字 ($countKanji)",
                                "all" to "全部 (${dicts.size})"
                            ),
                            selected = bucket,
                            onSelect = { bucket = it },
                            scrollable = true,
                            horizontalPadding = 11.dp,
                            verticalPadding = 0.dp,
                            fontSizeSp = 12f
                        )

                        if (!isCompact) {
                            ExpressiveTextField(
                                value = dictFilter,
                                onValueChange = { dictFilter = it },
                                placeholder = "筛选已安装词典… (Ctrl+F)",
                                leadingIcon = LucideIcons.Search,
                                focusRequester = dictFilterFocus,
                                height = YoiyaControlSize.Pill,
                                modifier = Modifier.fillMaxWidth(),
                                trailingContent = if (dictFilter.isNotEmpty()) {
                                    {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .desktopHandCursor()
                                                .clickable { dictFilter = "" },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(LucideIcons.X, "清除筛选", modifier = Modifier.size(13.dp))
                                        }
                                    }
                                } else null
                            )
                        }
                    }
                }
                Spacer(Modifier.height(YoiyaSpacing.SubCardGap))
            }

            if (filteredDicts.isEmpty()) {
                item(key = "__installed_dicts_empty__") {
                    Surface(
                        modifier = Modifier.widthIn(max = 860.dp).fillMaxWidth(),
                        shape = RoundedCornerShape(YoiyaRadius.SubCard),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Text(
                            if (!store.dictSettingsLoaded) "正在读取词典列表…" else "当前分类暂无已安装词典",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = YoiyaSpacing.SubCardPaddingHorizontal, vertical = 14.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(filteredDicts, key = { _, d -> "dict:${d.id}" }) { visIdx, d ->
                    val b = inferBucket(d)
                    val (bLabel, bTone) = bucketLabelAndTone(b)
                    Box(
                        modifier = Modifier
                            .widthIn(max = 860.dp)
                            .fillMaxWidth()
                            .padding(top = if (visIdx == 0) 0.dp else YoiyaSpacing.SubCardGap)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(YoiyaRadius.SubCard),
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier.width(28.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Text(
                                            "#${visIdx + 1}",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    Text(
                                        d.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    ExpressiveSwitch(
                                        checked = d.enabled,
                                        onCheckedChange = { checked ->
                                            scope.launch {
                                                store.updateInstalledDicts(store.repository.toggleDictionary(d.id, checked))
                                            }
                                        }
                                    )
                                }

                                val statsText = buildList {
                                    if (d.termCount > 0) add("%,d 词".format(d.termCount))
                                    if (d.metaCount > 0) {
                                        val metaLbl = when (b) {
                                            "pitch" -> "音调"
                                            "freq" -> "词频"
                                            else -> "元"
                                        }
                                        add("$metaLbl %,d".format(d.metaCount))
                                    }
                                    if (d.kanjiCount > 0) add("字 %,d".format(d.kanjiCount))
                                }.joinToString(" · ").ifEmpty { "空" }

                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(start = 28.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        ExpressiveChip(bLabel, tone = bTone)
                                        Text(
                                            statsText,
                                            fontSize = 11.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(0.dp)
                                    ) {
                                        DesktopTooltip("置顶") {
                                            IconButton(
                                                enabled = visIdx > 0,
                                                onClick = { moveToTop(d.id) },
                                                modifier = Modifier.size(27.dp).desktopHandCursor()
                                            ) {
                                                Icon(LucideIcons.ArrowUpToLine, "置顶", modifier = Modifier.size(14.dp))
                                            }
                                        }
                                        DesktopTooltip("提高优先级") {
                                            IconButton(
                                                enabled = visIdx > 0,
                                                onClick = { reorderSwap(d.id, -1) },
                                                modifier = Modifier.size(27.dp).desktopHandCursor()
                                            ) {
                                                Icon(LucideIcons.ArrowUp, "提高优先级", modifier = Modifier.size(14.dp))
                                            }
                                        }
                                        DesktopTooltip("降低优先级") {
                                            IconButton(
                                                enabled = visIdx < filteredDicts.lastIndex,
                                                onClick = { reorderSwap(d.id, 1) },
                                                modifier = Modifier.size(27.dp).desktopHandCursor()
                                            ) {
                                                Icon(LucideIcons.ArrowDown, "降低优先级", modifier = Modifier.size(14.dp))
                                            }
                                        }
                                        DesktopTooltip("卸载词典") {
                                            IconButton(
                                                onClick = { pendingDelete = d },
                                                modifier = Modifier.size(27.dp).desktopHandCursor()
                                            ) {
                                                Icon(LucideIcons.Trash2, "卸载", modifier = Modifier.size(14.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Local import card
            item(key = "__dict_local_import__") {
                Spacer(Modifier.height(16.dp))
                ExpressiveCard(modifier = Modifier.widthIn(max = 860.dp).fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "导入本地词典",
                                fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                                fontSize = 16.sp,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            ExpressiveTonalButton(
                                text = "选择词典包",
                                icon = LucideIcons.Upload,
                                height = YoiyaControlSize.Pill,
                                onClick = pickZipFiles
                            )
                        }

                        Text(
                            "支持 Yomitan .zip 与 Fushi .fushi.zip 备份包，不删除原文件",
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ExpressiveTextField(
                                value = localDirPath,
                                onValueChange = { localDirPath = it },
                                placeholder = "本机词典文件夹路径",
                                leadingIcon = LucideIcons.FolderInput,
                                height = 40.dp,
                                modifier = Modifier.weight(1f)
                            )
                            if (PlatformInfo.isDesktop) {
                                ExpressiveOutlinedButton(
                                    text = "浏览…",
                                    height = 40.dp,
                                    onClick = pickDictDirectory
                                )
                            }
                            ExpressiveTonalButton(
                                text = "扫描导入",
                                enabled = !dirImporting && localDirPath.isNotBlank(),
                                height = 40.dp,
                                onClick = {
                                    dirImporting = true
                                    scope.launch {
                                        try {
                                            val created = store.repository.importLocalDictDir(localDirPath)
                                            store.updateDictJobs(created + store.dictJobs)
                                            store.notify("已扫描并开始导入 ${created.size} 个本地 .zip 词典包")
                                        } catch (err: Throwable) {
                                            store.notify("扫描目录失败：${err.message}")
                                        } finally {
                                            dirImporting = false
                                        }
                                    }
                                }
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                "GitHub 词典下载加速镜像（可选）",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            ExpressiveTextField(
                                value = s.githubMirror,
                                onValueChange = { m ->
                                    store.updateSettings(
                                        { it.copy(githubMirror = m) },
                                        JsonObject().apply { addProperty("githubMirror", m) }
                                    )
                                },
                                placeholder = "留空直连，或填 https://ghfast.top",
                                height = 40.dp,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            // Collapsible 26-pack catalog header (real ExpressiveCard — no drawBehind lines)
            item(key = "__catalog_header__") {
                ExpressiveCard(
                    modifier = Modifier
                        .widthIn(max = 860.dp)
                        .fillMaxWidth()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.Md)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .desktopHandCursor()
                                .clickable { catalogExpanded = !catalogExpanded },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "推荐词典目录（Fushi 源 · ${packs.size} 款）",
                                fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                if (catalogExpanded) LucideIcons.ChevronUp else LucideIcons.ChevronDown,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (catalogExpanded) {
                            ExpressiveSegmentedControl(
                                options = listOf(
                                    "all" to "全部 (${packs.size})",
                                    "core" to "双语",
                                    "ja" to "日日/百科",
                                    "grammar_pitch" to "语法/音调",
                                    "kanji" to "汉字",
                                    "freq" to "词频",
                                    "supp" to "专名/补充"
                                ),
                                selected = packFilter,
                                onSelect = { packFilter = it },
                                scrollable = true,
                                horizontalPadding = 10.dp,
                                verticalPadding = 0.dp,
                                fontSizeSp = 12f
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ExpressiveTonalButton(
                                    text = "推荐包中心",
                                    icon = LucideIcons.Sparkles,
                                    height = YoiyaControlSize.Pill,
                                    onClick = { store.openPackCenter() }
                                )
                                ExpressiveTonalButton(
                                    text = "推荐组合",
                                    icon = LucideIcons.Sparkles,
                                    height = YoiyaControlSize.Pill,
                                    onClick = {
                                        val bundle = packs.filter { it.recommended }.map { it.id }.toSet()
                                        selectedPacks = bundle
                                        store.notify("已勾选 Fushi 术力口推荐组合（${bundle.size} 款）")
                                    }
                                )
                                ExpressiveFilledButton(
                                    text = "下载 (${selectedPacks.size})",
                                    icon = LucideIcons.CloudDownload,
                                    enabled = selectedPacks.isNotEmpty(),
                                    height = YoiyaControlSize.Pill,
                                    onClick = {
                                        val ids = selectedPacks.toList()
                                        scope.launch {
                                            ids.forEach { pid ->
                                                try {
                                                    val job = store.repository.downloadRecommendedPack(pid)
                                                    store.updateDictJobs(listOf(job) + store.dictJobs)
                                                } catch (err: Throwable) {
                                                    store.notify("启动下载失败 ($pid)：${err.message}")
                                                }
                                            }
                                            store.notify("已加入 ${ids.size} 个词典下载队列")
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
                if (catalogExpanded && filteredPacks.isNotEmpty()) {
                    Spacer(Modifier.height(YoiyaSpacing.SubCardGap))
                }
            }

            if (catalogExpanded) {
                itemsIndexed(filteredPacks, key = { _, p -> "pack:${p.id}" }) { idx, pack ->
                    val checked = pack.id in selectedPacks
                    Box(
                        modifier = Modifier
                            .widthIn(max = 860.dp)
                            .fillMaxWidth()
                            .padding(top = if (idx == 0) 0.dp else YoiyaSpacing.SubCardGap)
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedPacks = if (checked) selectedPacks - pack.id else selectedPacks + pack.id
                                },
                            shape = RoundedCornerShape(YoiyaRadius.SubCard),
                            color = if (checked) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            border = BorderStroke(
                                width = if (checked) 1.5.dp else 1.dp,
                                color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ExpressiveCheckbox(
                                        checked = checked,
                                        onCheckedChange = {
                                            selectedPacks = if (it) selectedPacks + pack.id else selectedPacks - pack.id
                                        }
                                    )
                                    Text(
                                        pack.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (pack.installed) {
                                        ExpressiveChip("已装", tone = "primary")
                                    }
                                }
                                Text(
                                    pack.description,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    ExpressiveChip(CATEGORY_LABELS[pack.category] ?: pack.category, tone = "tertiary")
                                    ExpressiveChip(pack.estimatedSize)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!isCompact) {
            DesktopVerticalScrollbar(listState)
        }
    }

    ExpressiveAlertDialogHost(
        target = pendingDelete,
        onDismissRequest = { pendingDelete = null },
        title = { Text("卸载词典", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
        text = { del ->
            Text(
                "确定卸载「${del.title}」吗？",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        dismissButton = { _, requestDismiss ->
            ExpressiveOutlinedButton(text = "取消", onClick = requestDismiss)
        },
        confirmButton = { del, requestDismiss ->
            ExpressiveFilledButton(
                text = "卸载",
                onClick = {
                    requestDismiss()
                    scope.launch {
                        store.updateInstalledDicts(store.repository.deleteDictionary(del.id))
                        store.updateRecommendedPacks(store.repository.getRecommendedPacks())
                        store.notify("已卸载「${del.title}」")
                    }
                }
            )
        }
    )
}

@Composable
private fun DictWebSearchSettingsBlock(
    store: AppStore,
    isCompact: Boolean
) {
    val s = store.settings
    var menuExpanded by remember { mutableStateOf(false) }
    val currentKey = s.dictWebSearchEngine.ifBlank { "google" }
    val currentLabel = DICT_WEB_SEARCH_ENGINES.firstOrNull { it.first == currentKey }?.second ?: "Google"
    val isDedicatedDictSite = currentKey == "weblio" || currentKey == "jisho"

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AdaptiveSettingRow(
            title = "网页搜索引擎",
            subtitle = "点击词典弹窗 🌐 图标时使用的外部搜索站点",
            isCompact = isCompact
        ) {
            Box {
                ExpressiveOutlinedButton(
                    text = currentLabel,
                    icon = LucideIcons.Globe,
                    height = YoiyaControlSize.Pill,
                    onClick = { menuExpanded = true }
                )
                ExpressiveDropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    minWidth = 200.dp
                ) {
                    DICT_WEB_SEARCH_ENGINES.forEach { (key, label) ->
                        val selected = key == currentKey
                        ExpressiveMenuRow(
                            icon = if (selected) LucideIcons.Check else LucideIcons.Globe,
                            label = label,
                            tint = if (selected) MaterialTheme.colorScheme.primary else null,
                            onClick = {
                                menuExpanded = false
                                store.updateSettings(
                                    { it.copy(dictWebSearchEngine = key) },
                                    JsonObject().apply { addProperty("dictWebSearchEngine", key) }
                                )
                            }
                        )
                    }
                }
            }
        }

        if (!isDedicatedDictSite) {
            SettingSwitchRow(
                title = "搜索自动追加「意味」",
                subtitle = "便于通用搜索引擎优先返回日语释义与用法例句",
                checked = s.dictWebSearchAppendImi,
                onCheckedChange = { v ->
                    store.updateSettings(
                        { it.copy(dictWebSearchAppendImi = v) },
                        JsonObject().apply { addProperty("dictWebSearchAppendImi", v) }
                    )
                }
            )
        }

        if (currentKey == "custom") {
            ExpressiveFormField(
                value = s.dictWebSearchCustomUrl,
                onValueChange = { v ->
                    store.updateSettings(
                        { it.copy(dictWebSearchCustomUrl = v) },
                        JsonObject().apply { addProperty("dictWebSearchCustomUrl", v) }
                    )
                },
                label = "自定义搜索 URL 模板",
                placeholder = "https://www.google.com/search?q={q}",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "使用 {q} 作为词头占位符；若留空或非 http(s):// 地址，将自动回退至 Google。",
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
