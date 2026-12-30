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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.yoiya.app.model.AiProviderConfig
import com.yoiya.ui.components.AdaptiveSettingRow
import com.yoiya.ui.components.ExpressiveAlertDialog
import com.yoiya.ui.components.ExpressiveCard
import com.yoiya.ui.components.ExpressiveChip
import com.yoiya.ui.components.ExpressiveDropdownMenu
import com.yoiya.ui.components.ExpressiveFormField
import com.yoiya.ui.components.ExpressiveMenuRow
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveSubCard
import com.yoiya.ui.platform.DesktopVerticalScrollbar
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.components.ExpressiveSegmentedControl
import com.yoiya.ui.components.ExpressiveTextPillButton
import com.yoiya.ui.components.ExpressiveTogglePill
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.state.AppStore
import com.yoiya.ui.theme.YoiyaControlSize
import com.yoiya.ui.theme.YoiyaRadius
import com.yoiya.ui.theme.YoiyaSpacing
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AiSettingsSection(
    store: AppStore,
    isCompact: Boolean,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val s = store.settings
    val providers = s.aiProviders
    var activeProvId by remember(s.aiProvider) { mutableStateOf(s.aiProvider.ifBlank { "deepseek" }) }
    var testingKey by remember { mutableStateOf<String?>(null) }
    var fetchingModels by remember { mutableStateOf(false) }

    val selectedProv = providers.firstOrNull { it.id == activeProvId } ?: providers.firstOrNull()

    fun saveProviders(next: List<AiProviderConfig>, nextDefault: String = s.aiProvider) {
        val arr = JsonArray().apply { next.forEach { add(it.toJson()) } }
        val patch = JsonObject().apply {
            add("aiProviders", arr)
            if (nextDefault != s.aiProvider) addProperty("aiProvider", nextDefault)
        }
        store.updateSettings(
            { it.copy(aiProviders = next, aiProvider = nextDefault) },
            patch
        )
    }

    fun updateProvider(id: String, transform: (AiProviderConfig) -> AiProviderConfig) {
        saveProviders(providers.map { if (it.id == id) transform(it) else it })
    }

    val providerListContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            providers.forEach { p ->
                val isSelected = selectedProv?.id == p.id
                val isReady = (p.apiKey.isNotBlank() || p.id == "ollama") && p.enabled
                val isDefault = s.aiProvider == p.id
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { activeProvId = p.id },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else Color.Transparent
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isReady) Color(0xFF2E7D32) else MaterialTheme.colorScheme.outlineVariant
                                )
                        )
                        Text(
                            text = p.name,
                            fontSize = 13.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isDefault) ExpressiveChip("默认", tone = "primary")
                    }
                }
            }
        }
    }

    val providerDetailContent: @Composable () -> Unit = {
        val prov = selectedProv
        if (prov != null) {
            var protocolExpanded by remember(prov.id) { mutableStateOf(false) }
            ExpressiveSubCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(YoiyaSpacing.CardPadding)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.Md)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                prov.name,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.clickable {
                                    updateProvider(prov.id) { it.copy(enabled = !it.enabled) }
                                }
                            ) {
                                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                                    Checkbox(
                                        checked = prov.enabled,
                                        onCheckedChange = { checked ->
                                            updateProvider(prov.id) { it.copy(enabled = checked) }
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Text("启用", fontSize = 12.sp, maxLines = 1, softWrap = false)
                            }
                        }

                        ExpressiveTonalButton(
                            text = if (testingKey == prov.id) "测试中…" else "测试连接",
                            icon = LucideIcons.CheckCircle2,
                            enabled = testingKey != prov.id,
                            height = YoiyaControlSize.Pill,
                            onClick = {
                                testingKey = prov.id
                                scope.launch {
                                    try {
                                        val sample = store.repository.testAiProvider(prov.id, s, prov)
                                        store.notify("连接成功！示例输出：$sample")
                                    } catch (err: Throwable) {
                                        store.notify("连接测试失败：${err.message}")
                                    } finally {
                                        testingKey = null
                                    }
                                }
                            }
                        )

                        if (prov.isCustom) {
                            IconButton(
                                onClick = {
                                    val next = providers.filterNot { it.id == prov.id }
                                    val nextDef = if (s.aiProvider == prov.id) next.firstOrNull()?.id ?: "deepseek" else s.aiProvider
                                    saveProviders(next, nextDef)
                                    activeProvId = next.firstOrNull()?.id ?: "deepseek"
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(LucideIcons.Trash2, "删除自定义服务商", modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    if (s.aiProvider != prov.id) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Start
                        ) {
                            ExpressiveOutlinedButton(
                                text = "设为默认 AI",
                                height = YoiyaControlSize.Pill,
                                onClick = {
                                    store.updateSettings(
                                        { it.copy(aiProvider = prov.id) },
                                        JsonObject().apply { addProperty("aiProvider", prov.id) }
                                    )
                                    store.notify("已将 ${prov.name} 设为默认 AI")
                                }
                            )
                        }
                    }

                    if (prov.isCustom) {
                        ExpressiveFormField(
                            value = prov.name,
                            onValueChange = { v -> updateProvider(prov.id) { it.copy(name = v) } },
                            label = "服务商名称",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        ExposedDropdownMenuBox(
                            expanded = protocolExpanded,
                            onExpandedChange = { protocolExpanded = it }
                        ) {
                            ExpressiveFormField(
                                value = when (prov.protocol) {
                                    "gemini" -> "Google Gemini"
                                    "anthropic" -> "Anthropic Claude"
                                    else -> "OpenAI 兼容"
                                },
                                onValueChange = {},
                                readOnly = true,
                                label = "接口协议",
                                trailingContent = { ExposedDropdownMenuDefaults.TrailingIcon(protocolExpanded) },
                                inputModifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true),
                                modifier = Modifier.fillMaxWidth()
                            )
                            ExpressiveDropdownMenu(
                                expanded = protocolExpanded,
                                onDismissRequest = { protocolExpanded = false },
                                minWidth = 220.dp
                            ) {
                                listOf(
                                    "openai" to "OpenAI 兼容",
                                    "gemini" to "Google Gemini",
                                    "anthropic" to "Anthropic Claude"
                                ).forEach { (key, label) ->
                                    val selected = prov.protocol == key
                                    ExpressiveMenuRow(
                                        icon = if (selected) LucideIcons.Check else LucideIcons.Globe,
                                        label = label,
                                        tint = if (selected) MaterialTheme.colorScheme.primary else null,
                                        onClick = {
                                            protocolExpanded = false
                                            updateProvider(prov.id) { it.copy(protocol = key) }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    ExpressiveFormField(
                        value = prov.apiKey,
                        onValueChange = { v -> updateProvider(prov.id) { it.copy(apiKey = v) } },
                        label = "API Key",
                        placeholder = if (prov.id == "ollama") "本地 Ollama 可留空或填 ollama" else "输入 ${prov.name} API Key",
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    ExpressiveFormField(
                        value = prov.baseUrl,
                        onValueChange = { v -> updateProvider(prov.id) { it.copy(baseUrl = v) } },
                        label = "API Base URL",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    AiModelSelector(
                        prov = prov,
                        fetchingModels = fetchingModels,
                        onFetchModels = {
                            fetchingModels = true
                            scope.launch {
                                try {
                                    val models = store.repository.fetchAiModels(prov)
                                    if (models.isEmpty()) {
                                        store.notify("接口返回模型列表为空")
                                    } else {
                                        updateProvider(prov.id) {
                                            it.copy(models = models, model = it.model.ifBlank { models.first() })
                                        }
                                        store.notify("已获取 ${models.size} 个模型")
                                    }
                                } catch (err: Throwable) {
                                    store.notify("获取模型列表失败：${err.message}")
                                } finally {
                                    fetchingModels = false
                                }
                            }
                        },
                        onSelectModel = { m -> updateProvider(prov.id) { it.copy(model = m) } }
                    )
                }
            }
        }
    }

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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        LucideIcons.Sparkles,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        "AI 模型服务商",
                        fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                        fontSize = 16.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    ExpressiveTonalButton(
                        text = "添加自定义",
                        icon = LucideIcons.Plus,
                        height = YoiyaControlSize.Pill,
                        onClick = {
                            val newId = "custom_${java.lang.Long.toString(System.currentTimeMillis(), 36)}"
                            val newProv = AiProviderConfig(
                                id = newId,
                                name = "自定义中转站",
                                protocol = "openai",
                                apiKey = "",
                                baseUrl = "https://api.example.com/v1",
                                model = "",
                                models = emptyList(),
                                enabled = true,
                                isCustom = true
                            )
                            saveProviders(providers + newProv)
                            activeProvId = newId
                            store.notify("已添加自定义提供商，请在配置中填入地址与密钥")
                        }
                    )
                }

                if (isCompact) {
                    providerListContent()
                    providerDetailContent()
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(modifier = Modifier.width(196.dp)) {
                            providerListContent()
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            providerDetailContent()
                        }
                    }
                }
            }
        }

        // System Prompt as its own equal-width top-level card (fixes Screenshot 10 width mismatch)
        ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
            ExpressiveFormField(
                value = s.systemPrompt,
                onValueChange = { v ->
                    store.updateSettings(
                        { it.copy(systemPrompt = v) },
                        JsonObject().apply { addProperty("systemPrompt", v) }
                    )
                },
                label = "系统提示词（System Prompt）",
                singleLine = false,
                minLines = 4,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // DeepL Card
        ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "DeepL API",
                        fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                        fontSize = 16.5.sp,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    ExpressiveTonalButton(
                        text = if (testingKey == "deepl") "测试中…" else "测试连接",
                        icon = LucideIcons.CheckCircle2,
                        enabled = testingKey != "deepl",
                        height = YoiyaControlSize.Pill,
                        onClick = {
                            testingKey = "deepl"
                            scope.launch {
                                try {
                                    val sample = store.repository.testAiProvider("deepl", s)
                                    store.notify("连接成功！示例输出：$sample")
                                } catch (err: Throwable) {
                                    store.notify("连接测试失败：${err.message}")
                                } finally {
                                    testingKey = null
                                }
                            }
                        }
                    )
                }

                AdaptiveSettingRow(
                    title = "接口模式",
                    isCompact = isCompact
                ) {
                    ExpressiveSegmentedControl(
                        options = listOf("free" to "Free 免费", "pro" to "Pro 专业", "custom" to "DeepLX"),
                        selected = s.deeplMode,
                        onSelect = { m ->
                            store.updateSettings(
                                { it.copy(deeplMode = m) },
                                JsonObject().apply { addProperty("deeplMode", m) }
                            )
                        },
                        fullWidth = isCompact
                    )
                }

                ExpressiveFormField(
                    value = s.deeplApiKey,
                    onValueChange = { v ->
                        store.updateSettings(
                            { it.copy(deeplApiKey = v) },
                            JsonObject().apply { addProperty("deeplApiKey", v) }
                        )
                    },
                    label = "DeepL API Key（DeepLX 无密钥时可留空）",
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (s.deeplMode == "custom") {
                    ExpressiveFormField(
                        value = s.deeplCustomUrl,
                        onValueChange = { v ->
                            store.updateSettings(
                                { it.copy(deeplCustomUrl = v) },
                                JsonObject().apply { addProperty("deeplCustomUrl", v) }
                            )
                        },
                        label = "自定义端点",
                        placeholder = "如 http://127.0.0.1:1188/translate",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiModelSelector(
    prov: AiProviderConfig,
    fetchingModels: Boolean,
    onFetchModels: () -> Unit,
    onSelectModel: (String) -> Unit
) {
    var pickerOpen by remember(prov.id) { mutableStateOf(false) }

    val quickModels = remember(prov.models, prov.model) {
        val initial = prov.models.take(8)
        if (prov.model.isNotBlank() && prov.model in prov.models && prov.model !in initial) {
            listOf(prov.model) + prov.models.filterNot { it == prov.model }.take(7)
        } else {
            initial
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ExpressiveFormField(
            value = prov.model,
            onValueChange = onSelectModel,
            label = "默认模型",
            labelTrailing = {
                ExpressiveOutlinedButton(
                    text = if (fetchingModels) "获取中…" else "获取模型",
                    icon = LucideIcons.RefreshCw,
                    enabled = !fetchingModels,
                    height = YoiyaControlSize.Pill,
                    onClick = onFetchModels
                )
            },
            placeholder = "输入或选择模型 ID",
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (quickModels.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickModels.forEach { m ->
                    ExpressiveTogglePill(
                        text = m,
                        selected = prov.model == m,
                        onClick = { onSelectModel(m) }
                    )
                }
            }
        }

        if (prov.models.size > quickModels.size) {
            Row(modifier = Modifier.fillMaxWidth()) {
                ExpressiveOutlinedButton(
                    text = "浏览全部 ${prov.models.size} 个模型",
                    icon = LucideIcons.Search,
                    onClick = { pickerOpen = true }
                )
            }
        }
    }

    AiModelPickerDialog(
        visible = pickerOpen,
        providerName = prov.name,
        currentModel = prov.model,
        models = prov.models,
        onSelect = { m ->
            onSelectModel(m)
            pickerOpen = false
        },
        onDismiss = { pickerOpen = false }
    )
}

@Composable
private fun AiModelPickerDialog(
    visible: Boolean,
    providerName: String,
    currentModel: String,
    models: List<String>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(models, query) {
        val q = query.trim()
        if (q.isEmpty()) models else models.filter { it.contains(q, ignoreCase = true) }
    }

    ExpressiveAlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        maxWidth = 480.dp,
        title = {
            Text(
                text = "选择模型 · $providerName",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ExpressiveFormField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索模型 ID…",
                    leadingIcon = LucideIcons.Search,
                    trailingContent = if (query.isNotEmpty()) {
                        {
                            IconButton(
                                onClick = { query = "" },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(LucideIcons.X, contentDescription = "清空", modifier = Modifier.size(14.dp))
                            }
                        }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "共 ${filtered.size} / ${models.size} 个模型",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(filtered, key = { it }) { modelId ->
                        val selected = modelId == currentModel
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .desktopHandCursor()
                                .clickable { onSelect(modelId) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = modelId,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (selected) {
                                    Icon(
                                        LucideIcons.Check,
                                        contentDescription = "已选中",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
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
            ExpressiveTextPillButton(text = "关闭", onClick = requestDismiss)
        }
    )
}
