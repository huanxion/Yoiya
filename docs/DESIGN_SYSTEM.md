# Yoiya Compose Multiplatform 视觉与排版设计规范

本规范定义了 Yoiya（`shared`：Android + Desktop Compose Multiplatform）的统一视觉对齐体系、Token 数值、Typography 光学排版规则与可复用组件目录。所有代码常量集中定义在 [YoiyaDesignTokens.kt](file:///d:/Users/transeasy/shared/src/commonMain/kotlin/com/yoiya/ui/theme/YoiyaDesignTokens.kt)，基础控件集中定义在 [ExpressiveControls.kt](file:///d:/Users/transeasy/shared/src/commonMain/kotlin/com/yoiya/ui/components/ExpressiveControls.kt)。

---

## 1. 核心 Design Tokens

### 1.1 间距网格（`YoiyaSpacing`）
基于 `4dp / 8dp` 网格，禁止随意写非标外边距（如 `14dp` 页面水平边距或 `28dp` 混用 `24dp`）：

| Token | 数值 | 适用场景 |
| :--- | :--- | :--- |
| `PageHorizontalCompact` | `16.dp` | 手机端一级页面顶栏与正文左右边距 |
| `PageHorizontalDesktop` | `24.dp` | 桌面端四大一级页面顶栏与正文左右边距 |
| `PageTopCompact` / `PageTopDesktop` | `12.dp` / `16.dp` | 一级页面顶部留白 |
| `HeaderBottomCompact` / `HeaderBottomDesktop` | `8.dp` / `12.dp` | 顶栏下方到首块内容的节拍 |
| `SectionGap` | `16.dp` | 主卡片之间的纵向间距 |
| `CardPadding` | `16.dp` | 主卡片（`ExpressiveCard`）统一内边距 |
| `SubCardPaddingHorizontal` / `Vertical` | `14.dp` / `10.dp` | 嵌套子卡（`ExpressiveSubCard`）内边距 |
| `SubCardGap` | `8.dp` | 嵌套子卡列表项间距 |
| `ControlGap` | `8.dp` | 同行按钮、胶囊之间的标准间距 |
| `FieldLabelGap` | `6.dp` | 表单标签到输入框之间的间距 |
| `TitleToSubtitle` | `4.dp` | 标题与副标题堆叠块的最小间距（不得小于副标题内部行隙） |
| `DesktopPaneGap` | `20.dp` | 桌面端无分割线双栏留白 |
| `DesktopScrollbarGutter` | `14.dp` | 桌面端滚动列表右侧给 `DesktopVerticalScrollbar` 预留的安全槽位 |
| `MobileDockClearance` | `112.dp` | 手机端列表底部避让悬浮导航栏 |

### 1.2 三级同心圆角（`YoiyaRadius`）
遵循 Material 3 Expressive 同心圆角原则（`内圆角 ≈ 外圆角 - 内边距`）：

| Token | 数值 | 适用组件 |
| :--- | :--- | :--- |
| `Pane` | `24.dp` | 桌面双栏右侧大面板（`ExpressivePaneContainer` / AI 工作区） |
| `Card` | `20.dp` | 主卡片（`ExpressiveCard`）与项目封面卡（`ProjectGridCard`） |
| `SubCard` | `14.dp` | 主卡片内部嵌套子卡（`ExpressiveSubCard`） |
| `Field` | `14.dp` | 标准表单输入框（`ExpressiveFormField`） |
| `Control` | `12.dp` | 菜单行、分词块、小圆角控件 |
| `CoverSmall` / `CoverLarge` | `10.dp` / `14.dp` | 顶栏封面缩略图 / 项目卡封面 |
| `EmptyIcon` | `16.dp` | 空态图标圆角方块（`48dp` 容器） |

### 1.3 标准控件高度（`YoiyaControlSize`）

| Token | 数值 | 适用组件 |
| :--- | :--- | :--- |
| `HeaderRow` | `40.dp` | 一级页面顶栏行高（所有 Tab 像素级对齐） |
| `Pill` | `36.dp` | 所有交互式按钮、分段器、切换胶囊、顶栏胶囊 |
| `Field` | `44.dp` | 单行表单输入框（`ExpressiveFormField`） |
| `SearchBar` | `48.dp` | 一级页面主搜索栏（`ExpressiveSearchBar`） |
| `SearchSubmit` | `38.dp` | 主搜索栏右侧圆形提交按钮 |
| `Slider` | `28.dp` | 紧凑滑块（`ExpressiveSlider`，禁用 M3 隐形 48dp 热区） |
| `Chip` | `20.dp` | 只读微型徽章（`ExpressiveChip`） |

---

## 2. 色阶分层与框格式规则（Craft / Apple 双端浮卡质感）

```text
background (浅色：#FFFFFF；深色：#0B0C0E)
 ├── ExpressivePaneContainer (24dp, surfaceContainerLow 浅 #F8F9FA / 深 #14161B, cardBorder(0.34f, 0.04f)，无投影)
 ├── ExpressiveCard          (20dp, surfaceContainerLowest 浅 #FFFFFF / 深 #1C1E24, yoiyaCardShadow(5.dp) + cardBorder(0.28f, 0.055f))
 │    ├── ExpressiveSubCard   (14dp, surfaceContainer 浅 #F3F4F6 / 深 #23262E, 无边框)
 │    └── ExpressiveFormField (14dp, surfaceContainerHigh 浅 #ECEEF2 / 深 #2B2F39, 聚焦切 Lowest + 1.5dp primary)
 └── ProjectGridCard / ProjectListRow / SavedVocab / SearchHitCard / 词典词头卡 (浮卡 + 柔影 + cardBorder(0.28f, 0.055f))
```

- **浅色/深色自适应边框与阴影（Mobile Craft 柔影 vs Desktop 无投影发丝框线）**：
  - **手机端（Android）**：浅色靠 `RenderNode` 羽化柔影 `yoiyaCardShadow(5.dp)`（`ambient 0.22f / spot 0.26f`）+ `outlineVariant @ 0.28f` 发丝边托起层级；深色画布 `#0B0C0E` + 深石墨浮卡 `#1C1E24`（`+17` 色阶分离）+ **Craft 垂直顶光微芒渐变**（顶 `White@0.055f` → 32% `0.018f` → 底 `0.0055f`；面板 `0.04f`）+ 轻柔深底阴影（`0.55f / 0.65f`）。
  - **桌面端（Desktop）**：Skia `Modifier.shadow` 会产生偏硬底边塑料感，因此 `yoiyaCardShadow` 在桌面端直接关闭静置卡片投影（包括左侧导航栏绿色新建按钮 `shadowElevation = 0.dp` + `primary@0.16f` 细边），改为 Linear / macOS 式精致发丝框线：浅色自动抬升至 `DesktopLightHairlineAlpha = 0.65f`（`#FFFFFF` 上呈现柔和 `#E8EBF1` 轮廓），深色沿用 Craft 垂直顶光微芒渐变；词典 WebView `.dict-headword-card` 保持 `inset 0 1px 0 rgba(255,255,255,0.055)` + 柔影。
- **弹窗与 BottomSheet 外壳统一**：所有居中弹窗（含 `ImportRefDialog`、`EditSongInfoDialog`、`NewSongOverlay`）与 BottomSheet（`ProjectsScreen` 长按菜单、`NewSongOverlay`、`AiChatWorkspace` 历史抽屉）统一使用 `surfaceContainerLowest`（浅色纯白 / 深色深石墨）+ `tonalElevation = 0.dp` + `YoiyaBorder.cardBorder()`，严禁再使用 `surfaceContainerHigh` + `tonalElevation = 6.dp` 导致分段器轨道与 `ExpressiveFormField` 撞色隐身；所有 BottomSheet 必须复用共享 `ExpressiveSheetDragHandle()`（`36dp × 4dp` 柔和胶囊，`top = 14dp / bottom = 14dp` 严格对称留白，总高 `32dp`；`NewSongHeader` 手机端 `top = 0dp`）。
- **空态卡片底边对齐与键盘避让**：桌面端「检译」左栏空态卡片底部不额外垫 `12dp`，与右侧 AI 工作区底边像素级齐平；手机端使用 `maxOf(navBar + 90dp, ime + 12dp)`，键盘收起时停在悬浮 Dock 上方，键盘弹起时平滑收缩停在键盘上方 `12dp` 且提示内容居中完整可见（矮屏支持滚动防裁切）；`ExpressiveChip` 与 `SearchHitCard` 标题统一采用 `UntrimmedCenter`（`Trim.None`）保证徽章与歌名水平同轴对齐。
- **词典首页双端同构**：手机端与桌面端统一使用无外框分节标题行（`28dp` 等高行）+ 开放式 `最近查词` 浅灰胶囊 + 独立纯白描边 `收藏` 子卡。
- **严禁手绘伪边框**：禁止使用 `drawBehind` 画三段/两段直线来模拟 `LazyColumn` 卡片边框（会出现断头直线与圆角缺失）。列表头部用真实 `ExpressiveCard`，列表项用无边框 `14dp` `surfaceContainer` 子卡（间距 `8dp`）。
- **设置卡内部项分隔**：
  - 连续表单/开关项（如外观设置）：放在同一 `ExpressiveCard` 内，使用极淡 `1dp outlineVariant@0.35f` 分隔线。
  - 可排序/可多选实体对象列表（歌词源、工具栏按钮、AI 服务商、已安装词典）：使用无边框 `ExpressiveSubCard`（`8dp` 间距），不画横线。

---

## 3. Typography 光学对齐规范

1. **全局关闭 Android 字垫**：`YoiyaTheme` 中所有 15 个 `Typography` 角色均注入 `platformStyle = platformNoFontPaddingStyle()`（即 `PlatformTextStyle(includeFontPadding = false)`），避免 CJK 与拉丁混排出现上下不对称偏移。
2. **语义化行高与 Trim 策略**：
   - 标题 / Display / Headline（`1.25em`）：`YoiyaLineStyles.TrimmedCenter`（`Alignment.Center + Trim.Both`）。
   - 正文 / 副标题说明（`1.45em`）：`YoiyaLineStyles.TrimmedCenter`（`Alignment.Center + Trim.Both`）。
   - 单行交互控件 / 按钮 / 分段器 / 徽章文字（`1.2em`）：`YoiyaLineStyles.UntrimmedCenter`（`Alignment.Center + Trim.None`），保证绝对垂直居中。
3. **标题→副标题间距下限**：所有标题 + 副标题堆叠的 `Column` 必须显式设置 `Arrangement.spacedBy(>= 4.dp)`，防止 `Trim.Both` 导致标题底与副标题顶黏连甚至窄于副标题内部行隙。
4. **跨语种单行等高卡片禁用 `Trim.Both`**：在 Compose 中，单行 `Text` 同时是首行和末行，使用 `Trim.Both` 会把行盒压回当前实际字体的 `ascent + descent`——混排纯拉丁与日文/CJK 字体时会测出不同行高，导致双列网格卡片底边错位。所有需等高对齐的单行卡片文案（如 `ProjectGridCard` / `ProjectListRow`）必须使用 **`YoiyaLineStyles.UntrimmedCenter`（`Trim.None`）** 并配合 `lineHeight >= fontSize * 1.35`（或固定行盒）。
5. **项目卡片底边通栏进度条与列表黄金比例**：`ProjectListRow` 与 `ProjectGridCard` 仅在「翻译」项目（`item.kind != "reference"`）显示 **`3dp` 纤细底边通栏进度条**（`CardBottomProgressBar`，0% 保留极淡轨道，随外卡圆角裁切），「参考库」隐藏进度条并恢复完整底部内边距；`ProjectListRow` 对齐 MD3 三行列表标准：**整卡高 `88dp`**、`60dp` 方形封面（`10dp` 同心圆角）、四周外框 `14dp`（有进度条底 `11+3=14dp` / 无进度条底 `14dp`）、`12dp` 光学图文距，右侧三行 `UntrimmedCenter` 文字总高 `~52dp`（`18.5 + 2 + 15.5 + 2 + 14`）垂直居中于封面（上下各内收 `~4dp`）。
6. **编辑页顶栏对齐与封面圆角比例联动**：`EditorScreen` 顶栏左屏边到 `←` 箭头必须与页面水平边距同轴（手机 `16dp` / 桌面 `24dp`），箭头到 `40dp` 封面间距小于左边距（手机 `14dp`），封面到标题 **`9dp`**（光学对齐）；`40dp` 封面圆角按当前来源形态等比例联动（`CoverEditorFromCard = 5.dp` 匹配网格卡 / `CoverEditorFromList = 7.dp` 匹配长条，Hero 动画起止同步平滑插值）；顶栏标题/副标题采用 `UntrimmedCenter` + `18.5sp / 14sp` 紧致行高（`spacedBy(2.dp)`）+ `-1.5dp` 光学居中修正，对齐 `ProjectListRow` 标准。
7. **全站弹窗底座沉浸与安全边距**：`ExpressiveDialog` 底座统一承担全屏沉浸遮罩（Android `DialogWindow` 启用 `decorFitsSystemWindows = false`、`setBackgroundDrawableResource(transparent)`、`MATCH_PARENT`、`FLAG_LAYOUT_IN_SCREEN`、`SHORT_EDGES|ALWAYS` 以及 API 30+ **`fitInsetsTypes = 0` / `fitInsetsSides = 0` / `isFitInsetsIgnoringVisibility = true`**）及 `statusBarsPadding().navigationBarsPadding().imePadding().padding(16.dp)`；子弹窗调用方**严禁**重复添加外层 `padding(horizontal = 16.dp)` 或 `.fillMaxWidth(0.92f)`。
8. **禁止固定高度 `Box` 包装多行文字块**：明确 `lineHeight` 与间距，避免无障碍放大字号时被裁切。

---

## 4. 一级页面 vs 二级页面骨架与分割线

- **四大一级页面（项目 / 词典 / 检译 / 设置）**：
  - **零分割线**：顶栏下方无 `HorizontalDivider`，桌面双栏之间无 `VerticalDivider`（统一使用 `20dp` 留白或圆角色阶面板区隔）。
  - 标题锚点像素级一致：桌面 `24dp` 左边距、`16dp` 上边距、`40dp` 行高、`25sp Bold`（`ExpressiveStickyHeader` / `ExpressivePageTitle`）；手机 `16dp` 左右边距、`12dp` 上边距、`8dp` 下边距、`40dp` 行高。
  - 词典与检译页统一复用唯一 `ExpressiveSearchBar`（`48dp` 高、右侧单圆形提交按钮、无左侧冗余放大镜）。
- **二级页面（编辑器 `EditorScreen`）**：
  - 顶栏保留极淡 `1dp outlineVariant@0.35f` 分割线，用于区隔固定工具栏与滚动歌词正文。
  - 桌面端所有带 `DesktopVerticalScrollbar` 的滚动列表必须预留 `YoiyaSpacing.DesktopScrollbarGutter`（`14dp`）右侧安全槽位，严禁滚动条压盖卡片或 `⋮` 按钮。

---

## 5. 标准组件目录

- **页面标题与顶栏**：`ExpressiveStickyHeader`、`ExpressivePageTitle`
- **容器体系**：`ExpressivePaneContainer`（24dp）、`ExpressiveCard`（20dp）、`ExpressiveSubCard`（14dp）
- **输入与搜索**：`ExpressiveFormField`（替代所有原生 `OutlinedTextField`）、`ExpressiveSearchBar`（48dp 主搜索栏）、`ExpressiveTextField`（工具栏轻量筛选框）
- **滑块与空态**：`ExpressiveSlider`（28dp 紧凑无死区）、`ExpressiveEmptyState`（48dp 图标 → 14dp → 标题 → 6dp → 副标题）
- **设置行**：`AdaptiveSettingRow`、`SettingSwitchRow`（统一 `4dp` 间距 + `17.5sp` 说明行高）
- **36dp 交互胶囊**：`ExpressiveSegmentedControl`、`ExpressiveFilledButton`、`ExpressiveTonalButton`、`ExpressiveOutlinedButton`、`ExpressiveTextPillButton`、`ExpressiveTogglePill`
- **只读微徽章**：`ExpressiveChip`（固定 `20dp` 高、无字垫居中）

---

## 6. Motion 动效规范（`YoiyaMotionTokens.kt`）

基于 Material 3 Expressive 的 **Spatial（空间）vs Effects（效果）** 分离原则，采用**克制的 Expressive 混合质感**，全站常量定义于 `YoiyaMotion`：

| Token / 助手 | 类型 | 参数 | 适用场景 |
| :--- | :--- | :--- | :--- |
| `YoiyaMotion.spatialFast()` | Spatial Spring | `damping 0.80, stiffness 620` | 按钮/胶囊按压回弹（`0.97f`）、分段指示器 |
| `YoiyaMotion.spatialDefault()` | Spatial Spring | `damping 0.84, stiffness 420` | 弹窗入场（缩放 `0.94→1.0` + 上浮 `10dp→0dp`）、侧栏展开、抽屉滑入 |
| `YoiyaMotion.spatialGentle()` | Spatial Spring | `damping 0.88, stiffness 320` | 大面积容器重排 |
| `YoiyaMotion.effectsFast()` / `effectsDefault()` | Effects Spring | `damping 1.0`（零过冲） | 透明度、颜色、遮罩等非空间变化 |
| `YoiyaMotion.StandardEasing` / `DurationSlideMs` | Lateral Peer | `CubicBezier(0.2,0,0,1), 250ms` | 同级子 Tab 滑动（项目/检译/设置分区） |
| `ExpressiveDialog` / `ExpressiveDialogHost` / `ExpressiveAlertDialog` | Modal Pair | 入场遮罩 `180ms` + 空间弹入；退场 `150ms` 微缩 `0.96f` + 淡出（零回弹） | 全站所有大小弹窗与确认框（严禁裸用 `Dialog` / `AlertDialog`） |
| `YoiyaMotion.sidebarEnter()` / `sidebarExit()` | Side Panel | `spatialDefault` + 淡入/淡出 | 桌面端工具栏、AI 历史侧栏、编辑器 AI 面板 |
| `YoiyaMotion.collapseEnter()` / `collapseExit()` | Collapsible | `200ms/160ms` 展开/收起 + 淡入/淡出 | 段落折叠、筛选条展开、词典释义/Markdown 折叠块 |

---

## 7. UI 评审检查表

- [ ] 一级页面顶栏与双栏之间是否无任何 `HorizontalDivider` / `VerticalDivider`？
- [ ] 四大一级 Tab 切换时，标题坐标、水平边距、搜索栏高度（`48dp`）与顶栏控件高度（`36dp`）是否零跳动？
- [ ] 是否零原生 `OutlinedTextField`、零裸 `Slider`、零 `drawBehind` 伪卡片边框？
- [ ] 桌面端滚动列表是否预留 `DesktopScrollbarGutter`（`14dp`）右侧槽位？
- [ ] 所有标题+副标题堆叠块是否设置了 `spacedBy(>= 4.dp)` 且遵循 `includeFontPadding = false`？
- [ ] 弹窗底栏是否统一使用单行 `36dp` `Expressive*Button`？
- [ ] 是否零裸 `Dialog(` / `AlertDialog(`（全部复用 `ExpressiveDialog` / `ExpressiveDialogHost` / `ExpressiveAlertDialog`）？
- [ ] 新增侧栏、抽屉、折叠区是否复用 `YoiyaMotion.*` 预设？
