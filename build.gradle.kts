import org.jetbrains.compose.desktop.application.dsl.TargetFormat
plugins {
    alias(libs.plugins.kotlin)
    alias(libs.plugins.kotlinx.serialization)
    alias(libs.plugins.jetbrainsCompose)
    alias(libs.plugins.compose.compiler)
}

val appVersion = providers.gradleProperty("app.version").orElse("3.4.0").get()

group = "top.wkbin"
version = appVersion

repositories {
    mavenCentral()
    maven("https://jitpack.io") {
        content { includeGroup("com.github.Flyfish233") }
    }
    google()
}


dependencies {
    implementation("com.flyfishxu:kadb:2.1.5")
    implementation("org.jmdns:jmdns:3.6.3")
    implementation("com.google.zxing:core:3.5.4")
    implementation("org.conscrypt:conscrypt-openjdk-uber:2.5.2")
    implementation(compose.desktop.currentOs)
    implementation(compose.components.resources)
    implementation("io.github.compose-fluent:fluent:v0.1.0")
    implementation("io.github.compose-fluent:fluent-icons-extended:v0.1.0")
    implementation(libs.filekit.core)
    implementation(libs.filekit.dialogs.compose)
    implementation(libs.kotlinx.serialization)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.juniversalchardet)
    implementation(libs.okhttp)
    implementation(libs.apk.parser)

    implementation(platform(libs.koin.bom))
    implementation(libs.koin.core)
    implementation(libs.koin.compose)
    implementation(libs.koin.compose.viewmodel)
    implementation(libs.navigation.compose)

    testImplementation(kotlin("test"))
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

tasks.withType<Test>().configureEach {
    systemProperty(
        "generateReadmeScreenshots",
        System.getProperty("generateReadmeScreenshots", "false")
    )
}

compose.desktop {
    application {
        mainClass = "MainKt"
        // Use the compilation toolchain for jlink and jpackage as well.
        javaHome = javaToolchains.launcherFor(java.toolchain).get().metadata.installationPath.asFile.absolutePath
        jvmArgs += "--enable-native-access=ALL-UNNAMED"

        buildTypes.release.proguard {
            isEnabled.set(false)
        }

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            // Keep the existing MSI name so Windows Installer recognizes upgrades.
            packageName = when {
                System.getProperty("os.name").startsWith("Windows", ignoreCase = true) -> "AdbFileManager-win"
                else -> "AdbFileManager"
            }
            packageVersion = appVersion
            description = "FileManager For Desktop"
            copyright = "Copyright 2023 Kebin Wang. All rights reserved."
            vendor = "Kebin Wang"
            modules(
                "java.base",
                "java.desktop",
                "java.prefs",
                "java.logging",
                "java.management",
                "java.naming",
                "java.xml",
                "jdk.unsupported",
                "jdk.crypto.ec"
            )

            // 自定义打包输出配置
            macOS {
                // macOS 特定配置
                packageName = "AdbFileManager-mac"
                iconFile.set(project.file("packaging/icons/app_logo.icns"))
                // 不设置 dmgPackageVersion，避免重复添加版本号
            }

            windows {
                // Windows 特定配置
                // 不设置 msiPackageVersion，避免重复添加版本号
                iconFile.set(project.file("packaging/icons/app_logo.ico"))
                shortcut = true
                menu = true
                dirChooser = true
                perUserInstall = true
            }

            linux {
                // Linux 特定配置
                packageName = "adbfilemanager-linux"
                iconFile.set(project.file("packaging/icons/app_logo.png"))
                // 不设置 debPackageVersion，避免重复添加版本号
            }
        }
    }
}
