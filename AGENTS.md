# Yoiya Compose Multiplatform UI 规范

## 弹出菜单 / 「⋮ 更多」菜单（严禁裸用 M3 DropdownMenuItem）
- 在 `shared` 中实现任何下拉菜单、溢出菜单（`⋮`）或桌面端右键菜单时，**禁止直接使用 Material 3 默认的 `DropdownMenuItem`**（默认 48dp 行高、图标与文字间距过大、缺少圆角胶囊悬停态，与 MD3 Expressive 风格割裂）。
- **必须复用** `com.yoiya.ui.components.ExpressiveControls.kt` 中的 `ExpressiveDropdownMenu` 与 `ExpressiveMenuRow`（`RoundedCornerShape(20.dp)`、`surfaceContainerLowest`、细边框、内嵌 `12.dp` 圆角行、`12.dp` 图标文字间距、`18.dp` 图标、`14.5.sp` Medium 文案；危险操作传 `tint = MaterialTheme.colorScheme.error`）。
- 凡在一个页面打磨定型的 Expressive 基础组件（菜单行、按钮、弹窗等），应抽提到 `ExpressiveControls.kt` 共享，禁止长期留作单文件 `private` 导致后续页面重复踩坑。

## KMP 跨端资源打包（`commonMain/resources` → Android APK）
- `com.android.library` 默认**不会**把 `shared/src/commonMain/resources` 打进 APK，桌面端 `:shared:desktopTest` 通过不代表 Android 端包含这些资源。
- `shared/build.gradle.kts` 的 `android { ... }` 块必须保留 `sourceSets["main"].resources.srcDirs("src/commonMain/resources")`。
- 凡新增或修改 `commonMain/resources` 下的文件，在 `:app:assembleDebug` 后须直接检查 `app-debug.apk` 内对应条目存在且大小非零。

## Android ART 256 寄存器 `VerifyError` 防护
- 单个 `@Composable` 页面函数（如 `EditorScreen`、`ProjectsScreen`、`DictionaryScreen`）禁止堆积大量零散 `remember { mutableStateOf(...) }` 局部变量并被多个嵌套 lambda 重复捕获。此类写法在编译期与桌面端均可正常通过，但会在 Android ART 校验时触发 `VerifyError: copy-cat1 vX<-v256+` 导致真机一进入页面即闪退。
- 复杂页面状态必须收口到 `@Stable` 状态类（例如 `EditorScreenState`），并以扩展函数承载页面主体或拆分为低参数子组件。
- 对大型页面做较大幅度改动后，建议用 `dexdump` 校验主方法寄存器数远低于 256。

## 桌面端滚动条与真机覆盖安装安全
- 桌面端滚动条适配器（`DesktopExtras.desktop.kt` 中的 `SafeScrollbarAdapter`）必须保证 `contentSize >= viewportSize >= 1.0` 且数值严格有限，防止布局未完成时 `0.0 / 0.0` 触发 `Scrollbar.skiko.kt` 的 `Cannot round NaN value` 崩溃。
- 重装 Android 包到真机时一律使用 `adb install -r` 覆盖安装，**严禁擅自执行 `adb uninstall`**（会清空用户手机本地词典库与翻译项目）。

## 交互胶囊与弹窗按钮统一规范（严禁拿 ExpressiveChip 当可点击胶囊）
- `ExpressiveChip`（`10.5.sp` / ~20dp）**仅用于只读微型标签/徽章**（如“已安装”“推荐”“默认”“词频”），**严禁**用于可点击的多选开关、单选切换或筛选胶囊。
- 所有交互式胶囊与操作按钮统一使用 `36.dp` 高度 / `12.5.sp` SemiBold 字号，并从 `ExpressiveControls.kt` 复用：
  - 多选切换胶囊：`ExpressiveTogglePill`
  - 单选分段切换：`ExpressiveSegmentedControl`（**禁止同时传 `fullWidth = true` 与 `scrollable = true`**，会与横向滚动容器冲突导致宽度塌缩为 0px）
  - 动作按钮与弹窗底栏：`ExpressiveFilledButton` / `ExpressiveTonalButton` / `ExpressiveOutlinedButton` / `ExpressiveTextPillButton`
- 弹窗底栏禁止混用 `TextButton` 与不同高度的胶囊按钮；统一在 `confirmButton` 中用单行 `Row(spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically)` 放置对齐的 `36.dp` 按钮（`dismissButton = null`）。

## 视觉对齐、排版与框格式强制规范（见 `docs/DESIGN_SYSTEM.md` & `YoiyaDesignTokens.kt`）
- **一级页面零分割线与像素级锚点对齐**：四大一级页面（项目 / 词典 / 检译 / 设置）严禁在顶栏下方或双栏之间添加 `HorizontalDivider` / `VerticalDivider`。顶栏与页面边距必须复用 `YoiyaSpacing`（手机 `16dp` / 桌面 `24dp` / 顶栏行高 `40dp` / 标题 `25sp Bold`，双栏页使用 `ExpressivePageTitle`）。
- **框格式与输入组件统一**：
  - 严禁直接使用原生 `OutlinedTextField`、裸 Material 3 `Slider` 或手写主搜索栏；必须复用 `ExpressiveFormField`（标题外置 + `14dp` 填充框）、`ExpressiveSlider`（`28dp` 紧凑高度，消除 48dp 隐形热区）与 `ExpressiveSearchBar`（`48dp` 高，右侧单圆形提交按钮，无左侧冗余放大镜）。
  - 容器严格遵守 Craft/Linear 双端自适应浮卡与三级同心圆角（浅色 `#FFFFFF` / 深色 `#0B0C0E` 画布 + `#1C1E24` 深石墨浮卡）：`ExpressivePaneContainer`（`24dp`, `surfaceContainerLow` + `cardBorder(0.34f, 0.04f)` 无投影）、`ExpressiveCard`（`20dp`, `surfaceContainerLowest` + `yoiyaCardShadow(5.dp)` + `cardBorder(0.28f, 0.055f)`）、`ExpressiveSubCard`（`14dp`, 无边框 `surfaceContainer`）、项目卡/收藏卡/词典词头卡/检索结果卡（手机端 Craft 柔影 + `0.28f` 发丝边；**桌面端 `yoiyaCardShadow` 禁用静置投影以消除 Skia 塑料感，浅色自动用 `DesktopLightHairlineAlpha = 0.65f` 精致框线**，深色双端均用垂直顶光渐变高光边 `White 0.055f→0.018f→0.0055f`）。所有居中弹窗与 BottomSheet 统一使用 `surfaceContainerLowest`（`tonalElevation = 0.dp`）外壳并严禁使用 `surfaceContainerHigh` 导致输入框/分段器轨道撞色隐身；所有 `ModalBottomSheet` 与自定义底抽屉必须复用共享 `ExpressiveSheetDragHandle()`（`36×4dp` 柔和胶囊，`top=14dp / bottom=14dp` 对称留白）。词典首页双端统一为无外框分节标题行（`28dp` 高）+ 开放式浅灰胶囊 + 独立纯白浮卡收藏项。
  - 严禁使用 `drawBehind` 手绘直线拼接伪卡片边框。
- **Typography 光学排版**：全局保持 `PlatformTextStyle(includeFontPadding = false)`，多行标题/正文用 `YoiyaLineStyles.TrimmedCenter`（`spacedBy(>= 4.dp)`），单行胶囊/按钮/徽章（含 `ExpressiveChip`）及**混排 CJK/拉丁的等高卡片/检索命中标题/顶栏单行文字**必须使用 `YoiyaLineStyles.UntrimmedCenter`（`Trim.None`）并配合充足 `lineHeight`，严禁在单行等高网格卡、徽章同行标题或编辑页顶栏上用 `Trim.Both` 导致跨语种高度错位；编辑页 `40dp` 封面圆角按来源形态等比例联动（`CoverEditorFromCard = 5.dp` / `CoverEditorFromList = 7.dp`，Hero 动画同步插值），顶栏标题/副标题采用 `18.5sp / 14sp` + `-1.5dp` 光学居中；检译页手机空态大卡片底边停在悬浮 Dock 上方（`navigationBars + 90dp`）；`ProjectListRow` 与 `ProjectGridCard` 仅在「翻译」项目（`kind != "reference"`）显示 `3dp` 底边通栏进度条（`CardBottomProgressBar`）；`ProjectListRow` 采用整卡 `88dp`、`60dp` 封面（`10dp` 圆角）、四周外框 `14dp`（有条底 `11+3dp` / 无条底 `14dp`）、`12dp` 图文距 + 右侧 `~52dp` 三行文字垂直居中（上下各内收 `~4dp`）。
- **桌面端滚动条安全槽位**：所有挂接 `DesktopVerticalScrollbar` 的滚动容器在桌面端必须预留 `YoiyaSpacing.DesktopScrollbarGutter`（`14dp`）右侧 `contentPadding`，避免滚动条遮挡卡片或 `⋮` 按钮。
- **全站动效统一（见 `YoiyaMotionTokens.kt`）**：
  - **严禁裸用 `Dialog(` / `AlertDialog(`**：所有大小弹窗与确认弹窗必须复用 `ExpressiveDialog`、`ExpressiveDialogHost` 或 `ExpressiveAlertDialog` / `ExpressiveAlertDialogHost`，确保桌面端与手机端均具备完整的入场（`0.94→1.0` + `10dp` 上浮 + 遮罩淡入）与退场（`150ms` 无回弹微缩淡出）动画；弹窗内关闭按钮应调用 `requestDismiss()` 而非直接置空状态。
  - **复用 `YoiyaMotion` 物理参数**：空间变换使用 `spatialFast/Default/Gentle()`，透明/颜色变化使用 `effectsFast/Default()`（零过冲）；侧栏/抽屉/折叠区必须复用 `YoiyaMotion.sidebarEnter/Exit()`、`drawerSlideIn/Out()`、`collapseEnter/Exit()`，禁止随意手写重复贝塞尔曲线或裸默认 `AnimatedVisibility`。
- **封面本地化与缓存刷新**：`CoverImage` 依赖 `LocalCoverRevision` 并在 `ImageRequest` 上携带版本化 `memoryCacheKey`；任何写入/同步/恢复/自愈本地封面后必须递增 `AppStore.coverRevision`（或经 `refreshProjects()` 触发），且双端（`Main.kt` 与 `MainActivity.kt`）必须初始化 `initYoiyaImageLoader()`。

## Git 分支与日常开发协作规范（`dev` 分支 & Vibe Coding）
- **分支边界（`main` 只读稳定、`dev` 日常迭代）**：正式发版并拉出 `dev` 分支后，日常开发与 AI 辅助改码一律在 `dev`（或临时 `feat/*` / `exp/*` 分支）进行；**严禁直接在 `main` 上做实验性修改**，未经用户明确确认不得向 `main` 合并或执行 `git push`。
- **小步提交留存档点**：每完成一个可编译、验证通过的小功能或 Bug 修复即做一次 `git commit`；大型重构或不确定方案先从 `dev` 切临时分支，失败时直接 `git reset` / 删分支回退，避免多轮叠加改坏后难以恢复。
- **跨端回归门禁（`dev` → `main` 合并前必跑）**：合并回 `main` 发版前至少验证 `:shared:desktopTest`、`:desktopApp:compileKotlin`、`:app:assembleDebug`（含 APK 内 `commonMain/resources` 条目非空校验），并真机 `adb install -r` 复测；合并优先使用 `git merge --no-ff dev` 或 PR 以保持 `main` 清晰的版本节点历史。
- **提交前工作区自查**：每次 `git commit` 前检查 `git status`，确保 `data/`、`local.properties`、`local.env.ps1`、`*.apk`、`*.jks`、`keystore.properties` 及临时导出的备份/测试产物绝不误入暂存区。
