param(
    [string] $AndroidSdk = "$env:LOCALAPPDATA/Android/Sdk",
    [string] $Jdk = $env:JAVA_HOME,
    [string] $Keystore = "$env:USERPROFILE/.android/debug.keystore"
)

$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = $Jdk
$platform = Join-Path $AndroidSdk 'platforms/android-34/android.jar'
$buildTools = Join-Path $AndroidSdk 'build-tools/36.0.0'
$destination = Join-Path $PSScriptRoot '../../../src/main/composeResources/files/android/clipboard-reader.apk.b64'
$staging = [IO.Directory]::CreateTempSubdirectory('afm-clipboard-build-').FullName

function Invoke-BuildTool($Tool, [string[]] $Arguments) {
    & $Tool @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Tool exited with code $LASTEXITCODE" }
}

try {
    $compiled = (New-Item -Path (Join-Path $staging 'classes') -ItemType Directory).FullName
    $dex = (New-Item -Path (Join-Path $staging 'dex') -ItemType Directory).FullName
    $unsigned = Join-Path $staging 'unsigned.apk'
    $signed = Join-Path $staging 'reader.apk'

    Invoke-BuildTool (Join-Path $Jdk 'bin/javac.exe') @(
        '-source', '8', '-target', '8', '-encoding', 'UTF-8',
        '-classpath', $platform, '-d', $compiled, (Join-Path $PSScriptRoot 'ReadClipboardActivity.java')
    )
    $classes = @(Get-ChildItem -LiteralPath $compiled -Filter '*.class' -Recurse | Select-Object -ExpandProperty FullName)
    Invoke-BuildTool (Join-Path $buildTools 'd8.bat') (@('--min-api', '23', '--lib', $platform, '--output', $dex) + $classes)
    Invoke-BuildTool (Join-Path $buildTools 'aapt2.exe') @(
        'link', '-I', $platform, '--manifest', (Join-Path $PSScriptRoot 'AndroidManifest.xml'), '-o', $unsigned
    )
    $archive = [IO.Compression.ZipFile]::Open($unsigned, [IO.Compression.ZipArchiveMode]::Update)
    try {
        [IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
            $archive, (Join-Path $dex 'classes.dex'), 'classes.dex'
        ) | Out-Null
    } finally {
        $archive.Dispose()
    }
    Invoke-BuildTool (Join-Path $buildTools 'apksigner.bat') @(
        'sign', '--ks', $Keystore, '--ks-pass', 'pass:android', '--key-pass', 'pass:android',
        '--ks-key-alias', 'androiddebugkey', '--out', $signed, $unsigned
    )
    Invoke-BuildTool (Join-Path $buildTools 'apksigner.bat') @('verify', $signed)
    [IO.File]::WriteAllText($destination, [Convert]::ToBase64String(
        [IO.File]::ReadAllBytes($signed), [Base64FormattingOptions]::InsertLineBreaks
    ))
} finally {
    $resolved = (Resolve-Path -LiteralPath $staging).Path
    if ($resolved -eq $staging) { Remove-Item -LiteralPath $resolved -Recurse -Force }
}
