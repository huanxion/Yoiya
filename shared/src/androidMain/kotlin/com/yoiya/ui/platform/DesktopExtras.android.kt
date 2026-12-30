package com.yoiya.ui.platform

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

actual fun Modifier.desktopHandCursor(): Modifier = this

actual fun Modifier.desktopHorizontalResizeCursor(): Modifier = this

@Composable
actual fun DesktopTooltip(
    text: String,
    content: @Composable () -> Unit
) {
    content()
}

@Composable
actual fun BoxScope.DesktopVerticalScrollbar(
    scrollState: ScrollState,
    modifier: Modifier
) {
}

@Composable
actual fun BoxScope.DesktopVerticalScrollbar(
    lazyListState: LazyListState,
    modifier: Modifier
) {
}

@Composable
actual fun BoxScope.DesktopVerticalScrollbar(
    lazyGridState: LazyGridState,
    modifier: Modifier
) {
}

@Composable
actual fun rememberDirectoryPicker(
    title: String,
    onResult: (String?) -> Unit
): () -> Unit = { onResult(null) }
