package com.yoiya.ui.platform

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect

/**
 * Window chrome hooks supplied by Desktop merged-titlebar shell.
 * Null on Android or standard decorated windows.
 */
data class DesktopWindowChrome(
    val isMaximized: Boolean,
    val isMaximizeHovered: Boolean = false,
    val isCloseHovered: Boolean = false,
    val nativeSnapLayoutsSupported: Boolean = false,
    val onMinimize: () -> Unit,
    val onToggleMaximize: () -> Unit,
    val onClose: () -> Unit,
    val onTitleBarBoundsChanged: ((Rect) -> Unit)? = null,
    val onMinButtonBoundsChanged: ((Rect) -> Unit)? = null,
    val onMaxButtonBoundsChanged: ((Rect) -> Unit)? = null,
    val onCloseButtonBoundsChanged: ((Rect) -> Unit)? = null,
    val draggableArea: @Composable (Modifier, @Composable () -> Unit) -> Unit
)

val LocalDesktopWindowChrome = compositionLocalOf<DesktopWindowChrome?> { null }

expect fun Modifier.desktopHandCursor(): Modifier

expect fun Modifier.desktopHorizontalResizeCursor(): Modifier

@Composable
expect fun DesktopTooltip(
    text: String,
    content: @Composable () -> Unit
)

@Composable
expect fun BoxScope.DesktopVerticalScrollbar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier
)

@Composable
expect fun BoxScope.DesktopVerticalScrollbar(
    lazyListState: LazyListState,
    modifier: Modifier = Modifier
)

@Composable
expect fun BoxScope.DesktopVerticalScrollbar(
    lazyGridState: LazyGridState,
    modifier: Modifier = Modifier
)

@Composable
expect fun rememberDirectoryPicker(
    title: String = "选择文件夹",
    onResult: (String?) -> Unit
): () -> Unit
