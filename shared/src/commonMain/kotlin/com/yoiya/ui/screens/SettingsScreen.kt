package com.yoiya.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yoiya.app.model.ResolvedThemeSeedInfo
import com.yoiya.ui.components.ExpressiveSegmentedControl
import com.yoiya.ui.components.ExpressiveSlideDurationMs
import com.yoiya.ui.components.ExpressiveSlideEasing
import com.yoiya.ui.components.ExpressiveStickyHeader
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.navigation.KeepAliveSlideHost
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.screens.settings.AiSettingsSection
import com.yoiya.ui.screens.settings.AppearanceSettingsSection
import com.yoiya.ui.screens.settings.DictionarySettingsSection
import com.yoiya.ui.screens.settings.LyricSourcesSettingsSection
import com.yoiya.ui.screens.settings.SyncBackupSettingsSection
import com.yoiya.ui.state.AppStore
import com.yoiya.ui.state.SettingsSection
import com.yoiya.ui.theme.LocalMobileDockMetrics
import com.yoiya.ui.theme.YoiyaControlSize
import com.yoiya.ui.theme.YoiyaRadius
import com.yoiya.ui.theme.YoiyaSpacing

private fun iconForSettingsSection(section: SettingsSection): ImageVector = when (section) {
    SettingsSection.Appearance -> LucideIcons.Palette
    SettingsSection.Sources -> LucideIcons.Globe
    SettingsSection.Dictionaries -> LucideIcons.BookA
    SettingsSection.Ai -> LucideIcons.Sparkles
    SettingsSection.Network -> LucideIcons.Smartphone
}

@Composable
fun SettingsScreen(
    store: AppStore,
    isCompact: Boolean,
    resolvedThemeInfo: ResolvedThemeSeedInfo
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Identical sticky header coordinates as ProjectsScreen so `设置` and `项目` align pixel-for-pixel
        ExpressiveStickyHeader(
            title = "设置",
            isCompact = isCompact
        )

        if (isCompact) {
            val mobilePadding = PaddingValues(
                start = YoiyaSpacing.PageHorizontalCompact,
                end = YoiyaSpacing.PageHorizontalCompact,
                top = YoiyaSpacing.Xs,
                bottom = LocalMobileDockMetrics.current.listBottomClearance
            )
            Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Box(
                    modifier = Modifier.padding(
                        start = YoiyaSpacing.PageHorizontalCompact,
                        end = YoiyaSpacing.PageHorizontalCompact,
                        top = YoiyaSpacing.Xs,
                        bottom = 10.dp
                    )
                ) {
                    ExpressiveSegmentedControl(
                        options = SettingsSection.entries.map { it to it.label },
                        selected = store.settingsSection,
                        onSelect = { store.selectSettingsSection(it) },
                        scrollable = true,
                        height = YoiyaControlSize.Pill,
                        horizontalPadding = 12.dp
                    )
                }

                KeepAliveSlideHost(
                    currentKey = store.settingsSection,
                    keyOrder = { it.ordinal },
                    horizontal = true,
                    enterDurationMs = ExpressiveSlideDurationMs,
                    exitDurationMs = ExpressiveSlideDurationMs,
                    enterEasing = ExpressiveSlideEasing,
                    exitEasing = ExpressiveSlideEasing,
                    enterOffsetPx = { it },
                    exitOffsetPx = { it },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) { activeSec ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        when (activeSec) {
                            SettingsSection.Appearance -> AppearanceSettingsSection(store, resolvedThemeInfo, isCompact = true, contentPadding = mobilePadding)
                            SettingsSection.Sources -> LyricSourcesSettingsSection(store, isCompact = true, contentPadding = mobilePadding)
                            SettingsSection.Dictionaries -> DictionarySettingsSection(store, isCompact = true, contentPadding = mobilePadding)
                            SettingsSection.Ai -> AiSettingsSection(store, isCompact = true, contentPadding = mobilePadding)
                            SettingsSection.Network -> SyncBackupSettingsSection(store, isCompact = true, contentPadding = mobilePadding)
                        }
                    }
                }
            }
        } else {
            val desktopPadding = PaddingValues(
                start = 0.dp,
                end = YoiyaSpacing.DesktopScrollbarGutter,
                top = 0.dp,
                bottom = YoiyaSpacing.Xxl
            )
            // Dividerless desktop 2-pane settings layout aligned to the shared 24dp page anchor
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(
                        start = YoiyaSpacing.PageHorizontalDesktop,
                        end = YoiyaSpacing.PageHorizontalDesktop,
                        bottom = YoiyaSpacing.Lg
                    ),
                horizontalArrangement = Arrangement.spacedBy(YoiyaSpacing.DesktopPaneGap)
            ) {
                Column(
                    modifier = Modifier
                        .width(200.dp)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.Xs)
                ) {
                    SettingsSection.entries.forEach { section ->
                        val selected = store.settingsSection == section
                        val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
                        val fg = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(YoiyaRadius.SubCard))
                                .background(bg)
                                .desktopHandCursor()
                                .clickable { store.selectSettingsSection(section) }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = iconForSettingsSection(section),
                                contentDescription = null,
                                tint = fg,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = section.label,
                                color = fg,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                KeepAliveSlideHost(
                    currentKey = store.settingsSection,
                    keyOrder = { it.ordinal },
                    horizontal = false,
                    enterDurationMs = 220,
                    exitDurationMs = 150,
                    enterEasing = ExpressiveSlideEasing,
                    exitEasing = ExpressiveSlideEasing,
                    enterFadeDurationMs = 180,
                    exitFadeDurationMs = 120,
                    enterFadeEasing = LinearEasing,
                    exitFadeEasing = LinearEasing,
                    enterOffsetPx = { h -> (h / 18).coerceIn(24, 56) },
                    exitOffsetPx = { h -> (h / 22).coerceIn(18, 44) },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) { activeSec ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        when (activeSec) {
                            SettingsSection.Appearance -> AppearanceSettingsSection(store, resolvedThemeInfo, isCompact = false, contentPadding = desktopPadding)
                            SettingsSection.Sources -> LyricSourcesSettingsSection(store, isCompact = false, contentPadding = desktopPadding)
                            SettingsSection.Dictionaries -> DictionarySettingsSection(store, isCompact = false, contentPadding = desktopPadding)
                            SettingsSection.Ai -> AiSettingsSection(store, isCompact = false, contentPadding = desktopPadding)
                            SettingsSection.Network -> SyncBackupSettingsSection(store, isCompact = false, contentPadding = desktopPadding)
                        }
                    }
                }
            }
        }
    }
}
