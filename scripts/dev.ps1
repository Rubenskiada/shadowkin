# Developer shortcuts for Shadowkin on Windows. Usage: .\scripts\dev.ps1 build|test|install|run|log|record|emulator [name]
param(
    [ValidateSet('build', 'test', 'install', 'run', 'log', 'record', 'emulator')][string]$Task = 'build',
    [string]$FixtureName = 'capture'
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root

# A JAVA_HOME left behind by an uninstalled tool breaks Gradle; fall back to any installed JDK 17+.
if ($Task -in 'build', 'test' -and (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe')))) {
    $candidates = @('C:\Program Files\Android\Android Studio\jbr') +
        (Get-ChildItem 'C:\Program Files\Microsoft', 'C:\Program Files\Eclipse Adoptium', 'C:\Program Files\Java' -Directory -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -match '^jdk-(1[7-9]|2\d)' } | Sort-Object Name -Descending | ForEach-Object FullName)
    $jdk = $candidates | Where-Object { Test-Path (Join-Path $_ 'bin\java.exe') } | Select-Object -First 1
    if (-not $jdk) { throw 'No JDK 17+ found. Install one or set JAVA_HOME.' }
    $env:JAVA_HOME = $jdk
    Write-Host "Using JDK at $jdk"
}

$apk = Join-Path $root 'app\build\outputs\apk\debug\app-debug.apk'
$log = Join-Path $root 'app\build\last-build.txt'
New-Item -ItemType Directory -Force (Split-Path $log) | Out-Null

function Invoke-Gradle([string[]]$tasks) {
    & .\gradlew.bat @tasks --console=plain *> $log
    $ok = $LASTEXITCODE -eq 0
    Select-String -Path $log -Pattern '^e: |^w: |FAILED|BUILD (SUCCESSFUL|FAILED)|tests completed' | ForEach-Object { $_.Line }
    if (-not $ok) { throw "Gradle failed; full log: $log" }
}

switch ($Task) {
    'build' { Invoke-Gradle @(':core:test', ':app:assembleDebug') }
    'test' { Invoke-Gradle @(':core:test') }
    'install' { adb install -r $apk }
    'run' { adb shell am start -n app.shadowkin/.platform.LaunchActivity }
    'log' { adb logcat -d -s Shadowkin:V ShadowkinAudio:V AndroidRuntime:E }
    'record' {
        $out = Join-Path $root "core\src\test\resources\real\$FixtureName-emulator-webcam.txt"
        New-Item -ItemType Directory -Force (Split-Path $out) | Out-Null
        adb logcat -c
        adb shell setprop log.tag.ShadowkinFrames DEBUG
        Write-Host "Recording webcam hand frames for 6 seconds into $out ..."
        Start-Sleep -Seconds 6
        adb shell setprop log.tag.ShadowkinFrames INFO
        $lines = adb logcat -d -s ShadowkinFrames:D | Where-Object { $_ -match 'ShadowkinFrames:\s*(.+)$' } | ForEach-Object { $Matches[1].Trim() }
        $lines | Set-Content -Path $out -Encoding UTF8
        Write-Host "Saved $($lines.Count) frames to $out"
    }
    'emulator' {
        # pico-cli's environment minus AEMU_TEST_SERVER_PORT: with that test server on, the emulator quits soon after pico-cli exits.
        $emu = Join-Path $env:LOCALAPPDATA 'PICO\sdk\6.2\emulator'
        $env:ANDROID_AVD_HOME = Join-Path $HOME '.pico\avd'
        $env:ANDROID_EMULATOR_HOME = $env:ANDROID_AVD_HOME
        $env:ANDROID_SDK_HOME = Join-Path $HOME '.pico'
        $env:ANDROID_SDK_ROOT = Join-Path $emu 'system-images'
        'AEMU_TEST_SERVER_PORT', 'ANDROID_HOME', 'QT_PLUGIN_PATH', 'QT_QPA_PLATFORM_PLUGIN_PATH', 'QT_QPA_PLATFORM', 'QML2_IMPORT_PATH' | ForEach-Object { Remove-Item "Env:$_" -ErrorAction SilentlyContinue }
        # Keep the emulator off the NVIDIA GPU: its shader compiler (nvgpucomp64.dll, driver of 2026-11-28) kills qemu
        # as soon as the guest's spatial engine starts Vulkan after boot, and the bundled SwiftShader corrupts the heap.
        # shortcut: Intel iGPU only, until a fixed NVIDIA driver is out.
        $icd = (Get-ChildItem "$env:WINDIR\System32\DriverStore\FileRepository\iigd_dch.inf_amd64_*\igvk64.json" | Select-Object -First 1).FullName
        if (-not $icd) { throw 'Intel Vulkan driver not found.' }
        $env:VK_ICD_FILENAMES = $icd
        $env:VK_DRIVER_FILES = $icd
        $env:ANGLE_DEFAULT_PLATFORM = 'vulkan'
        $log = Join-Path $HOME '.pico\logs\emulator-dev'
        Start-Process (Join-Path $emu 'emulator.exe') -ArgumentList '-avd', 'Shadowkin_Emu', '-gpu', 'angle_indirect' -WorkingDirectory $emu -WindowStyle Hidden -RedirectStandardOutput "$log.out.txt" -RedirectStandardError "$log.err.txt"
        Write-Host "Emulator starting; log: $log.out.txt"
    }
}
