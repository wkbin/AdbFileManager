# ADB File Manager

*Read this in [English](README.md) | [中文](README_zh.md)*

A desktop file manager for browsing and managing Android devices through ADB, built with Kotlin, Compose Desktop, and Fluent UI.

![Kotlin](https://img.shields.io/badge/Kotlin-2.4.10-blue.svg)
![Compose](https://img.shields.io/badge/Compose-1.9.0-green.svg)
![Version](https://img.shields.io/badge/version-v3.2.0-orange.svg)
![License](https://img.shields.io/badge/license-MIT-lightgrey.svg)

## Highlights

- **Fluent UI** — controls and icons from [Compose Fluent UI](https://github.com/compose-fluent/compose-fluent-ui), with consistent dialogs, input validation, scrollbars, tooltips, and light/dark/system themes.
- **Optional Kadb wireless backend** — pair with Android Wireless debugging and use direct wireless file transfers and shell commands, with mDNS connection-port discovery. The existing ADB backend remains available.

- **Dual-pane file manager** — browse the local computer on the left and the Android device on the right, then copy files in either direction.
- **Collapsible local pane** — collapse the local pane for a compact, device-focused layout. The preference is remembered between launches.
- **Reliable Windows transfers** — paths are passed as structured process arguments, and uploads use an ASCII staging file plus an Android-side rename to preserve spaces, Chinese, Japanese, and other Unicode names on legacy Windows code pages.
- **Drag and drop** — drag files between the local and Android panes or between the application and the operating system. Dedicated drag handles prevent accidental transfers when opening folders.
- **Cancellable transfers** — cancelling a transfer stops its coroutine and ADB child process, resets the UI, and removes newly created incomplete files.
- **Built-in code editor** — edit remote text files with syntax highlighting, find/replace, undo/redo, encoding selection, cursor position, and lossless UTF-8 saving.
- **ADB terminal** — open multiple interactive terminal tabs, run commands, switch shell modes, and drop local files into commands.
- **Device tools** — application list, APK backup and uninstall, screenshots, clipboard transfer, bookmarks, search, sorting, permissions, rename, copy, move, delete, and batch operations.
- **Adaptive desktop UI** — responsive initial window sizing, light/dark/system themes, and Chinese/English interfaces.

## Recent changes

Version **3.2.0** moves the desktop interface to Compose Fluent UI, refines dialog sizing and scrolling, improves long-filename and multiline-input layouts, and adds an experimental Kadb wireless backend. GitHub Actions can package all three desktop platforms when a release is published.

### Changes introduced in v3.1.0

Version 3.1.0 replaces the former device-only file view with a dual-pane workflow and adds a full editor and terminal experience. It also fixes the Windows CP936/GBK transfer failures that affected filenames containing spaces or non-ASCII characters.

See [Release notes for v3.1.0](RELEASE_NOTES_v3.1.0.md) for the detailed comparison, fixes, and upgrade notes.

## Requirements

- Windows, macOS, or Linux desktop
- An Android device or emulator with ADB debugging enabled
- Java 25 when building from source

Installers include a Java runtime; Java does not need to be installed separately to run the packaged application.

ADB is bundled with the application. Settings also allow a custom executable or the system PATH version. On Windows, the bundled runtime is verified with SHA-256 before use, so an identical or currently running `adb.exe` is not overwritten during startup.

## Install

Download the package for your operating system from the [GitHub Releases](https://github.com/wkbin/AdbFileManager/releases) page. Windows users can install the `.msi` package directly.

### Build from source

```bash
git clone https://github.com/wkbin/AdbFileManager.git
cd AdbFileManager
./gradlew run
```

On Windows PowerShell, use `.\gradlew.bat` in place of `./gradlew`. Set `JAVA_HOME` to a JDK 25 installation before building.

Run tests:

```bash
./gradlew test
```

The wireless hardware smoke test is skipped unless its device and authentication environment variables are supplied. Ordinary tests do not require a connected device.

Build a release installer for the current operating system:

```bash
./gradlew packageReleaseDistributionForCurrentOS
```

Native packages must be built on their corresponding operating system:

| Platform | Installer | Additional packaging tools |
| --- | --- | --- |
| Windows x64 | `.msi` | WiX Toolset 3.x (`candle.exe` and `light.exe` on PATH) |
| macOS x64 | `.dmg` | macOS packaging tools |
| Linux x64 | `.deb` | `fakeroot` and Debian packaging tools |

Release installers are written under `build/compose/binaries/main-release/`. The GitHub Actions workflow configures the runner tools for each platform.

## Automated builds and releases

GitHub Actions runs tests on Windows, macOS, and Linux for pushes to `main` and pull requests.

To publish installers, update `Constants.VERSION` in `src/main/kotlin/Constants.kt` and `nativeDistributions.packageVersion` in `build.gradle.kts` to the same `X.Y.Z` version. Commit those changes together with the workflow, then publish a GitHub Release with the matching `vX.Y.Z` or `X.Y.Z` tag. After all three builds pass, the workflow attaches x64 Windows `.msi`, macOS `.dmg`, and Linux `.deb` installers to that release.

You can also run **Build and release desktop apps** manually from the Actions tab to build downloadable workflow artifacts. The installers include a Java runtime and are unsigned. A tag push alone does not publish installers; publish the GitHub Release or run the workflow manually. On failure, inspect the `reports-<platform>` artifact, including `build/compose/logs/` for native packaging errors.

## Usage

1. Enable USB debugging on the Android device and connect it by USB or wireless ADB.
2. Select the device in ADB File Manager.
3. Browse local folders in the left pane and Android storage in the right pane.
4. Use the arrow action on a row to copy it to the opposite pane, or drag from the row's drag handle.
5. Open supported text files on the Android side to edit them directly.
6. Use the terminal button for interactive ADB or device-shell commands.

The local pane intentionally focuses on navigation and transfer. Destructive local operations such as delete, rename, and permission changes are not exposed there.

### Wireless debugging and Kadb

The default backend uses the ADB executable. To try the direct wireless backend, enable **Kadb wireless backend (experimental)** in Settings, then open **Wireless connection**.

1. Enable Wireless debugging on an Android 11+ device and keep the device and computer on the same network.
2. Open **Pair device with pairing code** on the device. Enter its IP address, pairing port, and current six-digit code in the application.
3. Enter the connection port from the main Wireless debugging screen. With Kadb enabled, you can leave this field blank to attempt mDNS discovery.
4. For a device already paired with this backend, the pairing port and code can be left blank.

The pairing port and connection port are different values. If discovery is unavailable on the network, enter the connection port explicitly. USB connections, screen mirroring, and raw ADB commands still require the ADB executable.

## Notes for Windows

- Avoid exporting into protected folders such as `C:\Users` itself. Open your own user directory, Downloads, Desktop, or another writable folder first.
- The application checks the destination before export and disables opposite-pane copy actions for read-only local folders.
- Unicode and spaced filenames are supported even when the Windows ANSI code page is GBK/CP936.

## Technology

- Kotlin and Kotlin Coroutines/Flow
- Compose Desktop with [Compose Fluent UI](https://github.com/compose-fluent/compose-fluent-ui) and Fluent icons
- Android Debug Bridge (ADB), with optional [Kadb](https://github.com/flyfishxu/Kadb) wireless transport
- Koin dependency injection
- Mozilla Universal Charset Detector

## Contributing

Contributions, issue reports, and feature suggestions are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Released under the [MIT License](LICENSE).
