# 更新日志 / Changelog

## v1.0.1

### 中文

**安装包瘦身（功能不变，仍内置离线 KCEF、离线 Kuromoji 词典与中文字体）**

- **Android**：单 ABI（arm64-v8a）APK 由 58.1 MB 降至约 28 MB。
  - Release 构建开启 R8 代码裁剪与资源裁剪，并补充了 Kuromoji、Zstd 与数据模型的 keep 规则。
  - Kuromoji 词典 `.bin` 改为压缩存储（约 31.9 MB → 12.7 MB）。
  - 移除未使用的 `compose.materialIconsExtended` 依赖。
- **Windows**：
  - 离线 KCEF 包裁剪掉 JDK 虚拟机、编译器、命令行工具、IDE 字体及多余语言包，仅保留 CEF/JCEF 运行所需文件与 `en-US`、`zh-CN`、`zh-TW`、`ja` 语言包。
  - 内置 Java 运行时改用 `jlink` 按需裁剪（约 132.7 MB → 92.5 MB）。
  - 便携包由约 454 MB 降至约 294 MB；解压后由约 824 MB 降至约 548 MB。
  - 同样移除了 `materialIconsExtended`。

**升级说明**

- Android 请使用覆盖安装，数据不受影响。
- 本版本无数据格式变更，备份与词典包保持兼容。

### English

**Smaller packages (no feature changes; offline KCEF, the offline Kuromoji dictionary and the bundled Chinese font are all still included)**

- **Android**: the single-ABI (arm64-v8a) APK shrinks from 58.1 MB to about 28 MB.
  - R8 code and resource shrinking is now enabled for release builds, with keep rules for Kuromoji, Zstd and the data models.
  - Kuromoji dictionary `.bin` files are now stored compressed (about 31.9 MB → 12.7 MB).
  - The unused `compose.materialIconsExtended` dependency has been removed.
- **Windows**:
  - The offline KCEF bundle drops the JDK VM, compiler, CLI tools, IDE fonts and unused locales. Only the files needed by CEF/JCEF and the `en-US`, `zh-CN`, `zh-TW` and `ja` locale packs remain.
  - The bundled Java runtime is now trimmed with `jlink` (about 132.7 MB → 92.5 MB).
  - The portable package goes from about 454 MB to about 294 MB; unpacked size goes from about 824 MB to about 548 MB.
  - `materialIconsExtended` is removed here as well.

**Upgrade notes**

- On Android, install over the existing app; your data is kept.
- There are no data format changes. Backups and dictionary packs remain compatible.
