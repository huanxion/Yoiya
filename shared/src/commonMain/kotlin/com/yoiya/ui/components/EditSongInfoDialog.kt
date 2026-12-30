package com.yoiya.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import com.yoiya.ui.icons.LucideIcons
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yoiya.app.model.SongProjectSummary
import com.yoiya.app.model.SongSearchCandidate
import com.yoiya.app.repo.YoiyaRepository
import com.yoiya.ui.platform.rememberCompressedImagePicker
import com.yoiya.ui.theme.YoiyaBorder
import com.yoiya.ui.theme.YoiyaControlSize
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditSongInfoDialog(
    item: SongProjectSummary?,
    repository: YoiyaRepository,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onNotify: (String) -> Unit
) {
    ExpressiveDialogHost(
        target = item,
        onDismissRequest = onDismiss
    ) { currentItem, requestDismiss ->
        EditSongInfoDialogContent(
            item = currentItem,
            repository = repository,
            onDismiss = requestDismiss,
            onSaved = onSaved,
            onNotify = onNotify
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditSongInfoDialogContent(
    item: SongProjectSummary,
    repository: YoiyaRepository,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onNotify: (String) -> Unit
) {
    val scope = rememberCoroutineScope()

    var title by remember(item.id) { mutableStateOf(item.title) }
    var translatedTitle by remember(item.id) { mutableStateOf(item.translatedTitle) }
    var artist by remember(item.id) { mutableStateOf(item.artist) }
    var vocalist by remember(item.id) { mutableStateOf(item.vocalist) }
    var album by remember(item.id) { mutableStateOf(item.album) }
    var coverUrl by remember(item.id) { mutableStateOf(item.coverUrl) }
    var youtubeUrl by remember(item.id) { mutableStateOf(item.youtubeUrl) }
    var kind by remember(item.id) { mutableStateOf(item.kind) }

    var saving by remember { mutableStateOf(false) }
    var searchingCover by remember { mutableStateOf(false) }
    var coverCandidates by remember(item.id) { mutableStateOf<List<SongSearchCandidate>>(emptyList()) }

    val pickImage = rememberCompressedImagePicker(maxSizePx = 600, jpegQuality = 85) { dataUrl ->
        if (dataUrl != null) {
            coverUrl = dataUrl
            onNotify("已载入本地封面图片")
        }
    }

    LaunchedEffect(item.id) {
        saving = false
        searchingCover = false
    }

    Surface(
        modifier = Modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth()
            .heightIn(max = 660.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 0.dp,
        border = YoiyaBorder.cardBorder(),
        shadowElevation = 14.dp
    ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 22.dp, end = 10.dp, top = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "修改歌曲信息",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(LucideIcons.X, contentDescription = "关闭", modifier = Modifier.size(20.dp))
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CoverImage(
                            coverUrl = coverUrl,
                            title = title.ifBlank { item.title },
                            coversDir = repository.coversDir,
                            modifier = Modifier.size(84.dp),
                            cornerRadius = 18.dp,
                            placeholderFontSizeSp = 14
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "封面图片",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ExpressiveTonalButton(
                                    text = "选择图片",
                                    icon = LucideIcons.ImagePlus,
                                    height = YoiyaControlSize.Pill,
                                    onClick = pickImage
                                )
                                ExpressiveOutlinedButton(
                                    text = if (searchingCover) "搜索中…" else "搜封面",
                                    icon = if (searchingCover) null else LucideIcons.Search,
                                    enabled = !searchingCover,
                                    height = YoiyaControlSize.Pill,
                                    onClick = {
                                        val q = title.ifBlank { item.title }.trim()
                                        if (q.isEmpty()) {
                                            onNotify("请先填写曲名")
                                            return@ExpressiveOutlinedButton
                                        }
                                        searchingCover = true
                                        scope.launch {
                                            try {
                                                val list = repository.searchSongs(q).filter { it.coverUrl.isNotBlank() }
                                                coverCandidates = list
                                                if (list.isEmpty()) onNotify("未搜索到带封面的结果")
                                            } catch (err: Throwable) {
                                                onNotify("搜封面失败：${err.message}")
                                            } finally {
                                                searchingCover = false
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }

                    ExpressiveFormField(
                        value = coverUrl,
                        onValueChange = { coverUrl = it },
                        label = "封面链接 (URL) 或本地图片",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingContent = if (coverUrl.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { coverUrl = "" },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(LucideIcons.X, contentDescription = "清空封面", modifier = Modifier.size(16.dp))
                                }
                            }
                        } else null
                    )

                    if (coverCandidates.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            coverCandidates.forEach { c ->
                                val selected = coverUrl == c.coverUrl
                                Surface(
                                    modifier = Modifier
                                        .width(86.dp)
                                        .clickable {
                                            coverUrl = c.coverUrl
                                            if (artist.isBlank() && c.artist.isNotBlank()) artist = c.artist
                                            if (vocalist.isBlank() && c.vocalist.isNotBlank()) vocalist = c.vocalist
                                            if (album.isBlank() && c.album.isNotBlank()) album = c.album
                                            if (youtubeUrl.isBlank() && c.youtubeUrl.isNotBlank()) youtubeUrl = c.youtubeUrl
                                            onNotify("已应用「${c.title}」的封面")
                                        },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                    ),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Column(modifier = Modifier.padding(4.dp)) {
                                        CoverImage(
                                            coverUrl = c.coverUrl,
                                            title = c.title,
                                            coversDir = repository.coversDir,
                                            modifier = Modifier.fillMaxWidth().height(76.dp),
                                            cornerRadius = 10.dp
                                        )
                                        Text(
                                            text = c.title,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("所属分类", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
                        ExpressiveSegmentedControl(
                            options = listOf("project" to "翻译", "reference" to "参考库"),
                            selected = kind,
                            onSelect = { kind = it },
                            fullWidth = true
                        )
                    }

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val twoCol = maxWidth >= 460.dp
                        if (twoCol) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    ExpressiveFormField(
                                        value = title,
                                        onValueChange = { title = it },
                                        label = "曲名 / 原标题 *",
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    ExpressiveFormField(
                                        value = translatedTitle,
                                        onValueChange = { translatedTitle = it },
                                        label = "中文译名",
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    ExpressiveFormField(
                                        value = artist,
                                        onValueChange = { artist = it },
                                        label = "作者 / P主",
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    ExpressiveFormField(
                                        value = vocalist,
                                        onValueChange = { vocalist = it },
                                        label = "演唱 / 歌姬",
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    ExpressiveFormField(
                                        value = album,
                                        onValueChange = { album = it },
                                        label = "专辑",
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    ExpressiveFormField(
                                        value = youtubeUrl,
                                        onValueChange = { youtubeUrl = it },
                                        label = "YouTube / MV 链接",
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                ExpressiveFormField(
                                    value = title,
                                    onValueChange = { title = it },
                                    label = "曲名 / 原标题 *",
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                ExpressiveFormField(
                                    value = translatedTitle,
                                    onValueChange = { translatedTitle = it },
                                    label = "中文译名",
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                ExpressiveFormField(
                                    value = artist,
                                    onValueChange = { artist = it },
                                    label = "作者 / P主",
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                ExpressiveFormField(
                                    value = vocalist,
                                    onValueChange = { vocalist = it },
                                    label = "演唱 / 歌姬",
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                ExpressiveFormField(
                                    value = album,
                                    onValueChange = { album = it },
                                    label = "专辑",
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                ExpressiveFormField(
                                    value = youtubeUrl,
                                    onValueChange = { youtubeUrl = it },
                                    label = "YouTube / MV 链接",
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExpressiveOutlinedButton(
                        text = "取消",
                        enabled = !saving,
                        onClick = onDismiss
                    )
                    ExpressiveFilledButton(
                        text = if (saving) "保存中…" else "保存",
                        enabled = !saving,
                        onClick = {
                            val trimmed = title.trim()
                            if (trimmed.isEmpty()) {
                                onNotify("曲名不能为空")
                                return@ExpressiveFilledButton
                            }
                            saving = true
                            scope.launch {
                                try {
                                    repository.updateProjectInfo(
                                        id = item.id,
                                        title = trimmed,
                                        translatedTitle = translatedTitle.trim(),
                                        artist = artist.trim(),
                                        vocalist = vocalist.trim(),
                                        album = album.trim(),
                                        coverUrl = coverUrl.trim(),
                                        youtubeUrl = youtubeUrl.trim(),
                                        kind = kind
                                    )
                                    onNotify("已更新歌曲信息")
                                    onSaved()
                                    onDismiss()
                                } catch (err: Throwable) {
                                    onNotify("保存失败：${err.message}")
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    )
                }
            }
        }
    }
