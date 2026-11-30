# ADB 文件管理器

*阅读：[English](README.md) | [中文](README_zh.md)*

一款使用 Kotlin、Compose Desktop 和 Fluent UI 构建、通过 ADB 浏览和管理 Android 设备的桌面文件管理器。

![Kotlin](https://img.shields.io/badge/Kotlin-2.4.10-blue.svg)
![Compose](https://img.shields.io/badge/Compose-1.9.0-green.svg)
![Version](https://img.shields.io/badge/version-v3.2.0-orange.svg)
![License](https://img.shields.io/badge/license-MIT-lightgrey.svg)

## 主要功能

- **Fluent UI**：使用 [Compose Fluent UI](https://github.com/compose-fluent/compose-fluent-ui) 的控件与图标，统一弹窗、输入校验、滚动条、悬浮提示和浅色／深色／跟随系统主题。
- **可选 Kadb 无线后端**：支持 Android 无线调试配对、直接无线文件传输与 Shell 命令，以及通过 mDNS 发现连接端口；仍可使用原有 ADB 后端。

- **双栏文件管理器**：左侧浏览本地电脑，右侧浏览 Android 设备，并可双向复制文件。
- **可折叠本地栏**：可折叠为紧凑窄栏，恢复接近旧版的设备单栏体验；应用会记住选择。
- **可靠的 Windows 传输**：使用结构化进程参数，并通过纯 ASCII 暂存文件上传、Android 端重命名，解决旧代码页 Windows 上空格、中文、日文等文件名损坏的问题。
- **双向拖放**：支持两栏之间及应用与操作系统之间拖放。拖放只能从独立手柄发起，避免点击文件夹时误触复制。
- **可取消传输**：取消会终止传输协程与 ADB 子进程、复位界面状态，并清理由本次操作新建的残缺文件。
- **内置代码编辑器**：支持语法高亮、查找替换、撤销重做、编码切换、光标位置以及无损 UTF-8 保存。
- **ADB 终端**：支持多个交互式终端标签、命令模式切换，以及把本地文件拖入命令。
- **设备工具**：应用列表、APK 备份与卸载、截图、剪贴板、书签、搜索、排序、权限修改、重命名、复制、移动、删除和批量操作。
- **自适应桌面界面**：窗口尺寸根据屏幕动态计算，支持浅色、深色、跟随系统主题及中英文界面。

## 近期更新

**3.2.0** 采用 Compose Fluent UI，统一弹窗尺寸与滚动行为，完善长文件名和多行输入布局，并加入实验性的 Kadb 无线后端。发布 GitHub Release 时，可通过 GitHub Actions 自动打包三个桌面平台。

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
| macOS x64 | `.dmg` | macOS 打包工具 |
| Linux x64 | `.deb` | `fakeroot` 与 Debian 打包工具 |

发布安装包输出到 `build/compose/binaries/main-release/`。GitHub Actions 工作流会配置各平台运行器所需的工具。

## 自动构建与发布

GitHub Actions 会在向 `main` 推送代码及创建 Pull Request 时，运行 Windows、macOS 和 Linux 三个平台的测试。

发布前，将 `src/main/kotlin/Constants.kt` 中的 `Constants.VERSION` 与 `build.gradle.kts` 中的 `nativeDistributions.packageVersion` 更新为相同的 `X.Y.Z` 版本。将这些改动与工作流一起提交后，创建并发布标签为 `vX.Y.Z` 或 `X.Y.Z` 的 GitHub Release。三端构建全部通过后，工作流会将 x64 Windows `.msi`、macOS `.dmg` 和 Linux `.deb` 安装包上传到该 Release。

也可以在 Actions 页面手动运行 **Build and release desktop apps**，下载构建产物进行验证。安装包包含 Java 运行时，当前产物为未签名版本。仅推送标签不会发布安装包，需要发布 GitHub Release 或手动运行工作流。失败时可下载 `reports-<platform>` 报告；原生打包错误可查看其中的 `build/compose/logs/`。

## 使用方式

1. 在 Android 设备上启用 USB 调试，并通过 USB 或无线 ADB 连接。
2. 在 ADB 文件管理器中选择设备。
3. 在左栏浏览本地目录，在右栏浏览 Android 存储空间。
4. 点击文件行上的方向箭头复制到另一栏，或从文件行的拖拽手柄开始拖放。
5. 点击 Android 侧支持的文本文件，可直接打开并编辑。
6. 点击终端按钮可执行交互式 ADB 或设备 Shell 命令。

本地栏以导航和传输为核心，因此不会提供删除、重命名和权限修改等破坏性本地操作。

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
