package com.yoiya.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Exact 2px-stroke Lucide icons extracted directly from lucide-react v0.511.0
 * to preserve 1:1 visual parity with the Yoiya WebView UI.
 */
object LucideIcons {
    private fun build(name: String, paths: List<String>, strokeWidth: Float = 2f): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        )
        for (d in paths) {
            builder.addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = strokeWidth,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }
        return builder.build()
    }

    val Folder: ImageVector by lazy {
        build("Folder", listOf(
            "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z"
        ))
    }

    val SeparatorHorizontal: ImageVector by lazy {
        build("SeparatorHorizontal", listOf(
            "M3 12h18",
            "m8 8 4-4 4 4",
            "m16 16-4 4-4-4"
        ))
    }

    val BookA: ImageVector by lazy {
        build("BookA", listOf(
            "M4 19.5v-15A2.5 2.5 0 0 1 6.5 2H19a1 1 0 0 1 1 1v18a1 1 0 0 1-1 1H6.5a1 1 0 0 1 0-5H20",
            "m8 13 4-7 4 7",
            "M9.1 11h5.7"
        ))
    }

    val Search: ImageVector by lazy {
        build("Search", listOf(
            "m21 21-4.34-4.34",
            "M3 11a8 8 0 1 0 16 0a8 8 0 1 0 -16 0"
        ))
    }

    val Settings: ImageVector by lazy {
        build("Settings", listOf(
            "M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z",
            "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0"
        ))
    }

    val PenLine: ImageVector by lazy {
        build("PenLine", listOf(
            "M12 20h9",
            "M16.376 3.622a1 1 0 0 1 3.002 3.002L7.368 18.635a2 2 0 0 1-.855.506l-2.872.838a.5.5 0 0 1-.62-.62l.838-2.872a2 2 0 0 1 .506-.854z"
        ))
    }

    val Menu: ImageVector by lazy {
        build("Menu", listOf(
            "M4 12h16",
            "M4 18h16",
            "M4 6h16"
        ))
    }

    val MoreVertical: ImageVector by lazy {
        build("MoreVertical", listOf(
            "M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M11 5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M11 19a1 1 0 1 0 2 0a1 1 0 1 0 -2 0"
        ))
    }

    val ImageDown: ImageVector by lazy {
        build("ImageDown", listOf(
            "M10.3 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v10l-3.1-3.1a2 2 0 0 0-2.814.014L6 21",
            "m14 19 3 3v-5.5",
            "m17 22 3-3",
            "M7 9a2 2 0 1 0 4 0a2 2 0 1 0 -4 0"
        ))
    }

    val Import: ImageVector by lazy {
        build("Import", listOf(
            "M12 3v12",
            "m8 11 4 4 4-4",
            "M8 5H4a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2h-4"
        ))
    }

    val Music2: ImageVector by lazy {
        build("Music2", listOf(
            "M4 18a4 4 0 1 0 8 0a4 4 0 1 0 -8 0",
            "M12 18V2l7 4"
        ))
    }

    val Pencil: ImageVector by lazy {
        build("Pencil", listOf(
            "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z",
            "m15 5 4 4"
        ))
    }

    val ArrowLeftRight: ImageVector by lazy {
        build("ArrowLeftRight", listOf(
            "M8 3 4 7l4 4",
            "M4 7h16",
            "m16 21 4-4-4-4",
            "M20 17H4"
        ))
    }

    val Trash2: ImageVector by lazy {
        build("Trash2", listOf(
            "M3 6h18",
            "M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6",
            "M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2",
            "M10 11L10 17",
            "M14 11L14 17"
        ))
    }

    val X: ImageVector by lazy {
        build("X", listOf(
            "M18 6 6 18",
            "m6 6 12 12"
        ))
    }

    val ImagePlus: ImageVector by lazy {
        build("ImagePlus", listOf(
            "M16 5h6",
            "M19 2v6",
            "M21 11.5V19a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h7.5",
            "m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21",
            "M7 9a2 2 0 1 0 4 0a2 2 0 1 0 -4 0"
        ))
    }

    val Upload: ImageVector by lazy {
        build("Upload", listOf(
            "M12 3v12",
            "m17 8-5-5-5 5",
            "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"
        ))
    }

    val FolderInput: ImageVector by lazy {
        build("FolderInput", listOf(
            "M2 9V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H20a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-1",
            "M2 13h10",
            "m9 16 3-3-3-3"
        ))
    }

    val FileText: ImageVector by lazy {
        build("FileText", listOf(
            "M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z",
            "M14 2v4a2 2 0 0 0 2 2h4",
            "M10 9H8",
            "M16 13H8",
            "M16 17H8"
        ))
    }

    val Palette: ImageVector by lazy {
        build("Palette", listOf(
            "M12 22a1 1 0 0 1 0-20 10 9 0 0 1 10 9 5 5 0 0 1-5 5h-2.25a1.75 1.75 0 0 0-1.4 2.8l.3.4a1.75 1.75 0 0 1-1.4 2.8z",
            "M13 6.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0",
            "M17 10.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0",
            "M6 12.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0",
            "M8 7.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0"
        ))
    }

    val SlidersHorizontal: ImageVector by lazy {
        build("SlidersHorizontal", listOf(
            "M21 4L14 4",
            "M10 4L3 4",
            "M21 12L12 12",
            "M8 12L3 12",
            "M21 20L16 20",
            "M12 20L3 20",
            "M14 2L14 6",
            "M8 10L8 14",
            "M16 18L16 22"
        ))
    }

    val Globe: ImageVector by lazy {
        build("Globe", listOf(
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
            "M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20",
            "M2 12h20"
        ))
    }

    val Sparkles: ImageVector by lazy {
        build("Sparkles", listOf(
            "M9.937 15.5A2 2 0 0 0 8.5 14.063l-6.135-1.582a.5.5 0 0 1 0-.962L8.5 9.936A2 2 0 0 0 9.937 8.5l1.582-6.135a.5.5 0 0 1 .963 0L14.063 8.5A2 2 0 0 0 15.5 9.937l6.135 1.581a.5.5 0 0 1 0 .964L15.5 14.063a2 2 0 0 0-1.437 1.437l-1.582 6.135a.5.5 0 0 1-.963 0z",
            "M20 3v4",
            "M22 5h-4",
            "M4 17v2",
            "M5 18H3"
        ))
    }

    val Smartphone: ImageVector by lazy {
        build("Smartphone", listOf(
            "M7 2H17A2 2 0 0 1 19 4V20A2 2 0 0 1 17 22H7A2 2 0 0 1 5 20V4A2 2 0 0 1 7 2Z",
            "M12 18h.01"
        ))
    }

    val ArrowUp: ImageVector by lazy {
        build("ArrowUp", listOf(
            "m5 12 7-7 7 7",
            "M12 19V5"
        ))
    }

    val ArrowDown: ImageVector by lazy {
        build("ArrowDown", listOf(
            "M12 5v14",
            "m19 12-7 7-7-7"
        ))
    }

    val ArrowUpToLine: ImageVector by lazy {
        build("ArrowUpToLine", listOf(
            "M5 3h14",
            "m18 13-6-6-6 6",
            "M12 7v14"
        ))
    }

    val RotateCcw: ImageVector by lazy {
        build("RotateCcw", listOf(
            "M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8",
            "M3 3v5h5"
        ))
    }

    val Plus: ImageVector by lazy {
        build("Plus", listOf(
            "M5 12h14",
            "M12 5v14"
        ))
    }

    val CheckCircle2: ImageVector by lazy {
        build("CheckCircle2", listOf(
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
            "m9 12 2 2 4-4"
        ))
    }

    val RefreshCw: ImageVector by lazy {
        build("RefreshCw", listOf(
            "M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8",
            "M21 3v5h-5",
            "M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16",
            "M8 16H3v5"
        ))
    }

    val CloudDownload: ImageVector by lazy {
        build("CloudDownload", listOf(
            "M12 13v8l-4-4",
            "m12 21 4-4",
            "M4.393 15.269A7 7 0 1 1 15.71 8h1.79a4.5 4.5 0 0 1 2.436 8.284"
        ))
    }

    val ChevronDown: ImageVector by lazy {
        build("ChevronDown", listOf(
            "m6 9 6 6 6-6"
        ))
    }

    val ChevronUp: ImageVector by lazy {
        build("ChevronUp", listOf(
            "m18 15-6-6-6 6"
        ))
    }

    val ArrowLeft: ImageVector by lazy {
        build("ArrowLeft", listOf(
            "m12 19-7-7 7-7",
            "M19 12H5"
        ))
    }

    val Construction: ImageVector by lazy {
        build("Construction", listOf(
            "M3 6H21A1 1 0 0 1 22 7V13A1 1 0 0 1 21 14H3A1 1 0 0 1 2 13V7A1 1 0 0 1 3 6Z",
            "M17 14v7",
            "M7 14v7",
            "M17 3v3",
            "M7 3v3",
            "M10 14 2.3 6.3",
            "m14 6 7.7 7.7",
            "m8 6 8 8"
        ))
    }

    val Undo2: ImageVector by lazy {
        build("Undo2", listOf(
            "M9 14 4 9l5-5",
            "M4 9h10.5a5.5 5.5 0 0 1 5.5 5.5a5.5 5.5 0 0 1-5.5 5.5H11"
        ))
    }

    val Type: ImageVector by lazy {
        build("Type", listOf(
            "M12 4v16",
            "M4 7V5a1 1 0 0 1 1-1h14a1 1 0 0 1 1 1v2",
            "M9 20h6"
        ))
    }

    val Eye: ImageVector by lazy {
        build("Eye", listOf(
            "M2.062 12.348a1 1 0 0 1 0-.696 10.75 10.75 0 0 1 19.876 0 1 1 0 0 1 0 .696 10.75 10.75 0 0 1-19.876 0",
            "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0 -6"
        ))
    }

    val EyeOff: ImageVector by lazy {
        build("EyeOff", listOf(
            "M10.733 5.076a10.744 10.744 0 0 1 11.205 6.575 1 1 0 0 1 0 .696 10.747 10.747 0 0 1-1.444 2.49",
            "M14.084 14.158a3 3 0 0 1-4.242-4.242",
            "M17.479 17.499a10.75 10.75 0 0 1-15.417-5.151 1 1 0 0 1 0-.696 10.75 10.75 0 0 1 4.446-5.143",
            "m2 2 20 20"
        ))
    }

    val Layers: ImageVector by lazy {
        build("Layers", listOf(
            "M12.83 2.18a2 2 0 0 0-1.66 0L2.6 6.08a1 1 0 0 0 0 1.83l8.58 3.91a2 2 0 0 0 1.66 0l8.58-3.9a1 1 0 0 0 0-1.83Z",
            "m22 17.65-9.17 4.16a2 2 0 0 1-1.66 0L2 17.65",
            "m22 12.65-9.17 4.16a2 2 0 0 1-1.66 0L2 12.65"
        ))
    }

    val Download: ImageVector by lazy {
        build("Download", listOf(
            "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4",
            "M7 10l5 5l5-5",
            "M12 15V3"
        ))
    }

    val Save: ImageVector by lazy {
        build("Save", listOf(
            "M15.2 3a2 2 0 0 1 1.4.6l3.8 3.8a2 2 0 0 1 .6 1.4V19a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
            "M17 21v-7a1 1 0 0 0-1-1H8a1 1 0 0 0-1 1v7",
            "M7 3v4a1 1 0 0 0 1 1h7"
        ))
    }

    val Copy: ImageVector by lazy {
        build("Copy", listOf(
            "M10 8H20A2 2 0 0 1 22 10V20A2 2 0 0 1 20 22H10A2 2 0 0 1 8 20V10A2 2 0 0 1 10 8Z",
            "M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2"
        ))
    }

    val Check: ImageVector by lazy {
        build("Check", listOf(
            "M20 6 9 17l-5-5"
        ))
    }

    val Languages: ImageVector by lazy {
        build("Languages", listOf(
            "m5 8 6 6",
            "m4 14 6-6 2-3",
            "M2 5h12",
            "M7 2h1",
            "m22 22-5-10-5 10",
            "M14 18h6"
        ))
    }

    val FolderPlus: ImageVector by lazy {
        build("FolderPlus", listOf(
            "M12 10v6",
            "M9 13h6",
            "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z"
        ))
    }

    val ExternalLink: ImageVector by lazy {
        build("ExternalLink", listOf(
            "M15 3h6v6",
            "M10 14 21 3",
            "M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6"
        ))
    }

    val BookOpen: ImageVector by lazy {
        build("BookOpen", listOf(
            "M12 7v14",
            "M3 18a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h5a4 4 0 0 1 4 4 4 4 0 0 1 4-4h5a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1h-6a3 3 0 0 0-3 3 3 3 0 0 0-3-3z"
        ))
    }

    val ClipboardPaste: ImageVector by lazy {
        build("ClipboardPaste", listOf(
            "M15 2H9a1 1 0 0 0-1 1v2c0 .6.4 1 1 1h6c.6 0 1-.4 1-1V3c0-.6-.4-1-1-1Z",
            "M8 4H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2",
            "M16 4h2a2 2 0 0 1 2 2v4",
            "M21 14H11",
            "m15 10-4 4 4 4"
        ))
    }

    val Clock: ImageVector by lazy {
        build("Clock", listOf(
            "M12 2a10 10 0 1 0 0 20 10 10 0 1 0 0-20",
            "M12 6v6l4 2"
        ))
    }

    val Star: ImageVector by lazy {
        build("Star", listOf(
            "M11.525 2.295a.53.53 0 0 1 .95 0l2.31 4.679a2.123 2.123 0 0 0 1.595 1.16l5.166.756a.53.53 0 0 1 .294.904l-3.736 3.638a2.123 2.123 0 0 0-.611 1.878l.882 5.14a.53.53 0 0 1-.771.56l-4.618-2.428a2.122 2.122 0 0 0-1.973 0L6.396 21.01a.53.53 0 0 1-.77-.56l.881-5.139a2.122 2.122 0 0 0-.611-1.879L2.16 9.795a.53.53 0 0 1 .294-.906l5.165-.755a2.122 2.122 0 0 0 1.597-1.16z"
        ))
    }

    val Volume2: ImageVector by lazy {
        build("Volume2", listOf(
            "M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z",
            "M16 9a5 5 0 0 1 0 6",
            "M19.364 18.364a9 9 0 0 0 0-12.728"
        ))
    }

    val ArrowUpDown: ImageVector by lazy {
        build("ArrowUpDown", listOf(
            "m21 16-4 4-4-4",
            "M17 20V4",
            "m3 8 4-4 4 4",
            "M7 4v16"
        ))
    }

    val Send: ImageVector by lazy {
        build("Send", listOf(
            "M14.536 21.686a.5.5 0 0 0 .937-.024l6.5-19a.496.496 0 0 0-.635-.635l-19 6.5a.5.5 0 0 0-.024.937l7.93 3.18a2 2 0 0 1 1.112 1.11z",
            "m21.854 2.147-10.94 10.939"
        ))
    }

    val Square: ImageVector by lazy {
        build("Square", listOf(
            "M5 3H19A2 2 0 0 1 21 5V19A2 2 0 0 1 19 21H5A2 2 0 0 1 3 19V5A2 2 0 0 1 5 3Z"
        ))
    }

    val ChevronRight: ImageVector by lazy {
        build("ChevronRight", listOf(
            "m9 18 6-6-6-6"
        ))
    }

    val Settings2: ImageVector by lazy {
        build("Settings2", listOf(
            "M20 7h-9",
            "M14 17H5",
            "M17 14a3 3 0 1 0 0 6 3 3 0 1 0 0-6",
            "M7 4a3 3 0 1 0 0 6 3 3 0 1 0 0-6"
        ))
    }

    val AlertCircle: ImageVector by lazy {
        build("AlertCircle", listOf(
            "M12 2a10 10 0 1 0 0 20 10 10 0 1 0 0-20",
            "M12 8v4",
            "M12 16h.01"
        ))
    }

    val HelpCircle: ImageVector by lazy {
        build("HelpCircle", listOf(
            "M12 2a10 10 0 1 0 0 20 10 10 0 1 0 0-20",
            "M9.09 9a3 3 0 0 1 5.83 1c0 2-3 3-3 3",
            "M12 17h.01"
        ))
    }

    /**
     * Compact frameless Yoiya 「又 / A」 brand mark (720×720 viewport).
     * '又' uses 72% alpha on a single merged closed path (true transparent 32px gap against 'A').
     * 'A' uses 100% alpha round-capped strokes.
     */
    val YoiyaBrandMark: ImageVector by lazy {
        val builder = ImageVector.Builder(
            name = "YoiyaBrandMark",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 720f,
            viewportHeight = 720f
        )
        builder.addPath(
            pathData = PathParser().parsePathString(
                "M 309.3 163.0 L 300.9 184.7 L 292.8 203.0 L 283.7 221.1 L 273.7 239.1 L 262.8 256.8 L 251.0 274.3 L 238.2 291.5 L 224.3 308.6 L 203.4 284.1 L 183.1 257.6 L 172.5 242.5 L 162.3 227.2 L 142.7 194.7 L 139.7 190.7 L 136.1 187.2 L 130.7 183.4 L 124.5 180.7 L 118.0 179.2 L 109.7 179.3 L 103.2 180.8 L 97.1 183.5 L 91.7 187.3 L 87.1 192.2 L 84.4 196.3 L 82.2 200.9 L 80.8 205.7 L 80.1 210.6 L 80.1 215.6 L 80.9 220.6 L 82.3 225.3 L 84.5 229.9 L 94.5 247.0 L 105.1 263.9 L 116.3 280.8 L 127.2 296.4 L 139.5 312.8 L 151.5 328.0 L 164.0 343.0 L 176.8 357.5 L 164.2 368.6 L 150.2 380.1 L 135.6 391.2 L 120.5 402.1 L 103.2 413.6 L 86.9 423.7 L 70.0 433.4 L 49.6 444.4 L 43.2 449.8 L 38.3 456.5 L 35.6 462.6 L 34.2 469.1 L 34.1 475.8 L 35.8 484.0 L 38.6 490.0 L 42.5 495.4 L 47.3 500.0 L 53.0 503.5 L 57.6 505.4 L 62.5 506.5 L 69.1 507.0 L 74.1 506.4 L 79.0 505.2 L 83.6 503.2 L 93.2 498.2 L 110.6 488.6 L 129.0 477.7 L 145.3 467.4 L 162.7 455.6 L 179.4 443.4 L 195.6 430.8 L 211.2 417.8 L 225.1 405.5 L 246.1 423.6 L 269.0 441.8 L 293.0 459.3 L 316.6 475.0 L 342.8 410.9 L 324.5 398.3 L 306.6 385.0 L 289.5 371.3 L 272.6 356.7 L 283.6 343.7 L 294.1 330.3 L 304.2 316.7 L 313.8 303.0 L 322.9 289.1 L 331.5 275.0 L 347.2 246.5 L 354.3 231.9 L 361.5 215.9 L 367.6 201.1 L 373.7 184.9 L 379.3 168.3 L 384.6 150.2 L 388.4 135.5 L 389.0 128.9 L 388.3 122.3 L 386.4 115.9 L 384.1 111.5 L 380.1 106.1 L 375.2 101.7 L 369.5 98.2 L 363.2 96.0 L 356.7 95.0 L 74.3 95.0 L 66.1 96.5 L 60.0 99.0 L 53.2 103.8 L 48.7 108.7 L 44.6 116.0 L 42.4 124.0 L 42.2 132.3 L 44.0 140.5 L 47.7 147.9 L 53.2 154.2 L 60.0 159.0 L 64.5 161.0 L 69.4 162.3 L 76.0 163.0 Z"
            ).toNodes(),
            fill = SolidColor(Color.Black),
            fillAlpha = 0.72f
        )
        builder.addPath(
            pathData = PathParser().parsePathString(
                "M 341 590 L 479 252 Q 497 212 515 252 L 653 590"
            ).toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 68f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
        builder.addPath(
            pathData = PathParser().parsePathString(
                "M 397 480 L 597 480"
            ).toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 68f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
        builder.build()
    }
}
