<div align="center">
  <img src="packaging/icons/app_logo.png" width="96" height="96" alt="ADB 文件管理器图标" />
  <h1>ADB 文件管理器</h1>
  <p><strong>基于 Kotlin、Compose Desktop 与 Fluent UI 构建的现代化双栏 Android 桌面文件管理器与开发者工具箱。</strong></p>

  <p>
    <a href="https://kotlinlang.org/"><img src="https://img.shields.io/badge/Kotlin-2.4.10-blue.svg" alt="Kotlin" /></a>
    <a href="https://www.jetbrains.com/lp/compose-multiplatform/"><img src="https://img.shields.io/badge/Compose-1.9.0-green.svg" alt="Compose" /></a>
    <a href="https://github.com/wkbin/AdbFileManager/releases/latest"><img src="https://img.shields.io/badge/version-v3.4.0-orange.svg" alt="Version" /></a>
    <img src="https://img.shields.io/badge/platform-Windows%20%7C%20macOS%20(arm64%2Fx64)%20%7C%20Linux-informational.svg" alt="Platform" />
    <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-lightgrey.svg" alt="License" /></a>
  </p>

  <p>
    <a href="https://github.com/wkbin/AdbFileManager/releases/latest"><strong>下载最新安装包</strong></a>
    &nbsp;·&nbsp;
    <a href="README.md">English</a>
    &nbsp;·&nbsp;
    <a href="README_zh.md">简体中文</a>
  </p>
</div>

<p align="center">
  <img src="docs/images/hero-dual-pane.png" width="100%" alt="双栏文件管理与后台并发传输队列" />
</p>

## 界面预览

| Fluent 深色主题与缩略图网格 | 停靠式 Logcat 与多标签彩色终端 |
| :---: | :---: |
| <img src="docs/images/dark-grid-thumbnails.png" width="100%" alt="深色主题与缩略图网格视图" /> | <img src="docs/images/logcat-and-terminal.png" width="100%" alt="停靠式 Logcat 与多标签终端" /> |
| **设备硬件、电池健康与存储仪表盘** | **内置 SQLite3 数据库与 DDL 查看器** |
| <img src="docs/images/device-dashboard.png" width="100%" alt="设备状态与信息仪表盘" /> | <img src="docs/images/sqlite-viewer.png" width="100%" alt="内置 SQLite3 数据库查看器" /> |

## 主要功能

- **Fluent UI**：使用 [Compose Fluent UI](https://github.com/compose-fluent/compose-fluent-ui) 的控件与图标，统一弹窗、输入校验、滚动条、悬浮提示和浅色／深色／跟随系统主题。
- **可选 Kadb 无线后端**：支持 Android 无线调试配对、直接无线文件传输与 Shell 命令，以及通过 mDNS 发现连接端口；仍可使用原有 ADB 后端。

- **双栏文件管理器与可调分栏**：左侧浏览本地电脑，右侧浏览 Android 设备；支持拖拽调整左右宽度比例并持久化记忆、鼠标右键菜单、列表／缩略图网格切换，以及本地文件移入系统回收站安全删除。
- **可折叠本地栏**：可折叠为紧凑窄栏，恢复接近旧版的设备单栏体验；应用会记住选择。
- **可靠的 Windows 与打包传输**：使用结构化进程参数，并通过纯 ASCII 暂存文件上传、Android 端重命名保留空格与 Unicode 文件名；多文件目录自动使用 `.zip` 或 `.tar.gz` 打包高速上传。
- **传输队列与冲突处理**：支持 1–4 并发后台传输、任务取消／重试以及跳过／替换／保留两份冲突决策。
- **双向拖放**：支持两栏之间以及与桌面系统资源管理器之间的拖放导出与导入。
- **Root (`su`) 与 `run-as` 全链路提权**：支持在 Root 或可调试应用沙盒目录下浏览、拖放上传、新建、复制、移动、重命名、删除及修改权限。
- **全能内置查看器与编辑器**：代码编辑器（语法高亮、查找替换、格式化／压缩、无损编码保存）、可缩放图片预览、ZIP/APK 压缩包浏览器、纯 Kotlin 只读 SQLite3 `.db` 查看器（支持搜索、DDL 查看、`WITHOUT ROWID` 表与 CSV 导出）以及通用十六进制 Hex 查看器。
- **双向文件夹同步**：支持本地与设备目录递归对比（双向增量、仅上传、仅下载、单向镜像清理），一键加入传输队列执行。
- **停靠式 Logcat、ADB 终端与多设备群控**：支持多标签 ANSI 彩色终端、Ctrl+C 中断与持久化自定义命令片段；停靠与弹窗双形态 Logcat（级别／进程过滤）；以及多设备并发执行 Shell、批量装 APK 与批量推送文件。
- **无线配对与投屏工具**：支持二维码无线配对、局域网 mDNS 设备发现一键连接、友好机型展示与自定义设备备注名、应用管理（APK 详情解析、备份、冻结／解冻、卸载）、Scrcpy 投屏、截图、录屏及双向剪贴板。
- **自适应桌面界面**：窗口尺寸根据屏幕动态计算，支持浅色、深色、跟随系统主题及中英文界面。

## 近期更新

**3.4.0** 全面升级窗口与双栏桌面体验（无边框八向拖拽缩放、最大化／还原按钮、统一单行路径栏、底部双栏状态栏、方向键／回车／F2 键盘导航及 `Ctrl`/`Shift` 点击多选），大幅降低内存与 ADB 开销（`<=256px` 下采样缩略图内存 LRU 缓存、多设备并行轮询、应用管理与设备信息单次批量查询、`adb pull -p` 原生进度、Logcat 批量节流），为本地栏接入内置代码编辑器，增强图片预览（后台 Skia/WebP 解码、滚轮缩放、90° 旋转）与目录同步筛选，并新增 macOS Apple Silicon (`macos-arm64`) 原生安装包构建。

### v3.1.0 引入的变化

v3.1.0 将原来的设备单栏文件视图升级为双栏工作流，并加入完整的代码编辑器和终端体验。同时修复了 Windows CP936/GBK 环境中，文件名包含空格或非 ASCII 字符时上传失败、远程文件名截断或损坏的问题。

详细功能对比、修复内容和升级说明请查看 [v3.1.0 发布说明](RELEASE_NOTES_v3.1.0.md)。

## 运行要求

- Windows、macOS 或 Linux 桌面系统
- 已启用 ADB 调试的 Android 设备或模拟器
- 从源码构建时需要 Java 25

安装包包含 Java 运行时，运行安装后的应用无需另行安装 Java。

应用已经内置 ADB，也可在设置中选择自定义可执行文件或系统 PATH 中的版本。Windows 启动时会先用 SHA-256 校验内置与本地运行时；内容一致或 `adb.exe` 正在运行时不会强行覆盖。

## 安装

请从 [GitHub Releases](https://github.com/wkbin/AdbFileManager/releases) 下载对应系统的安装包。Windows 用户可直接安装 `.msi` 文件。

### 从源码运行

```bash
git clone https://github.com/wkbin/AdbFileManager.git
cd AdbFileManager
./gradlew run
```

Windows PowerShell 中请使用 `.\gradlew.bat` 替代 `./gradlew`。构建前，请将 `JAVA_HOME` 指向 JDK 25 安装目录。

运行测试：

```bash
./gradlew test
```

无线真机冒烟测试只有在提供设备与认证环境变量后才会运行，否则自动跳过；普通测试无需连接设备。

构建当前系统的发布安装包：

```bash
./gradlew packageReleaseDistributionForCurrentOS
```

原生安装包需要在对应操作系统上构建：

| 平台 | 安装包 | 额外打包工具 |
| --- | --- | --- |
| Windows x64 | `.msi` | WiX Toolset 3.x，`candle.exe` 和 `light.exe` 需加入 PATH |
| macOS arm64 / x64 | `.dmg` | macOS 打包工具 |
| Linux x64 | `.deb` | `fakeroot` 与 Debian 打包工具 |

发布安装包输出到 `build/compose/binaries/main-release/`。GitHub Actions 工作流会配置各平台运行器所需的工具。

## 自动构建与发布

GitHub Actions 会在向 `main` 推送代码及创建 Pull Request 时，运行 Windows、macOS 和 Linux 三个平台的测试。

发布前，将 `src/main/kotlin/Constants.kt` 中的 `Constants.VERSION` 与 `gradle.properties` 中的 `app.version` 更新为相同的 `X.Y.Z` 版本。将这些改动与工作流一起提交后，创建并发布标签为 `vX.Y.Z` 或 `X.Y.Z` 的 GitHub Release。全部构建通过后，工作流会将 Windows `.msi`、macOS（`arm64` 与 `x64`）`.dmg` 和 Linux `.deb` 安装包上传到该 Release。

也可以在 Actions 页面手动运行 **Build and release desktop apps**，下载构建产物进行验证。安装包包含 Java 运行时，当前产物为未签名版本。仅推送标签不会发布安装包，需要发布 GitHub Release 或手动运行工作流。失败时可下载 `reports-<platform>` 报告；原生打包错误可查看其中的 `build/compose/logs/`。

## 使用方式

1. 在 Android 设备上启用 USB 调试，并通过 USB 或无线 ADB 连接。
2. 在 ADB 文件管理器中选择设备。
3. 在左栏浏览本地目录，在右栏浏览 Android 存储空间。
4. 点击文件行上的方向箭头复制到另一栏，或从文件行的拖拽手柄开始拖放。
5. 点击 Android 侧支持的文本文件，可直接打开并编辑。
6. 点击终端按钮可执行交互式 ADB 或设备 Shell 命令。

本地与设备双栏均支持鼠标右键菜单、列表／缩略图网格切换及内置预览工具（图片、压缩包、SQLite 数据库与只读十六进制查看）；本地删除在系统支持时会优先移至系统回收站并二次确认。

### 无线调试与 Kadb

默认后端调用 ADB 可执行文件。如需尝试直接无线后端，请先在设置中启用 **Kadb 无线后端（实验性）**，再打开 **无线连接**。

1. 在 Android 11 及以上设备中启用无线调试，并确保手机与电脑处于同一网络。
2. 在手机中打开「使用配对码配对设备」，在应用中填写 IP、配对端口和当前六位配对码。
3. 填写无线调试主页面显示的连接端口。启用 Kadb 后，也可留空以尝试通过 mDNS 自动发现。
4. 已与该后端配对的设备可以不填配对端口和配对码。

配对端口与连接端口是两个不同的值。网络不支持自动发现时，请手动填写连接端口。USB 连接、投屏和原生 ADB 命令仍需要 ADB 可执行文件。

## Windows 使用提示

- 不要直接导出到 `C:\Users` 等受保护目录。请先进入自己的用户目录、下载、桌面或其他可写目录。
- 应用会在导出前检查目标目录；本地目录只读时会禁用向左复制、移动操作。
- 即使系统 ANSI 代码页为 GBK/CP936，也支持包含空格、中文、日文等字符的文件名。

## 技术栈

- Kotlin、Kotlin Coroutines 和 Flow
- Compose Desktop、[Compose Fluent UI](https://github.com/compose-fluent/compose-fluent-ui) 与 Fluent 图标
- Android Debug Bridge（ADB），可选 [Kadb](https://github.com/flyfishxu/Kadb) 无线传输后端
- Koin 依赖注入
- Mozilla Universal Charset Detector

## 贡献

欢迎贡献代码、报告问题或提出功能建议，详情请查看[贡献指南](CONTRIBUTING_zh.md)。

## 许可证

本项目基于 [MIT 许可证](LICENSE)发布。
