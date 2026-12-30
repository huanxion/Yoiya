package com.yoiya.ui.components.dict

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.yoiya.app.model.DictLookupPayload
import kotlin.math.roundToInt

/**
 * Converts a Compose Color to CSS `#RRGGBB` hex string.
 */
fun Color.toCssHex(): String {
    val r = (red * 255f).roundToInt().coerceIn(0, 255)
    val g = (green * 255f).roundToInt().coerceIn(0, 255)
    val b = (blue * 255f).roundToInt().coerceIn(0, 255)
    return String.format("#%02X%02X%02X", r, g, b)
}

/**
 * Serializes MaterialTheme.colorScheme into CSS custom properties JSON
 * so WebView dictionary rendering matches Monet / cover / custom themes 1:1.
 */
fun buildThemeCssVarsJson(cs: ColorScheme, isDark: Boolean, hostBg: Color? = null): String {
    val obj = JsonObject().apply {
        addProperty("isDark", isDark)
        add("vars", JsonObject().apply {
            addProperty("--yoiya-host-bg", hostBg?.toCssHex() ?: "transparent")
            addProperty("--md-sys-color-primary", cs.primary.toCssHex())
            addProperty("--md-sys-color-on-primary", cs.onPrimary.toCssHex())
            addProperty("--md-sys-color-primary-container", cs.primaryContainer.toCssHex())
            addProperty("--md-sys-color-on-primary-container", cs.onPrimaryContainer.toCssHex())
            addProperty("--md-sys-color-secondary", cs.secondary.toCssHex())
            addProperty("--md-sys-color-on-secondary", cs.onSecondary.toCssHex())
            addProperty("--md-sys-color-secondary-container", cs.secondaryContainer.toCssHex())
            addProperty("--md-sys-color-on-secondary-container", cs.onSecondaryContainer.toCssHex())
            addProperty("--md-sys-color-tertiary", cs.tertiary.toCssHex())
            addProperty("--md-sys-color-on-tertiary", cs.onTertiary.toCssHex())
            addProperty("--md-sys-color-tertiary-container", cs.tertiaryContainer.toCssHex())
            addProperty("--md-sys-color-on-tertiary-container", cs.onTertiaryContainer.toCssHex())
            addProperty("--md-sys-color-error", cs.error.toCssHex())
            addProperty("--md-sys-color-on-error", cs.onError.toCssHex())
            addProperty("--md-sys-color-error-container", cs.errorContainer.toCssHex())
            addProperty("--md-sys-color-on-error-container", cs.onErrorContainer.toCssHex())
            addProperty("--md-sys-color-background", cs.background.toCssHex())
            addProperty("--md-sys-color-on-background", cs.onBackground.toCssHex())
            addProperty("--md-sys-color-surface", cs.surface.toCssHex())
            addProperty("--md-sys-color-on-surface", cs.onSurface.toCssHex())
            addProperty("--md-sys-color-surface-variant", cs.surfaceVariant.toCssHex())
            addProperty("--md-sys-color-on-surface-variant", cs.onSurfaceVariant.toCssHex())
            addProperty("--md-sys-color-surface-container-lowest", cs.surfaceContainerLowest.toCssHex())
            addProperty("--md-sys-color-surface-container-low", cs.surfaceContainerLow.toCssHex())
            addProperty("--md-sys-color-surface-container", cs.surfaceContainer.toCssHex())
            addProperty("--md-sys-color-surface-container-high", cs.surfaceContainerHigh.toCssHex())
            addProperty("--md-sys-color-surface-container-highest", cs.surfaceContainerHighest.toCssHex())
            addProperty("--md-sys-color-outline", cs.outline.toCssHex())
            addProperty("--md-sys-color-outline-variant", cs.outlineVariant.toCssHex())
        })
    }
    return obj.toString()
}

fun buildDictRenderPayloadJson(
    payload: DictLookupPayload,
    dictStyles: Map<String, String>,
    savedKeys: Set<String>,
    compact: Boolean,
    compactMeta: Boolean,
    expandMode: String,
    fontScale: Float,
    showAskAi: Boolean,
    showDeepL: Boolean,
    renderSeq: Int = 0,
    bottomPaddingPx: Int = 18,
    horizontalPaddingPx: Int = 8
): String {
    val root = JsonObject()
    root.add("result", payload.rawJson)
    val usedDictIds = payload.entries.map { it.dictId }.distinct()
    val stylesObj = JsonObject()
    for (id in usedDictIds) {
        val css = dictStyles[id]
        if (!css.isNullOrBlank()) stylesObj.addProperty(id, css)
    }
    root.add("dictStyles", stylesObj)
    root.add("savedKeys", JsonArray().apply { savedKeys.forEach { add(it) } })
    root.addProperty("compact", compact)
    root.addProperty("compactMeta", compactMeta)
    root.addProperty("expandMode", expandMode)
    root.addProperty("fontScale", fontScale.coerceIn(0.75f, 1.5f))
    root.addProperty("showAskAi", showAskAi)
    root.addProperty("showDeepL", showDeepL)
    root.addProperty("renderSeq", renderSeq)
    root.addProperty("bottomPaddingPx", bottomPaddingPx.coerceAtLeast(8))
    root.addProperty("horizontalPaddingPx", horizontalPaddingPx.coerceAtLeast(0))
    return root.toString()
}

fun buildSavedKeysJson(savedKeys: Set<String>): String =
    JsonArray().apply { savedKeys.forEach { add(it) } }.toString()

/**
 * Self-contained offline Shell HTML replicating Fushi/Yomitan structured-content
 * rendering and scoped per-dictionary styles.css with zero external network fetches.
 */
fun buildDictShellHtml(extraHeadCss: String = ""): String = """
<!doctype html>
<html lang="ja" data-theme="light">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
$extraHeadCss
<style id="base-style">
:root {
  --font-jp: "YoiyaHarmony", "HarmonyOS Sans SC", "Noto Sans CJK JP", "Noto Sans CJK SC", "Microsoft YaHei UI", "Yu Gothic UI", "PingFang SC", "Hiragino Sans", "Meiryo", system-ui, -apple-system, sans-serif;
  --md-sys-color-primary: #6750A4;
  --md-sys-color-on-primary: #FFFFFF;
  --md-sys-color-primary-container: #EADDFF;
  --md-sys-color-on-primary-container: #21005D;
  --md-sys-color-secondary: #625B71;
  --md-sys-color-on-secondary: #FFFFFF;
  --md-sys-color-secondary-container: #E8DEF8;
  --md-sys-color-on-secondary-container: #1D192B;
  --md-sys-color-tertiary: #7D5260;
  --md-sys-color-on-tertiary: #FFFFFF;
  --md-sys-color-tertiary-container: #FFD8E4;
  --md-sys-color-on-tertiary-container: #31111D;
  --md-sys-color-error: #B3261E;
  --md-sys-color-on-error: #FFFFFF;
  --md-sys-color-error-container: #F9DEDC;
  --md-sys-color-on-error-container: #410E0B;
  --md-sys-color-background: #FEF7FF;
  --md-sys-color-on-background: #1D1B20;
  --md-sys-color-surface: #FEF7FF;
  --md-sys-color-on-surface: #1D1B20;
  --md-sys-color-surface-variant: #E7E0EC;
  --md-sys-color-on-surface-variant: #49454F;
  --md-sys-color-surface-container-lowest: #FFFFFF;
  --md-sys-color-surface-container-low: #F7F2FA;
  --md-sys-color-surface-container: #F3EDF7;
  --md-sys-color-surface-container-high: #ECE6F0;
  --md-sys-color-surface-container-highest: #E6E0E9;
  --md-sys-color-outline: #79747E;
  --md-sys-color-outline-variant: #CAC4D0;
}
* { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
html {
  margin: 0;
  padding: 0;
  background: var(--yoiya-host-bg, transparent);
  overflow-x: hidden;
  overflow-y: auto;
}
body {
  margin: 0;
  padding: 6px 8px 18px;
  background: var(--yoiya-host-bg, transparent);
  color: var(--md-sys-color-on-surface);
  font-family: var(--font-jp);
  -webkit-font-smoothing: antialiased;
  font-size: 100%;
  overflow: visible;
}
body.compact {
  padding: 2px 8px 12px;
}
::-webkit-scrollbar { width: 6px; height: 6px; }
::-webkit-scrollbar-track { background: transparent; }
::-webkit-scrollbar-thumb {
  background: color-mix(in srgb, var(--md-sys-color-outline-variant) 75%, transparent);
  border-radius: 999px;
}
::-webkit-scrollbar-thumb:hover {
  background: var(--md-sys-color-outline);
}
button {
  font-family: inherit;
  color: inherit;
  border: none;
  background: transparent;
  cursor: pointer;
  padding: 0;
}
.m3-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border-radius: 999px;
  background: var(--md-sys-color-surface-container-high);
  color: var(--md-sys-color-on-surface-variant);
  font-size: 11px;
  font-weight: 600;
  line-height: 1.45;
  white-space: nowrap;
}
.m3-chip.primary {
  background: var(--md-sys-color-primary-container);
  color: var(--md-sys-color-on-primary-container);
}
.m3-chip.secondary {
  background: var(--md-sys-color-secondary-container);
  color: var(--md-sys-color-on-secondary-container);
}
.m3-chip.tertiary {
  background: var(--md-sys-color-tertiary-container);
  color: var(--md-sys-color-on-tertiary-container);
}
.dict-headword-card {
  background: var(--md-sys-color-surface-container-lowest);
  border: 1px solid color-mix(in srgb, var(--md-sys-color-outline-variant) 30%, transparent);
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.045);
  border-radius: 20px;
  padding: 15px 16px;
  margin-bottom: 12px;
  display: flex;
  flex-direction: column;
  gap: 9px;
  contain: layout style;
}
html[data-theme="dark"] .dict-headword-card {
  border-color: rgba(255, 255, 255, 0.03);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.055), 0 4px 14px rgba(0, 0, 0, 0.45);
}
body.compact .dict-headword-card {
  border-radius: 16px;
  padding: 11px 12px;
  margin-bottom: 10px;
  gap: 7px;
}
.dict-headword-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}
.dict-headword {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 7px;
  min-width: 0;
}
.dict-expr {
  font-size: 1.55em;
  font-weight: 700;
  line-height: 1.25;
  word-break: break-word;
}
body.compact .dict-expr {
  font-size: 1.3em;
}
.dict-reading {
  font-size: 0.94em;
  color: var(--md-sys-color-primary);
  font-weight: 600;
  word-break: break-word;
}
.dict-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
}
.icon-btn {
  width: 30px;
  height: 30px;
  border-radius: 999px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--md-sys-color-on-surface-variant);
  transition: background 0.14s, transform 0.12s;
}
.icon-btn:hover {
  background: color-mix(in srgb, var(--md-sys-color-on-surface) 8%, transparent);
}
.icon-btn:active {
  transform: scale(0.9);
}
.icon-btn.primary {
  color: var(--md-sys-color-primary);
}
.icon-btn.starred {
  color: #e6a100;
}
.dict-meta-strip {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  align-items: center;
}
.pitch-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border-radius: 999px;
  background: var(--md-sys-color-secondary-container);
  color: var(--md-sys-color-on-secondary-container);
  font-size: 11px;
  font-weight: 600;
}
.dict-sections {
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.dict-section-box {
  border-radius: 13px;
  border: 1px solid color-mix(in srgb, var(--md-sys-color-outline-variant) 48%, transparent);
  background: var(--md-sys-color-surface-container-low);
  overflow: hidden;
  contain: layout style;
}
.dict-section-head {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 7px 11px;
  background: color-mix(in srgb, var(--md-sys-color-surface-container) 82%, transparent);
  font-size: 12px;
  font-weight: 700;
  text-align: left;
}
.dict-section-head-tags {
  display: flex;
  align-items: center;
  gap: 5px;
  flex-wrap: wrap;
  min-width: 0;
  flex: 1;
}
.dict-section-chev {
  width: 15px;
  height: 15px;
  flex-shrink: 0;
  color: var(--md-sys-color-on-surface-variant);
  transition: transform 0.16s ease;
}
.dict-section-box.closed .dict-section-chev {
  transform: rotate(-90deg);
}
.dict-section-box.closed .dict-section-body {
  display: none;
}
.dict-section-body {
  padding: 9px 13px 11px;
  font-size: 0.92em;
  line-height: 1.65;
  overflow-x: auto;
}
.dict-entry-item + .dict-entry-item {
  margin-top: 9px;
  padding-top: 9px;
  border-top: 1px solid color-mix(in srgb, var(--md-sys-color-outline-variant) 42%, transparent);
}
.dict-entry-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-bottom: 4px;
}
.dict-entry-tag {
  font-size: 10px;
  padding: 1px 6px;
}
.dict-aux-box {
  margin-top: 10px;
  border-radius: 10px;
  border: 1px solid color-mix(in srgb, var(--md-sys-color-outline-variant) 42%, transparent);
  background: color-mix(in srgb, var(--md-sys-color-surface-container) 55%, transparent);
  overflow: hidden;
}
.dict-aux-head {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 10px;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--md-sys-color-on-surface-variant);
  text-align: left;
}
.dict-aux-chev {
  width: 14px;
  height: 14px;
  flex-shrink: 0;
  color: var(--md-sys-color-on-surface-variant);
  transition: transform 0.16s ease;
}
.dict-aux-box.closed .dict-aux-chev {
  transform: rotate(-90deg);
}
.dict-aux-box.closed .dict-aux-body {
  display: none;
}
.dict-aux-body {
  padding: 8px 10px 9px;
  border-top: 1px solid color-mix(in srgb, var(--md-sys-color-outline-variant) 34%, transparent);
}
.dict-aux-item + .dict-aux-item {
  margin-top: 7px;
  padding-top: 7px;
  border-top: 1px solid color-mix(in srgb, var(--md-sys-color-outline-variant) 34%, transparent);
}
.dict-glossary-list {
  margin: 0;
  padding-left: 18px;
  line-height: 1.65;
}
.dict-sc-scope {
  --text-color: var(--md-sys-color-on-surface);
  --text-color-light1: color-mix(in srgb, var(--md-sys-color-on-surface) 84%, transparent);
  --text-color-light2: var(--md-sys-color-on-surface-variant);
  --text-color-light4: color-mix(in srgb, var(--md-sys-color-on-surface-variant) 70%, transparent);
  --fg-subtle: var(--md-sys-color-on-surface-variant);
  --fg-link: var(--md-sys-color-primary);
  --background-color: var(--md-sys-color-surface-container-low);
  --background-color-light: var(--md-sys-color-surface-container-lowest);
  --bg-color: var(--md-sys-color-surface-container-low);
  --canvas-elevated: var(--md-sys-color-surface-container-high);
  --accent-color: var(--md-sys-color-primary);
  --link-color: var(--md-sys-color-primary);
  --shadow-focus: var(--md-sys-color-primary);
  --light-border-color: color-mix(in srgb, var(--md-sys-color-outline-variant) 55%, transparent);
  --medium-border-color: var(--md-sys-color-outline-variant);
  --border: color-mix(in srgb, var(--md-sys-color-outline-variant) 65%, transparent);
  --gaiji-border: var(--md-sys-color-outline);
  --danger-color: #c62828;
  --danger-color-lighter: #ef5350;
  --danger-color-lightest: rgba(239, 83, 80, 0.14);
  --sidebar-button-danger-background-color-hover: #c62828;
  --sidebar-button-danger-background-color-active: #b71c1c;
  --flag-1: #d32f2f;
  --state-review: #2e7d32;
  --tag-frequency-background-color: #2e7d32;
  --tag-part-of-speech-background-color: var(--md-sys-color-secondary-container);
  --tag-dictionary-background-color: var(--md-sys-color-primary-container);
  --tag-archaism-background-color: var(--md-sys-color-tertiary-container);
  --tag-default-background-color: var(--md-sys-color-surface-container-high);
  --tag-text-color: var(--md-sys-color-on-surface);
  --headword-reading-text-color: var(--md-sys-color-primary);
  --notification-background-color-lighter: var(--md-sys-color-surface-container-high);
  --button-default-icon-color-light: var(--md-sys-color-on-surface-variant);
  --disabled-color-lighter: color-mix(in srgb, var(--md-sys-color-outline) 35%, transparent);
  --shadow-inset: inset 0 1px 2px rgba(0, 0, 0, 0.08);
  color: var(--text-color);
  font-family: var(--font-jp);
}
[data-theme="dark"] .dict-sc-scope {
  --danger-color: #ff6b6b;
  --danger-color-lighter: #ff8787;
  --danger-color-lightest: rgba(255, 107, 107, 0.18);
  --sidebar-button-danger-background-color-hover: #ff7b7b;
  --sidebar-button-danger-background-color-active: #ff5252;
  --flag-1: #ff7b7b;
  --state-review: #66bb6a;
  --tag-frequency-background-color: #4caf50;
}
.dict-sc-scope a {
  position: static !important;
  float: none !important;
  color: var(--link-color);
  text-decoration: none;
}
.dict-sc-scope a:hover { text-decoration: underline; }
.dict-sc-scope ruby rt { font-size: 0.62em; line-height: 1; }
.dict-accent-mark {
  color: var(--danger-color);
  font-weight: 700;
  margin: 0 1px;
  font-size: 0.9em;
}
.dict-sc-img-alt { font-size: 0.85em; opacity: 0.82; }
.dict-sc-img-wrap {
  display: inline-flex;
  flex-direction: column;
  align-items: flex-start;
  max-width: 100%;
  vertical-align: middle;
}
.dict-sc-img-wrap.dict-sc-img-inline {
  display: inline-block;
  vertical-align: text-bottom;
}
.dict-sc-img-wrap.dict-sc-img-block {
  margin: 4px 0;
}
.dict-sc-img-wrap.dict-sc-img-bg {
  background: rgba(255, 255, 255, 0.94);
  padding: 4px;
  border-radius: 8px;
}
.dict-sc-img {
  display: block;
  max-width: 100%;
  height: auto;
}
.dict-sc-img-gaiji-default {
  height: 1.05em;
  width: auto;
  vertical-align: -0.12em;
  display: inline-block;
}
.dict-sc-img-photo {
  max-width: 100%;
  width: auto;
  height: auto;
  border-radius: 8px;
  object-fit: contain;
}
.dict-sc-img-mono {
  display: inline-block;
  vertical-align: text-bottom;
  background-color: currentColor;
  -webkit-mask-image: var(--dict-img-mask);
  mask-image: var(--dict-img-mask);
  -webkit-mask-size: contain;
  mask-size: contain;
  -webkit-mask-repeat: no-repeat;
  mask-repeat: no-repeat;
  -webkit-mask-position: center;
  mask-position: center;
  max-width: 100%;
}
.dict-sc-img-mono-sizer {
  display: block;
  opacity: 0;
  pointer-events: none;
  max-width: 100%;
  height: auto;
}
.dict-sc-img-desc {
  font-size: 0.8em;
  color: var(--md-sys-color-on-surface-variant);
  margin-top: 2px;
}
.dict-sc-img-collapsible {
  display: inline-block;
  max-width: 100%;
}
.dict-img-lightbox {
  position: fixed;
  inset: 0;
  z-index: 9999;
  background: rgba(0, 0, 0, 0.84);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 16px;
  cursor: zoom-out;
}
.dict-img-lightbox img {
  max-width: 96vw;
  max-height: 88vh;
  object-fit: contain;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.96);
}
.dict-img-lightbox-caption {
  color: #f4f4f5;
  font-size: 13px;
  text-align: center;
  max-width: 92vw;
  word-break: break-word;
}
.dict-sc-scope ul, .dict-sc-scope ol { margin: 2px 0; padding-left: 18px; }
.dict-sc-scope table, .dict-sc-table { border-collapse: collapse; max-width: 100%; margin: 4px 0; font-size: 0.9em; }
.dict-sc-table td, .dict-sc-table th { border: 1px solid var(--md-sys-color-outline-variant); padding: 2px 6px; }
.dict-sc-inline { display: inline; }
.dict-sc-block { margin: 2px 0; }
.dict-sc-details {
  margin: 4px 0;
  padding: 4px 8px;
  border-radius: 8px;
  background: color-mix(in srgb, var(--md-sys-color-surface-container-highest) 45%, transparent);
  font-size: 0.92em;
}
.dict-sc-details summary { cursor: pointer; font-weight: 600; color: var(--md-sys-color-primary); }
.kanji-heading {
  font-size: 12px;
  font-weight: 700;
  color: var(--md-sys-color-on-surface-variant);
  margin: 10px 0 6px;
}
.kanji-grid { display: flex; flex-wrap: wrap; gap: 8px; }
.kanji-card {
  flex: 1 1 150px;
  padding: 10px 12px;
  border-radius: 14px;
  background: var(--md-sys-color-surface-container-low);
  border: 1px solid color-mix(in srgb, var(--md-sys-color-outline-variant) 45%, transparent);
  font-size: 12px;
  line-height: 1.5;
}
.kanji-char { font-size: 26px; font-weight: 700; line-height: 1.1; }
.empty-box {
  text-align: center;
  padding: 28px 14px;
  color: var(--md-sys-color-on-surface-variant);
  font-size: 13.5px;
  line-height: 1.6;
}
</style>
<style id="yoiya-dict-styles"></style>
</head>
<body>
<div id="root"></div>
<script>
(function() {
  var SAFE_STYLE_KEYS = new Set([
    'fontStyle','fontWeight','fontSize','fontVariant','color','background','backgroundColor',
    'border','borderWidth','borderStyle','borderColor','borderRadius',
    'borderTop','borderRight','borderBottom','borderLeft',
    'padding','paddingTop','paddingRight','paddingBottom','paddingLeft',
    'margin','marginTop','marginRight','marginBottom','marginLeft',
    'verticalAlign','textAlign','textDecorationLine','textDecorationStyle','textDecorationColor',
    'textShadow','lineHeight','listStyleType','whiteSpace','wordBreak','writingMode','display','opacity','cursor'
  ]);
  var NUMERIC_EM_KEYS = new Set(['marginTop','marginRight','marginBottom','marginLeft']);
  var injectedCssIds = {};
  var currentSavedSet = new Set();

  function postAction(obj) {
    try {
      var str = JSON.stringify(obj);
      if (window.YoiyaDictBridge && typeof window.YoiyaDictBridge.postMessage === 'function') {
        window.YoiyaDictBridge.postMessage(str);
      } else if (typeof window.yoiyaCefQuery === 'function') {
        window.yoiyaCefQuery({ request: str, persistent: false, onSuccess: function(){}, onFailure: function(){} });
      } else if (window.kmpJsBridge && typeof window.kmpJsBridge.callNative === 'function') {
        window.kmpJsBridge.callNative('DictAction', str, null);
      }
    } catch (e) {}
  }
  window.__postDictAction = postAction;

  function shortDictName(title) {
    return String(title || '')
      .replace(/\s*\[\d{4}-\d{2}-\d{2}\]\s*/g, '')
      .replace(/（.*?）|\(.*?\)/g, '')
      .trim();
  }

  function toYomitanDataAttr(key) {
    if (!key) return 'data-sc';
    var camel = 'sc' + key.charAt(0).toUpperCase() + key.slice(1);
    return 'data-' + camel.replace(/[A-Z]/g, function(ch) { return '-' + ch.toLowerCase(); });
  }

  function camelToKebab(k) {
    return k.replace(/[A-Z]/g, function(ch) { return '-' + ch.toLowerCase(); });
  }

  function buildDictMediaUrl(dictId, rawPath) {
    var p = String(rawPath || '').trim();
    if (!p) return '';
    if (/^(?:data:image\/|https?:\/\/|blob:)/i.test(p)) return p;
    if (!dictId) return '';
    p = p.replace(/\\/g, '/');
    while (p.indexOf('./') === 0) p = p.slice(2);
    p = p.replace(/^\/+/, '');
    if (!p) return '';
    var parts = p.split('/');
    var cleanParts = [];
    for (var i = 0; i < parts.length; i++) {
      var seg = parts[i];
      if (!seg || seg === '.') continue;
      if (seg === '..') return '';
      cleanParts.push(encodeURIComponent(seg));
    }
    if (!cleanParts.length) return '';
    return '/__dict_media__/' + encodeURIComponent(String(dictId)) + '/' + cleanParts.join('/');
  }

  function scopeDictionaryCss(dictId, rawCss) {
    var safeId = String(dictId || '').replace(/[^a-zA-Z0-9._-]/g, '');
    if (!safeId || !rawCss || !rawCss.trim()) return '';
    var css = String(rawCss)
      .replace(/^\uFEFF/, '')
      .replace(/@charset\s+[^;]+;/gi, '')
      .replace(/@import\s+[^;]+;/gi, '')
      .replace(/body\[data-theme=["']dark["']\]/gi, '[data-theme="dark"] &')
      .replace(/body\[data-theme=["']light["']\]/gi, '[data-theme="light"] &')
      .replace(/:root\b/g, '&')
      .replace(/(^|[}\s,])body(?=$|[\s,:{.[#>+~])/gm, '$1&')
      .replace(/url\(\s*(['"]?)([^'")]+)\1\s*\)/gi, function(full, quote, rawUrl) {
        var u = String(rawUrl || '').trim();
        if (!u || /^(?:data:|https?:|blob:|\/|#)/i.test(u)) return full;
        var mapped = buildDictMediaUrl(safeId, u);
        if (!mapped) return full;
        return 'url("' + mapped + '")';
      });
    return '.dict-sc-scope[data-dict-id="' + safeId + '"] {\n' + css + '\n}';
  }

  var lightboxEl = null;
  function closeImageLightbox() {
    if (lightboxEl && lightboxEl.parentNode) {
      lightboxEl.parentNode.removeChild(lightboxEl);
    }
    lightboxEl = null;
  }

  function openImageLightbox(src, caption) {
    if (!src) return;
    closeImageLightbox();
    var overlay = document.createElement('div');
    overlay.className = 'dict-img-lightbox';
    overlay.addEventListener('click', function() {
      closeImageLightbox();
    });
    var img = document.createElement('img');
    img.src = src;
    img.alt = caption || '';
    overlay.appendChild(img);
    if (caption) {
      var cap = document.createElement('div');
      cap.className = 'dict-img-lightbox-caption';
      cap.textContent = caption;
      overlay.appendChild(cap);
    }
    document.body.appendChild(overlay);
    lightboxEl = overlay;
  }

  document.addEventListener('keydown', function(ev) {
    if (ev.key === 'Escape' && lightboxEl) {
      closeImageLightbox();
    }
  });

  function makeImageFallback(rawPath, fallbackText, title) {
    if (fallbackText) {
      var alt = document.createElement('span');
      alt.className = 'dict-sc-img-alt';
      alt.textContent = String(fallbackText);
      if (title) alt.title = String(title);
      return alt;
    }
    if (/アクセント|accent|downstep/i.test(String(rawPath || ''))) {
      var sp = document.createElement('span');
      sp.className = 'dict-accent-mark';
      sp.textContent = '┐';
      if (title) sp.title = String(title);
      return sp;
    }
    return null;
  }

  function replaceElementWithFallback(targetEl, rawPath, fallbackText, title) {
    if (!targetEl || !targetEl.parentNode) return;
    var fb = makeImageFallback(rawPath, fallbackText, title);
    if (fb) {
      targetEl.parentNode.replaceChild(fb, targetEl);
    } else {
      targetEl.parentNode.removeChild(targetEl);
    }
  }

  function renderImageNode(node, dictId) {
    var rawPath = String(node.path || node.src || (node.data && node.data.src) || '').trim();
    var fallbackText = String(node.alt || node.title || (node.data && node.data.alt) || '').trim();
    var mediaUrl = buildDictMediaUrl(dictId, rawPath);
    if (!mediaUrl) {
      return makeImageFallback(rawPath, fallbackText, node.title);
    }

    var units = node.sizeUnits === 'em' ? 'em' : 'px';
    var hasW = typeof node.width === 'number' && isFinite(node.width) && node.width > 0;
    var hasH = typeof node.height === 'number' && isFinite(node.height) && node.height > 0;
    var isGaiji = Boolean(
      (node.data && Object.prototype.hasOwnProperty.call(node.data, 'gaiji')) ||
      /(?:^|\/)(?:gaiji|entity|svg-logo|svg-accent)(?:\/|$)/i.test(rawPath)
    );
    var isSmallIcon = isGaiji ||
      (units === 'em' && ((hasH && node.height <= 2.5) || (hasW && node.width <= 3.5 && !hasH))) ||
      (units === 'px' && ((hasH && node.height <= 40) || (hasW && node.width <= 56 && !hasH)));
    var isMonochrome = node.appearance === 'monochrome';

    var renderedEl;
    if (isMonochrome) {
      var monoWrap = document.createElement('span');
      monoWrap.className = 'gloss-image-container dict-sc-img-mono';
      monoWrap.setAttribute('data-path', rawPath);
      applyCommonProps(monoWrap, node);
      monoWrap.style.setProperty('--dict-img-mask', 'url("' + mediaUrl + '")');
      if (node.verticalAlign) monoWrap.style.verticalAlign = String(node.verticalAlign);
      if (node.title) monoWrap.title = String(node.title);

      var sizer = document.createElement('img');
      sizer.className = 'dict-sc-img-mono-sizer';
      sizer.src = mediaUrl;
      sizer.alt = fallbackText;
      sizer.decoding = 'async';
      if (isSmallIcon) {
        if (hasW) sizer.style.width = node.width + units;
        if (hasH) sizer.style.height = node.height + units;
        if (!hasW && !hasH) sizer.style.height = '1.05em';
      } else {
        if (hasW) sizer.style.maxWidth = 'min(100%, ' + node.width + units + ')';
        if (hasH) sizer.style.maxHeight = node.height + units;
        if (!hasW && !hasH) sizer.style.height = '1.05em';
      }
      sizer.onerror = function() {
        replaceElementWithFallback(outerEl, rawPath, fallbackText, node.title);
      };
      monoWrap.appendChild(sizer);
      renderedEl = monoWrap;
    } else {
      var wrap = document.createElement('span');
      var wrapCls = 'gloss-image-container dict-sc-img-wrap ' + (isSmallIcon ? 'dict-sc-img-inline' : 'dict-sc-img-block');
      if (node.background === true) wrapCls += ' dict-sc-img-bg';
      wrap.className = wrapCls;

      var img = document.createElement('img');
      img.className = 'dict-sc-img';
      img.src = mediaUrl;
      img.alt = fallbackText;
      img.decoding = 'async';
      img.setAttribute('data-path', rawPath);
      applyCommonProps(img, node);
      if (node.verticalAlign) img.style.verticalAlign = String(node.verticalAlign);
      if (node.border) img.style.border = String(node.border);
      if (node.borderRadius) img.style.borderRadius = String(node.borderRadius);
      if (node.pixelated) img.style.imageRendering = 'pixelated';
      else if (node.imageRendering) img.style.imageRendering = String(node.imageRendering);

      if (isSmallIcon) {
        if (hasW) img.style.width = node.width + units;
        if (hasH) img.style.height = node.height + units;
        if (!hasW && !hasH) img.classList.add('dict-sc-img-gaiji-default');
      } else {
        img.classList.add('dict-sc-img-photo');
        if (hasW) img.style.maxWidth = 'min(100%, ' + node.width + units + ')';
        if (hasH) img.style.maxHeight = node.height + units;
        img.style.cursor = 'zoom-in';
        img.addEventListener('click', function(ev) {
          ev.preventDefault();
          ev.stopPropagation();
          openImageLightbox(mediaUrl, node.description || fallbackText);
        });
      }
      img.onerror = function() {
        replaceElementWithFallback(outerEl, rawPath, fallbackText, node.title);
      };
      wrap.appendChild(img);
      if (node.description) {
        var desc = document.createElement('span');
        desc.className = 'dict-sc-img-desc';
        desc.textContent = String(node.description);
        wrap.appendChild(desc);
      }
      renderedEl = wrap;
    }

    var outerEl = renderedEl;
    if (node.collapsible === true) {
      var details = document.createElement('details');
      details.className = 'dict-sc-details dict-sc-img-collapsible';
      details.open = !node.collapsed;
      var summary = document.createElement('summary');
      summary.textContent = String(node.title || node.alt || '查看图片');
      details.appendChild(summary);
      details.appendChild(renderedEl);
      outerEl = details;
    }
    return outerEl;
  }

  function ensureStyles(dictStyles) {
    if (!dictStyles) return;
    var el = document.getElementById('yoiya-dict-styles');
    if (!el) return;
    var added = false;
    var chunks = el.textContent ? [el.textContent] : [];
    for (var id in dictStyles) {
      if (!Object.prototype.hasOwnProperty.call(dictStyles, id)) continue;
      if (injectedCssIds[id]) continue;
      var scoped = scopeDictionaryCss(id, dictStyles[id]);
      if (scoped) {
        chunks.push(scoped);
        injectedCssIds[id] = true;
        added = true;
      }
    }
    if (added) el.textContent = chunks.join('\n\n');
  }

  function extractPlainSummary(node, limit) {
    limit = limit || 56;
    var parts = [];
    var len = 0;
    function walk(n) {
      if (len >= limit || n == null) return;
      if (typeof n === 'string' || typeof n === 'number') {
        var s = String(n);
        parts.push(s);
        len += s.length;
      } else if (Array.isArray(n)) {
        for (var i = 0; i < n.length; i++) walk(n[i]);
      } else if (typeof n === 'object') {
        if (n.text) { parts.push(n.text); len += n.text.length; }
        if (n.content) walk(n.content);
      }
    }
    walk(node);
    return parts.join('').replace(/\s+/g, ' ').trim().slice(0, limit);
  }

  function applyCommonProps(el, obj) {
    if (obj.data && typeof obj.data === 'object') {
      for (var dk in obj.data) {
        if (Object.prototype.hasOwnProperty.call(obj.data, dk)) {
          el.setAttribute(toYomitanDataAttr(dk), String(obj.data[dk] == null ? '' : obj.data[dk]));
        }
      }
    }
    if (obj.style && typeof obj.style === 'object') {
      for (var sk in obj.style) {
        if (!SAFE_STYLE_KEYS.has(sk)) continue;
        var val = obj.style[sk];
        if (val == null || val === '') continue;
        if (typeof val === 'number' && isFinite(val) && NUMERIC_EM_KEYS.has(sk)) {
          el.style.setProperty(camelToKebab(sk), val + 'em');
        } else {
          el.style.setProperty(camelToKebab(sk), String(val));
        }
      }
    }
    if (obj.title) el.setAttribute('title', String(obj.title));
    if (obj.lang) el.setAttribute('lang', String(obj.lang));
  }

  function renderNode(node, dictId) {
    if (node == null) return null;
    if (typeof node === 'string' || typeof node === 'number') {
      return document.createTextNode(String(node));
    }
    if (Array.isArray(node)) {
      var frag = document.createDocumentFragment();
      for (var i = 0; i < node.length; i++) {
        var child = renderNode(node[i], dictId);
        if (child) frag.appendChild(child);
      }
      return frag;
    }
    if (typeof node !== 'object') return null;

    if (node.type === 'text') return document.createTextNode(node.text || '');
    if (node.type === 'structured-content') return renderNode(node.content, dictId);

    var tag = String(node.tag || '').toLowerCase();
    if (node.type === 'image' || tag === 'img') {
      return renderImageNode(node, dictId);
    }

    var el;
    switch (tag) {
      case 'br':
        el = document.createElement('br');
        applyCommonProps(el, node);
        return el;
      case 'ruby':
      case 'rt':
      case 'rp':
      case 'summary':
      case 'ul':
      case 'ol':
      case 'li':
      case 'thead':
      case 'tbody':
      case 'tfoot':
      case 'tr':
        el = document.createElement(tag);
        break;
      case 'details':
        el = document.createElement('details');
        el.className = 'dict-sc-details';
        if (node.open) el.open = true;
        break;
      case 'table':
        el = document.createElement('table');
        el.className = 'dict-sc-table';
        break;
      case 'th':
      case 'td':
        el = document.createElement(tag);
        if (node.colSpan) el.colSpan = node.colSpan;
        if (node.rowSpan) el.rowSpan = node.rowSpan;
        break;
      case 'div':
        el = document.createElement('div');
        el.className = 'dict-sc-block';
        break;
      case 'a': {
        el = document.createElement('a');
        var href = String(node.href || '');
        if (href.charAt(0) === '?' && /(?:^\?|&)query=/.test(href)) {
          var qParams = new URLSearchParams(href.slice(1));
          var term = qParams.get('query') || '';
          var primaryReading = qParams.get('primary_reading') || '';
          el.href = href;
          el.addEventListener('click', function(ev) {
            ev.preventDefault();
            ev.stopPropagation();
            if (primaryReading) {
              postAction({ type: 'lookupTerm', term: term, primaryReading: primaryReading });
            } else {
              postAction({ type: 'lookupTerm', term: term });
            }
          });
        } else if (href) {
          el.href = href;
          el.addEventListener('click', function(ev) {
            ev.preventDefault();
            ev.stopPropagation();
            if (/^https?:\/\//i.test(href)) {
              postAction({ type: 'openUrl', url: href });
            }
          });
        }
        break;
      }
      default:
        el = document.createElement('span');
        el.className = 'dict-sc-inline';
        break;
    }

    applyCommonProps(el, node);
    var inner = renderNode(node.content, dictId);
    if (inner) el.appendChild(inner);
    return el;
  }

  function svgEl(tag, attrs) {
    var el = document.createElementNS('http://www.w3.org/2000/svg', tag);
    for (var k in attrs) {
      if (Object.prototype.hasOwnProperty.call(attrs, k)) el.setAttribute(k, String(attrs[k]));
    }
    return el;
  }

  function iconSvg(paths, fill) {
    var s = svgEl('svg', {
      width: 15, height: 15, viewBox: '0 0 24 24',
      fill: fill || 'none', stroke: 'currentColor',
      'stroke-width': 2, 'stroke-linecap': 'round', 'stroke-linejoin': 'round'
    });
    for (var i = 0; i < paths.length; i++) {
      s.appendChild(svgEl('path', { d: paths[i] }));
    }
    return s;
  }

  var ICON_VOLUME = ['M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z','M16 9a5 5 0 0 1 0 6','M19.364 18.364a9 9 0 0 0 0-12.728'];
  var ICON_COPY = ['M10 8H20A2 2 0 0 1 22 10V20A2 2 0 0 1 20 22H10A2 2 0 0 1 8 20V10A2 2 0 0 1 10 8Z','M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2'];
  var ICON_STAR = ['M11.525 2.295a.53.53 0 0 1 .95 0l2.31 4.679a2.123 2.123 0 0 0 1.595 1.16l5.166.756a.53.53 0 0 1 .294.904l-3.736 3.638a2.123 2.123 0 0 0-.611 1.878l.882 5.14a.53.53 0 0 1-.771.56l-4.618-2.428a2.122 2.122 0 0 0-1.973 0L6.396 21.01a.53.53 0 0 1-.77-.56l.881-5.139a2.122 2.122 0 0 0-.611-1.879L2.16 9.795a.53.53 0 0 1 .294-.906l5.165-.755a2.122 2.122 0 0 0 1.597-1.16z'];
  var ICON_LANG = ['m5 8 6 6','m4 14 6-6 2-3','M2 5h12','M7 2h1','m22 22-5-10-5 10','M14 18h6'];
  var ICON_SPARKLES = ['M9.937 15.5A2 2 0 0 0 8.5 14.063l-6.135-1.582a.5.5 0 0 1 0-.962L8.5 9.936A2 2 0 0 0 9.937 8.5l1.582-6.135a.5.5 0 0 1 .963 0L14.063 8.5A2 2 0 0 0 15.5 9.937l6.135 1.581a.5.5 0 0 1 0 .964L15.5 14.063a2 2 0 0 0-1.437 1.437l-1.582 6.135a.5.5 0 0 1-.963 0z','M20 3v4','M22 5h-4'];
  var ICON_CHEV = ['m6 9 6 6 6-6'];

  function renderPitchDiagram(pitch, showLabel) {
    var moras = Array.from(pitch.reading || '');
    if (!moras.length) return null;
    var pos = pitch.position || 0;
    function isHigh(i) {
      if (pos === 0) return i > 0;
      if (pos === 1) return i === 0;
      return i > 0 && i < pos;
    }
    var w = 13, h = 20, pad = 6;
    var pts = moras.map(function(_, i) { return { x: pad + i * w, y: isHigh(i) ? 4 : 15 }; });
    var polyStr = pts.map(function(p) { return p.x + ',' + p.y; }).join(' ');

    var wrap = document.createElement('span');
    wrap.className = 'pitch-pill';
    wrap.title = (pitch.dictTitle || '') + ' [' + pos + ']';
    if (showLabel) {
      var lbl = document.createElement('span');
      lbl.style.opacity = '0.78';
      lbl.textContent = shortDictName(pitch.dictTitle);
      wrap.appendChild(lbl);
    }
    var svg = svgEl('svg', { width: Math.max(20, pad * 2 + (moras.length - 1) * w), height: h });
    svg.appendChild(svgEl('polyline', {
      points: polyStr, fill: 'none', stroke: 'currentColor',
      'stroke-width': 1.7, 'stroke-linecap': 'round', 'stroke-linejoin': 'round'
    }));
    for (var i = 0; i < pts.length; i++) {
      svg.appendChild(svgEl('circle', {
        cx: pts[i].x, cy: pts[i].y, r: pos === i + 1 ? 2.8 : 2,
        fill: pos === i + 1 ? 'var(--md-sys-color-error)' : 'currentColor'
      }));
    }
    wrap.appendChild(svg);
    var num = document.createElement('span');
    num.textContent = '[' + pos + ']';
    wrap.appendChild(num);
    return wrap;
  }

  function isGroupSaved(key, expr, reading) {
    if (currentSavedSet.has(key)) return true;
    if (reading === expr && currentSavedSet.has(expr + '|')) return true;
    return false;
  }

  function updateStarButtons() {
    var btns = document.querySelectorAll('[data-save-key]');
    for (var i = 0; i < btns.length; i++) {
      var b = btns[i];
      var key = b.getAttribute('data-save-key');
      var expr = b.getAttribute('data-save-expr') || '';
      var rd = b.getAttribute('data-save-reading') || '';
      var saved = isGroupSaved(key, expr, rd);
      b.className = 'icon-btn' + (saved ? ' starred' : '');
      b.title = saved ? '取消收藏' : '添加到收藏';
      b.innerHTML = '';
      b.appendChild(iconSvg(ICON_STAR, saved ? '#e6a100' : 'none'));
    }
  }

  window.__updateTheme = function(data) {
    if (!data) return;
    if (typeof data === 'string') {
      try { data = JSON.parse(data); } catch (e) { return; }
    }
    document.documentElement.setAttribute('data-theme', data.isDark ? 'dark' : 'light');
    if (data.vars) {
      for (var k in data.vars) {
        if (Object.prototype.hasOwnProperty.call(data.vars, k)) {
          document.documentElement.style.setProperty(k, data.vars[k]);
        }
      }
    }
  };

  window.__updateFontScale = function(scale) {
    var s = Number(scale);
    if (!isFinite(s) || s <= 0) return;
    document.body.style.fontSize = Math.round(s * 100) + '%';
  };

  window.__updateSavedKeys = function(keys) {
    if (typeof keys === 'string') {
      try { keys = JSON.parse(keys); } catch (e) { return; }
    }
    currentSavedSet = new Set(Array.isArray(keys) ? keys : []);
    updateStarButtons();
  };

  function resetOsrScroll() {}

  window.__osrScrollBy = function(x, y, dx, dy) {
    try {
      var sdx = Number(dx) || 0;
      var sdy = Number(dy) || 0;
      if (!sdx && !sdy) return false;
      function canScrollEl(el, ddx, ddy) {
        if (!el || el === document.body || el === document.documentElement) return false;
        var cs = window.getComputedStyle ? window.getComputedStyle(el) : null;
        if (!cs) return false;
        if (ddy !== 0) {
          var oy = cs.overflowY;
          if ((oy === 'auto' || oy === 'scroll' || oy === 'overlay') && el.scrollHeight > el.clientHeight + 1) {
            if ((ddy > 0 && el.scrollTop + el.clientHeight < el.scrollHeight - 1) || (ddy < 0 && el.scrollTop > 0)) {
              return true;
            }
          }
        }
        if (ddx !== 0) {
          var ox = cs.overflowX;
          if ((ox === 'auto' || ox === 'scroll' || ox === 'overlay') && el.scrollWidth > el.clientWidth + 1) {
            if ((ddx > 0 && el.scrollLeft + el.clientWidth < el.scrollWidth - 1) || (ddx < 0 && el.scrollLeft > 0)) {
              return true;
            }
          }
        }
        return false;
      }
      function instantScroll(target, ddx, ddy) {
        try {
          target.scrollBy({ left: ddx, top: ddy, behavior: 'instant' });
        } catch (err) {
          target.scrollBy(ddx, ddy);
        }
      }
      var el = (document.elementFromPoint && isFinite(x) && isFinite(y))
        ? document.elementFromPoint(x, y)
        : null;
      while (el) {
        if (canScrollEl(el, sdx, sdy)) {
          instantScroll(el, sdx, sdy);
          return true;
        }
        el = el.parentElement;
      }
      instantScroll(document.scrollingElement || window, sdx, sdy);
      return true;
    } catch (e) {
      return false;
    }
  };

  window.__renderDictState = function(payload) {
    if (typeof payload === 'string') {
      try { payload = JSON.parse(payload); } catch (e) { return; }
    }
    if (!payload) return;
    var root = document.getElementById('root');
    if (!root) return;

    document.body.className = payload.compact ? 'compact' : '';
    if (typeof payload.bottomPaddingPx === 'number' && isFinite(payload.bottomPaddingPx)) {
      document.body.style.paddingBottom = Math.max(8, Math.round(payload.bottomPaddingPx)) + 'px';
    }
    if (typeof payload.horizontalPaddingPx === 'number' && isFinite(payload.horizontalPaddingPx)) {
      var hp = Math.max(0, Math.round(payload.horizontalPaddingPx)) + 'px';
      document.body.style.paddingLeft = hp;
      document.body.style.paddingRight = hp;
    }
    window.__updateFontScale(payload.fontScale || 1.0);
    currentSavedSet = new Set(Array.isArray(payload.savedKeys) ? payload.savedKeys : []);
    ensureStyles(payload.dictStyles);

    var res = payload.result || {};
    var entries = Array.isArray(res.entries) ? res.entries : [];
    var kanji = Array.isArray(res.kanji) ? res.kanji : [];
    var compactMeta = payload.compactMeta !== false;
    var expandAll = payload.expandMode === 'all';
    var showAskAi = Boolean(payload.showAskAi);
    var showDeepL = Boolean(payload.showDeepL);

    root.innerHTML = '';

    if (!entries.length && !kanji.length) {
      var empty = document.createElement('div');
      empty.className = 'empty-box';
      empty.innerHTML = '<div style="font-weight:700;margin-bottom:4px;">未在已启用词典中查到匹配词条</div><div style="font-size:12px;opacity:0.8;">可在「设置 → 词典」启用更多词典或导入词典包</div>';
      root.appendChild(empty);
      resetOsrScroll();
      window.scrollTo(0, 0);
      return;
    }

    var groupMap = new Map();
    for (var i = 0; i < entries.length; i++) {
      var e = entries[i];
      var normReading = e.reading || e.expression || '';
      var gkey = (e.expression || '') + '|' + normReading;
      var g = groupMap.get(gkey);
      if (!g) {
        g = {
          key: gkey,
          expression: e.expression || '',
          reading: normReading,
          matchedText: e.matchedText || '',
          deinflectReasons: Array.isArray(e.deinflectReasons) ? e.deinflectReasons : [],
          pitches: [],
          frequencies: [],
          entries: []
        };
        groupMap.set(gkey, g);
      }
      var ps = Array.isArray(e.pitches) ? e.pitches : [];
      for (var pi = 0; pi < ps.length; pi++) {
        var p = ps[pi];
        if (!g.pitches.some(function(x) { return x.dictId === p.dictId && x.position === p.position; })) {
          g.pitches.push(p);
        }
      }
      var fs = Array.isArray(e.frequencies) ? e.frequencies : [];
      for (var fi = 0; fi < fs.length; fi++) {
        var f = fs[fi];
        if (!g.frequencies.some(function(x) { return x.dictId === f.dictId && x.displayValue === f.displayValue; })) {
          g.frequencies.push(f);
        }
      }
      g.entries.push(e);
    }

    var frag = document.createDocumentFragment();
    function filterNumericTags(tags) {
      if (!Array.isArray(tags)) return [];
      var out = [];
      for (var i = 0; i < tags.length; i++) {
        var t = String(tags[i] || '').trim();
        if (t && !/^\d+$/.test(t)) out.push(t);
      }
      return out;
    }

    function classifyAuxSubEntry(defTags) {
      if (!Array.isArray(defTags)) return null;
      var nonBlank = [];
      for (var i = 0; i < defTags.length; i++) {
        var t = String(defTags[i] || '').trim();
        if (t) nonBlank.push(t);
      }
      if (!nonBlank.length) return null;
      var best = null;
      for (var j = 0; j < nonBlank.length; j++) {
        var tag = nonBlank[j];
        var kind = null;
        if (tag === '子') {
          kind = { tagLabel: '子', sectionLabel: '子词条', headerShort: '子', sortOrder: 0 };
        } else if (tag === '句') {
          kind = { tagLabel: '句', sectionLabel: '惯用句', headerShort: '句', sortOrder: 1 };
        } else if (tag.toLowerCase() === 'forms') {
          kind = { tagLabel: 'forms', sectionLabel: '异体写法', headerShort: '异体', sortOrder: 2 };
        } else {
          return null;
        }
        if (!best || kind.sortOrder < best.sortOrder) best = kind;
      }
      return best;
    }

    function groupEntriesByDictionary(entriesList) {
      var byDict = new Map();
      for (var i = 0; i < entriesList.length; i++) {
        var row = entriesList[i];
        var did = row.dictId || '';
        var bucket = byDict.get(did);
        if (!bucket) {
          bucket = [];
          byDict.set(did, bucket);
        }
        bucket.push(row);
      }
      var sections = [];
      byDict.forEach(function(dictRows, dictId) {
        var first = dictRows[0];
        var rawMain = [];
        var rawAux = [];
        for (var i = 0; i < dictRows.length; i++) {
          var r = dictRows[i];
          var auxKind = classifyAuxSubEntry(r.definitionTags);
          if (auxKind) {
            rawAux.push({ entry: r, auxKind: auxKind, origIdx: i });
          } else {
            rawMain.push(r);
          }
        }
        rawAux.sort(function(a, b) {
          if (a.auxKind.sortOrder !== b.auxKind.sortOrder) return a.auxKind.sortOrder - b.auxKind.sortOrder;
          return a.origIdx - b.origIdx;
        });

        var headerDefTags = [];
        var mainEntries = [];
        if (rawMain.length === 1 && rawAux.length === 0) {
          headerDefTags = filterNumericTags(rawMain[0].definitionTags).slice(0, 3);
          mainEntries.push({ entry: rawMain[0], displayTags: [] });
        } else {
          var prevKey = null;
          for (var m = 0; m < rawMain.length; m++) {
            var filtered = filterNumericTags(rawMain[m].definitionTags);
            var currKey = filtered.length ? filtered.join('\u0001') : null;
            var shown = (!filtered.length || (prevKey !== null && currKey === prevKey)) ? [] : filtered;
            prevKey = currKey;
            mainEntries.push({ entry: rawMain[m], displayTags: shown });
          }
        }

        var auxEntries = [];
        var seenKinds = {};
        var presentKinds = [];
        for (var a = 0; a < rawAux.length; a++) {
          var ak = rawAux[a].auxKind;
          auxEntries.push({ entry: rawAux[a].entry, auxKind: ak, displayTags: [ak.tagLabel] });
          if (!seenKinds[ak.tagLabel]) {
            seenKinds[ak.tagLabel] = true;
            presentKinds.push(ak);
          }
        }
        presentKinds.sort(function(x, y) { return x.sortOrder - y.sortOrder; });

        var mainCountHint = rawMain.length > 1 ? (rawMain.length + ' 条') : null;
        var auxHeaderHint = null;
        var auxSectionTitle = null;
        if (presentKinds.length) {
          var shortNames = [];
          var longNames = [];
          for (var pk = 0; pk < presentKinds.length; pk++) {
            shortNames.push(presentKinds[pk].headerShort);
            longNames.push(presentKinds[pk].sectionLabel);
          }
          auxHeaderHint = '含' + shortNames.join('·');
          auxSectionTitle = longNames.join(' · ') + (rawAux.length > 1 ? (' (' + rawAux.length + ')') : '');
        }

        sections.push({
          dictId: dictId,
          dictTitle: first.dictTitle || '词典',
          dictPriority: first.dictPriority || 100,
          mainEntries: mainEntries,
          auxEntries: auxEntries,
          headerDefTags: headerDefTags,
          mainCountHint: mainCountHint,
          auxHeaderHint: auxHeaderHint,
          auxSectionTitle: auxSectionTitle,
          distinctAuxKinds: presentKinds.length
        });
      });
      return sections;
    }

    function firstPrimaryGlossary(sections, fallbackEntries) {
      for (var si = 0; si < sections.length; si++) {
        var mains = sections[si].mainEntries;
        if (mains.length && Array.isArray(mains[0].entry.glossary) && mains[0].entry.glossary.length) {
          return mains[0].entry.glossary;
        }
      }
      return fallbackEntries[0] && fallbackEntries[0].glossary ? fallbackEntries[0].glossary : null;
    }

    function renderEntryGlossaryInto(container, entryObj, dictId) {
      var effectiveDictId = (entryObj && entryObj.dictId) || dictId || '';
      var gloss = Array.isArray(entryObj.glossary) ? entryObj.glossary : [];
      if (gloss.length === 1) {
        var n1 = renderNode(gloss[0], effectiveDictId);
        if (n1) container.appendChild(n1);
      } else if (gloss.length > 1) {
        var ol = document.createElement('ol');
        ol.className = 'dict-glossary-list';
        for (var gi = 0; gi < gloss.length; gi++) {
          var li = document.createElement('li');
          var ng = renderNode(gloss[gi], effectiveDictId);
          if (ng) li.appendChild(ng);
          ol.appendChild(li);
        }
        container.appendChild(ol);
      }
    }

    groupMap.forEach(function(group) {
      group.entries.sort(function(a, b) {
        if ((a.dictPriority || 100) !== (b.dictPriority || 100)) return (a.dictPriority || 100) - (b.dictPriority || 100);
        if ((b.score || 0) !== (a.score || 0)) return (b.score || 0) - (a.score || 0);
        return (a.sequence || 0) - (b.sequence || 0);
      });
      var dictSections = groupEntriesByDictionary(group.entries);

      var card = document.createElement('div');
      card.className = 'dict-headword-card';

      var top = document.createElement('div');
      top.className = 'dict-headword-top';

      var hw = document.createElement('div');
      hw.className = 'dict-headword';
      var exprEl = document.createElement('span');
      exprEl.className = 'dict-expr';
      exprEl.textContent = group.expression;
      hw.appendChild(exprEl);
      if (group.reading && group.reading !== group.expression) {
        var rdEl = document.createElement('span');
        rdEl.className = 'dict-reading';
        rdEl.textContent = group.reading;
        hw.appendChild(rdEl);
      }
      top.appendChild(hw);

      var acts = document.createElement('div');
      acts.className = 'dict-actions';

      var btnSpeak = document.createElement('button');
      btnSpeak.type = 'button';
      btnSpeak.className = 'icon-btn';
      btnSpeak.title = '朗读发音';
      btnSpeak.appendChild(iconSvg(ICON_VOLUME));
      btnSpeak.addEventListener('click', function() {
        postAction({ type: 'speak', text: group.reading || group.expression });
      });
      acts.appendChild(btnSpeak);

      var btnCopy = document.createElement('button');
      btnCopy.type = 'button';
      btnCopy.className = 'icon-btn';
      btnCopy.title = '复制词头';
      btnCopy.appendChild(iconSvg(ICON_COPY));
      btnCopy.addEventListener('click', function() {
        postAction({ type: 'copy', text: group.expression });
      });
      acts.appendChild(btnCopy);

      var isSaved = isGroupSaved(group.key, group.expression, group.reading);
      var btnSave = document.createElement('button');
      btnSave.type = 'button';
      btnSave.setAttribute('data-save-key', group.key);
      btnSave.setAttribute('data-save-expr', group.expression);
      btnSave.setAttribute('data-save-reading', group.reading);
      btnSave.className = 'icon-btn' + (isSaved ? ' starred' : '');
      btnSave.title = isSaved ? '取消收藏' : '添加到收藏';
      btnSave.appendChild(iconSvg(ICON_STAR, isSaved ? '#e6a100' : 'none'));
      btnSave.addEventListener('click', function() {
        var firstGloss = firstPrimaryGlossary(dictSections, group.entries);
        postAction({
          type: 'toggleSave',
          expression: group.expression,
          reading: group.reading,
          summary: extractPlainSummary(firstGloss, 56)
        });
      });
      acts.appendChild(btnSave);

      if (showDeepL) {
        var btnDl = document.createElement('button');
        btnDl.type = 'button';
        btnDl.className = 'icon-btn';
        btnDl.title = 'DeepL 直译';
        btnDl.appendChild(iconSvg(ICON_LANG));
        btnDl.addEventListener('click', function() {
          postAction({ type: 'deepL', text: group.expression });
        });
        acts.appendChild(btnDl);
      }

      if (showAskAi) {
        var btnAi = document.createElement('button');
        btnAi.type = 'button';
        btnAi.className = 'icon-btn primary';
        btnAi.title = '问 AI 详解此词';
        btnAi.appendChild(iconSvg(ICON_SPARKLES));
        btnAi.addEventListener('click', function() {
          postAction({ type: 'askAi', text: group.expression });
        });
        acts.appendChild(btnAi);
      }

      top.appendChild(acts);
      card.appendChild(top);

      var showPitches = compactMeta ? group.pitches.slice(0, 1) : group.pitches.slice(0, 8);
      var showFreqs = compactMeta ? group.frequencies.slice(0, 1) : group.frequencies.slice(0, 8);
      if (group.deinflectReasons.length || showPitches.length || showFreqs.length) {
        if (compactMeta) {
          var strip = document.createElement('div');
          strip.className = 'dict-meta-strip';
          if (group.deinflectReasons.length) {
            var dc = document.createElement('span');
            dc.className = 'm3-chip tertiary';
            dc.textContent = group.matchedText + ' → ' + group.deinflectReasons.join(' · ');
            strip.appendChild(dc);
          }
          for (var pIdx = 0; pIdx < showPitches.length; pIdx++) {
            var pd = renderPitchDiagram(showPitches[pIdx], false);
            if (pd) strip.appendChild(pd);
          }
          for (var fIdx = 0; fIdx < showFreqs.length; fIdx++) {
            var fc = document.createElement('span');
            fc.className = 'm3-chip';
            fc.textContent = shortDictName(showFreqs[fIdx].dictTitle) + ' #' + showFreqs[fIdx].displayValue;
            strip.appendChild(fc);
          }
          card.appendChild(strip);
        } else {
          if (group.deinflectReasons.length) {
            var ds = document.createElement('div');
            ds.className = 'dict-meta-strip';
            var dChip = document.createElement('span');
            dChip.className = 'm3-chip tertiary';
            dChip.textContent = group.matchedText + ' → ' + group.deinflectReasons.join(' · ');
            ds.appendChild(dChip);
            card.appendChild(ds);
          }
          if (showPitches.length) {
            var psWrap = document.createElement('div');
            psWrap.className = 'dict-meta-strip';
            for (var p2 = 0; p2 < showPitches.length; p2++) {
              var pd2 = renderPitchDiagram(showPitches[p2], true);
              if (pd2) psWrap.appendChild(pd2);
            }
            card.appendChild(psWrap);
          }
          if (showFreqs.length) {
            var fsWrap = document.createElement('div');
            fsWrap.className = 'dict-meta-strip';
            for (var f2 = 0; f2 < showFreqs.length; f2++) {
              var fc2 = document.createElement('span');
              fc2.className = 'm3-chip';
              fc2.textContent = shortDictName(showFreqs[f2].dictTitle) + ' #' + showFreqs[f2].displayValue;
              fsWrap.appendChild(fc2);
            }
            card.appendChild(fsWrap);
          }
        }
      }

      var secs = document.createElement('div');
      secs.className = 'dict-sections';
      for (var si = 0; si < dictSections.length; si++) {
        (function(section, dictIdx) {
          var isOpen = expandAll ? true : dictIdx === 0;
          var box = document.createElement('div');
          box.className = 'dict-section-box' + (isOpen ? '' : ' closed');

          var head = document.createElement('button');
          head.type = 'button';
          head.className = 'dict-section-head';
          var headTags = document.createElement('span');
          headTags.className = 'dict-section-head-tags';
          var dictBadge = document.createElement('span');
          dictBadge.className = 'm3-chip primary';
          dictBadge.textContent = section.dictTitle || '词典';
          headTags.appendChild(dictBadge);
          if (section.mainCountHint) {
            var mc = document.createElement('span');
            mc.className = 'm3-chip';
            mc.textContent = section.mainCountHint;
            headTags.appendChild(mc);
          }
          if (section.auxHeaderHint) {
            var ah = document.createElement('span');
            ah.className = 'm3-chip secondary';
            ah.textContent = section.auxHeaderHint;
            headTags.appendChild(ah);
          }
          for (var ti = 0; ti < section.headerDefTags.length; ti++) {
            var tc = document.createElement('span');
            tc.className = 'm3-chip';
            tc.style.fontSize = '10px';
            tc.style.padding = '1px 6px';
            tc.textContent = section.headerDefTags[ti];
            headTags.appendChild(tc);
          }
          head.appendChild(headTags);
          var chev = iconSvg(ICON_CHEV);
          chev.setAttribute('class', 'dict-section-chev');
          head.appendChild(chev);
          head.addEventListener('click', function() {
            box.classList.toggle('closed');
          });
          box.appendChild(head);

          var body = document.createElement('div');
          body.className = 'dict-section-body';

          if (section.mainEntries.length) {
            var mainScope = document.createElement('div');
            mainScope.className = 'dict-sc-scope structured-content';
            mainScope.setAttribute('data-dict-id', section.dictId || '');
            for (var mi = 0; mi < section.mainEntries.length; mi++) {
              var mItem = section.mainEntries[mi];
              var itemWrap = document.createElement('div');
              itemWrap.className = 'dict-entry-item';
              if (mItem.displayTags.length) {
                var tagsRow = document.createElement('div');
                tagsRow.className = 'dict-entry-tags';
                for (var mt = 0; mt < mItem.displayTags.length; mt++) {
                  var mtChip = document.createElement('span');
                  mtChip.className = 'm3-chip dict-entry-tag';
                  mtChip.textContent = mItem.displayTags[mt];
                  tagsRow.appendChild(mtChip);
                }
                itemWrap.appendChild(tagsRow);
              }
              renderEntryGlossaryInto(itemWrap, mItem.entry, section.dictId);
              mainScope.appendChild(itemWrap);
            }
            body.appendChild(mainScope);
          }

          if (section.auxEntries.length) {
            var auxDefaultOpen = section.mainEntries.length === 0;
            var auxBox = document.createElement('div');
            auxBox.className = 'dict-aux-box' + (auxDefaultOpen ? '' : ' closed');
            if (section.mainEntries.length === 0) {
              auxBox.style.marginTop = '0';
            }

            var auxHead = document.createElement('button');
            auxHead.type = 'button';
            auxHead.className = 'dict-aux-head';
            var auxTitle = document.createElement('span');
            auxTitle.textContent = section.auxSectionTitle || '附属条目';
            auxHead.appendChild(auxTitle);
            var auxChev = iconSvg(ICON_CHEV);
            auxChev.setAttribute('class', 'dict-aux-chev');
            auxHead.appendChild(auxChev);
            auxHead.addEventListener('click', function() {
              auxBox.classList.toggle('closed');
            });
            auxBox.appendChild(auxHead);

            var auxBody = document.createElement('div');
            auxBody.className = 'dict-aux-body';
            var auxScope = document.createElement('div');
            auxScope.className = 'dict-sc-scope structured-content';
            auxScope.setAttribute('data-dict-id', section.dictId || '');
            var showAuxBadge = section.auxEntries.length > 1 || section.distinctAuxKinds > 1;
            for (var ai = 0; ai < section.auxEntries.length; ai++) {
              var aItem = section.auxEntries[ai];
              var aWrap = document.createElement('div');
              aWrap.className = 'dict-aux-item';
              if (showAuxBadge && aItem.auxKind) {
                var aTags = document.createElement('div');
                aTags.className = 'dict-entry-tags';
                var aChip = document.createElement('span');
                aChip.className = 'm3-chip secondary dict-entry-tag';
                aChip.textContent = aItem.auxKind.headerShort;
                aTags.appendChild(aChip);
                aWrap.appendChild(aTags);
              }
              renderEntryGlossaryInto(aWrap, aItem.entry, section.dictId);
              auxScope.appendChild(aWrap);
            }
            auxBody.appendChild(auxScope);
            auxBox.appendChild(auxBody);
            body.appendChild(auxBox);
          }

          box.appendChild(body);
          secs.appendChild(box);
        })(dictSections[si], si);
      }

      card.appendChild(secs);
      frag.appendChild(card);
    });

    if (kanji.length) {
      var kh = document.createElement('div');
      kh.className = 'kanji-heading';
      kh.textContent = '汉字解析';
      frag.appendChild(kh);
      var kg = document.createElement('div');
      kg.className = 'kanji-grid';
      for (var ki = 0; ki < kanji.length; ki++) {
        var k = kanji[ki];
        var kc = document.createElement('div');
        kc.className = 'kanji-card';
        var ktop = document.createElement('div');
        ktop.style.cssText = 'display:flex;align-items:baseline;gap:8px;margin-bottom:3px;';
        var kch = document.createElement('span');
        kch.className = 'kanji-char';
        kch.textContent = k.character || '';
        var kdict = document.createElement('span');
        kdict.style.cssText = 'font-size:11px;color:var(--md-sys-color-primary);';
        kdict.textContent = k.dictTitle || '';
        ktop.appendChild(kch);
        ktop.appendChild(kdict);
        kc.appendChild(ktop);
        if (Array.isArray(k.onyomi) && k.onyomi.length) {
          var on = document.createElement('div');
          on.textContent = '音：' + k.onyomi.join('、');
          kc.appendChild(on);
        }
        if (Array.isArray(k.kunyomi) && k.kunyomi.length) {
          var kun = document.createElement('div');
          kun.textContent = '训：' + k.kunyomi.join('、');
          kc.appendChild(kun);
        }
        if (Array.isArray(k.meanings) && k.meanings.length) {
          var mn = document.createElement('div');
          mn.style.cssText = 'color:var(--md-sys-color-on-surface-variant);margin-top:2px;';
          mn.textContent = k.meanings.slice(0, 6).join('; ');
          kc.appendChild(mn);
        }
        kg.appendChild(kc);
      }
      frag.appendChild(kg);
    }

    root.appendChild(frag);
    resetOsrScroll();
    window.scrollTo(0, 0);
    postAction({ type: 'rendered', seq: Number(payload.renderSeq || 0) });
  };
  postAction({ type: 'ready' });
  setTimeout(function() { postAction({ type: 'ready' }); }, 60);
})();
</script>
</body>
</html>
""".trimIndent()
