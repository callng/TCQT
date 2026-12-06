param(
    [Parameter(Mandatory = $true)][string]$Serial,
    [Parameter(Mandatory = $true)][string]$Apk,
    [string]$SdkPath = $env:ANDROID_HOME
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
if (!$SdkPath) {
    $line = Get-Content (Join-Path $repo 'local.properties') | Where-Object { $_.StartsWith('sdk.dir=') } | Select-Object -First 1
    if (!$line) { throw 'Pass -SdkPath or configure sdk.dir.' }
    $SdkPath = $line.Substring(8).Replace('\:', ':').Replace('\\', '\')
}
$build = Get-Content (Join-Path $repo 'build.gradle.kts') -Raw
$ndk = [regex]::Match($build, 'val androidNdkVersion = "([^"]+)"').Groups[1].Value
$compiler = Join-Path $SdkPath "ndk/$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/aarch64-linux-android33-clang++.cmd"
$adb = Join-Path $SdkPath 'platform-tools/adb.exe'
$buildTools = Get-ChildItem (Join-Path $SdkPath 'build-tools') -Directory |
    Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' } |
    Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
$d8 = Join-Path $buildTools.FullName 'd8.bat'
$compileSdk = [regex]::Match($build, 'val androidCompileSdkVersion = (\d+)').Groups[1].Value
$compileMinor = [regex]::Match($build, 'val androidCompileSdkMinorVersion = (\d+)').Groups[1].Value
$androidJar = Join-Path $SdkPath "platforms/android-$compileSdk.$compileMinor/android.jar"
if ((& $adb -s $Serial shell getprop ro.product.cpu.abi).Trim() -ne 'arm64-v8a') { throw 'Payload test requires arm64.' }
$api = [int](& $adb -s $Serial shell getprop ro.build.version.sdk)
if ($api -lt 33 -or $api -gt 37) { throw "Unsupported Android API $api (33..37 required)." }
$output = Join-Path $repo 'app/build/native-tests/payload-classloader'
New-Item -ItemType Directory -Force $output | Out-Null
$lib = Join-Path $output 'libpayload-classloader-test.so'
& $compiler '-std=c++20' '-O2' '-Wall' '-Wextra' '-Werror' '-shared' '-fPIC' '-static-libstdc++' `
    '-Wl,-z,max-page-size=16384' "-I$(Join-Path $repo 'app/src/main/cpp')" `
    (Join-Path $repo 'app/src/test/cpp/payload_classloader_test.cpp') `
    (Join-Path $repo 'app/src/main/cpp/zygisk/payload.cpp') `
    (Join-Path $repo 'app/src/main/cpp/zygisk/logging/log_file.cpp') '-llog' '-o' $lib
if ($LASTEXITCODE -ne 0) { throw 'Payload native build failed.' }
& javac '--release' '17' '-cp' $androidJar '-d' $output `
    (Join-Path $repo 'app/src/test/zygisk/PayloadClassLoaderRegression.java') `
    (Join-Path $repo 'app/src/test/zygisk/PayloadLibraryProbe.java')
if ($LASTEXITCODE -ne 0) { throw 'Payload Java build failed.' }
& $d8 '--min-api' '33' '--lib' $androidJar '--output' (Join-Path $output 'runner.zip') `
    (Join-Path $output 'PayloadClassLoaderRegression.class')
if ($LASTEXITCODE -ne 0) { throw 'Payload runner DEX build failed.' }
& $d8 '--min-api' '33' '--output' (Join-Path $output 'probe.zip') `
    (Join-Path $output 'PayloadLibraryProbe.class')
if ($LASTEXITCODE -ne 0) { throw 'Payload fixture DEX build failed.' }
$graphicsLib = Join-Path $output 'libandroidx.graphics.path.so'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $Apk).Path)
try {
    $entry = $zip.GetEntry('lib/arm64-v8a/libandroidx.graphics.path.so')
    if (!$entry) { throw 'APK does not contain the AndroidX graphics-path library.' }
    [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $graphicsLib, $true)
} finally {
    $zip.Dispose()
}
# Include the APK's DEX files: graphics-path's JNI_OnLoad registers methods on
# its AndroidX classes, which must belong to this same payload class loader.
$payload = Join-Path $output 'payload.zip'
Copy-Item -LiteralPath $Apk -Destination $payload -Force
$zip = [System.IO.Compression.ZipFile]::Open($payload, [System.IO.Compression.ZipArchiveMode]::Update)
$probe = [System.IO.Compression.ZipFile]::OpenRead((Join-Path $output 'probe.zip'))
try {
    $dexCount = @($zip.Entries | Where-Object { $_.FullName -match '^classes(\d+)?\.dex$' }).Count
    $source = $probe.GetEntry('classes.dex').Open()
    $target = $zip.CreateEntry("classes$($dexCount + 1).dex").Open()
    try { $source.CopyTo($target) } finally { $source.Dispose(); $target.Dispose() }
} finally {
    $zip.Dispose()
    $probe.Dispose()
}
$remote = '/data/local/tmp/tcqt-payload-test-' + [guid]::NewGuid().ToString('N')
try {
    & $adb -s $Serial shell mkdir -p $remote
    if ($LASTEXITCODE -ne 0) { throw 'Cannot create test directory.' }
    & $adb -s $Serial push $lib $graphicsLib (Join-Path $output 'runner.zip') (Join-Path $output 'payload.zip') $remote
    if ($LASTEXITCODE -ne 0) { throw 'Cannot deploy test.' }
    & $adb -s $Serial shell chmod 444 "$remote/libpayload-classloader-test.so" "$remote/libandroidx.graphics.path.so" "$remote/runner.zip" "$remote/payload.zip"
    if ($LASTEXITCODE -ne 0) { throw 'Cannot protect test files.' }
    # Disposable shell process; no host settings or UI state are changed.
    $result = & $adb -s $Serial shell "CLASSPATH=$remote/runner.zip app_process -Xcheck:jni /system/bin PayloadClassLoaderRegression $remote/libpayload-classloader-test.so $remote/payload.zip $remote" 2>&1
    $exitCode = $LASTEXITCODE
    $result | Tee-Object -FilePath (Join-Path $output "api-$api.txt")
    if ($exitCode -ne 0 -or !($result -match 'PAYLOAD_CLASS_LOADER_PASS')) { throw "Payload class loader test failed: API $api" }
} finally {
    & $adb -s $Serial shell rm -f "$remote/libpayload-classloader-test.so" "$remote/libandroidx.graphics.path.so" "$remote/runner.zip" "$remote/payload.zip"
    & $adb -s $Serial shell rmdir $remote
}
