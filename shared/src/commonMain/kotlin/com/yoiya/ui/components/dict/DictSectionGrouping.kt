package com.yoiya.ui.components.dict

import com.google.gson.JsonElement
import com.yoiya.app.model.DictFullEntry

private val NUMERIC_DEF_TAG_REGEX = Regex("^\\d+$")

enum class AuxSubEntryKind(
    val tagLabel: String,
    val sectionLabel: String,
    val headerShort: String,
    val sortOrder: Int
) {
    SUB("子", "子词条", "子", 0),
    IDIOM("句", "惯用句", "句", 1),
    FORMS("forms", "异体写法", "异体", 2)
}

data class DisplayDictEntry(
    val entry: DictFullEntry,
    val displayTags: List<String>,
    val auxKind: AuxSubEntryKind? = null
)

data class MergedDictSection(
    val dictId: String,
    val dictTitle: String,
    val dictPriority: Int,
    val mainEntries: List<DisplayDictEntry>,
    val auxEntries: List<DisplayDictEntry>,
    val headerDefTags: List<String>,
    val mainCountHint: String?,
    val auxHeaderHint: String?,
    val auxSectionTitle: String?
)

fun filterNumericTags(tags: List<String>): List<String> =
    tags.asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !NUMERIC_DEF_TAG_REGEX.matches(it) }
        .toList()

fun classifyAuxSubEntry(definitionTags: List<String>): AuxSubEntryKind? {
    val nonBlank = definitionTags.map { it.trim() }.filter { it.isNotEmpty() }
    if (nonBlank.isEmpty()) return null
    var best: AuxSubEntryKind? = null
    for (tag in nonBlank) {
        val kind = when {
            tag == "子" -> AuxSubEntryKind.SUB
            tag == "句" -> AuxSubEntryKind.IDIOM
            tag.equals("forms", ignoreCase = true) -> AuxSubEntryKind.FORMS
            else -> return null
        }
        if (best == null || kind.sortOrder < best.sortOrder) {
            best = kind
        }
    }
    return best
}

fun groupEntriesByDictionary(entries: List<DictFullEntry>): List<MergedDictSection> {
    if (entries.isEmpty()) return emptyList()
    val sorted = entries.sortedWith(compareBy<DictFullEntry>({ it.dictPriority }, { -it.score }, { it.sequence }))
    val byDict = LinkedHashMap<String, MutableList<DictFullEntry>>()
    for (entry in sorted) {
        byDict.getOrPut(entry.dictId) { mutableListOf() }.add(entry)
    }

    val sections = ArrayList<MergedDictSection>(byDict.size)
    for ((dictId, dictRows) in byDict) {
        val first = dictRows.first()
        val rawMain = ArrayList<DictFullEntry>()
        val rawAux = ArrayList<Pair<DictFullEntry, AuxSubEntryKind>>()

        for (row in dictRows) {
            val auxKind = classifyAuxSubEntry(row.definitionTags)
            if (auxKind != null) {
                rawAux.add(row to auxKind)
            } else {
                rawMain.add(row)
            }
        }
        rawAux.sortBy { it.second.sortOrder }

        val headerDefTags: List<String>
        val mainDisplay = ArrayList<DisplayDictEntry>(rawMain.size)
        if (rawMain.size == 1 && rawAux.isEmpty()) {
            headerDefTags = filterNumericTags(rawMain[0].definitionTags).take(3)
            mainDisplay.add(DisplayDictEntry(entry = rawMain[0], displayTags = emptyList()))
        } else {
            headerDefTags = emptyList()
            var prevKey: String? = null
            for (row in rawMain) {
                val filtered = filterNumericTags(row.definitionTags)
                val currKey = if (filtered.isEmpty()) null else filtered.joinToString("\u0001")
                val shown = when {
                    filtered.isEmpty() -> emptyList()
                    prevKey != null && currKey == prevKey -> emptyList()
                    else -> filtered
                }
                prevKey = currKey
                mainDisplay.add(DisplayDictEntry(entry = row, displayTags = shown))
            }
        }

        val auxDisplay = rawAux.map { (row, kind) ->
            DisplayDictEntry(
                entry = row,
                displayTags = listOf(kind.tagLabel),
                auxKind = kind
            )
        }

        val mainCountHint = if (rawMain.size > 1) "${rawMain.size} 条" else null
        val presentKinds = rawAux.map { it.second }.distinct().sortedBy { it.sortOrder }
        val auxHeaderHint = if (presentKinds.isEmpty()) {
            null
        } else {
            "含" + presentKinds.joinToString("·") { it.headerShort }
        }
        val auxSectionTitle = if (presentKinds.isEmpty()) {
            null
        } else {
            val label = presentKinds.joinToString(" · ") { it.sectionLabel }
            if (rawAux.size > 1) "$label (${rawAux.size})" else label
        }

        sections.add(
            MergedDictSection(
                dictId = dictId,
                dictTitle = first.dictTitle,
                dictPriority = first.dictPriority,
                mainEntries = mainDisplay,
                auxEntries = auxDisplay,
                headerDefTags = headerDefTags,
                mainCountHint = mainCountHint,
                auxHeaderHint = auxHeaderHint,
                auxSectionTitle = auxSectionTitle
            )
        )
    }
    return sections
}

fun firstPrimaryGlossaryForSummary(
    sections: List<MergedDictSection>,
    fallbackEntries: List<DictFullEntry>
): JsonElement? {
    for (section in sections) {
        val mainGloss = section.mainEntries.firstOrNull()?.entry?.glossaryJson
        if (mainGloss != null && mainGloss.size() > 0) {
            return mainGloss[0]
        }
    }
    val fallbackGloss = fallbackEntries.firstOrNull()?.glossaryJson
    return if (fallbackGloss != null && fallbackGloss.size() > 0) fallbackGloss[0] else null
}
