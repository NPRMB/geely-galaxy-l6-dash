$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$tools = Join-Path $root 'tools'
$bt = Join-Path $tools 'build-tools'
$androidJar = Join-Path $tools 'android-30.jar'
$aapt2 = Join-Path $bt 'aapt2.exe'
$d8Jar = Join-Path $tools 'r8.jar'
$zipalign = Join-Path $bt 'zipalign.exe'
$apksignerJar = Join-Path $bt 'lib\apksigner.jar'

$build = Join-Path $root 'build'
$compiled = Join-Path $build 'compiled'
$gen = Join-Path $build 'gen'
$stubClasses = Join-Path $build 'stub-classes'
$classes = Join-Path $build 'classes'
$dexOut = Join-Path $build 'dex'
$dist = Join-Path $root 'dist'

Remove-Item -Recurse -Force $build -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $compiled, $gen, $stubClasses, $classes, $dexOut, $dist | Out-Null

Write-Host "[1/6] aapt2 compile & link..."
& $aapt2 compile --dir (Join-Path $root 'res') -o (Join-Path $compiled 'res.zip')
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

$unsignedApk = Join-Path $build 'unsigned.apk'
& $aapt2 link -I $androidJar --manifest (Join-Path $root 'AndroidManifest.xml') `
    -A (Join-Path $root 'assets') (Join-Path $compiled 'res.zip') `
    --java $gen --min-sdk-version 28 --target-sdk-version 30 -o $unsignedApk
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "[2/6] javac HIDL compile stubs..."
$stubDir = Join-Path $root 'stubs'
$stubFiles = @(Get-ChildItem -Path $stubDir -Filter '*.java' -Recurse | Where-Object { $_.Name -match 'Hw|IHw' } | Select-Object -ExpandProperty FullName)
javac --release 8 -Xlint:-options -cp $androidJar -d $stubClasses $stubFiles
if ($LASTEXITCODE -ne 0) { throw "javac stubs failed" }

Write-Host "[3/6] javac app sources..."
$srcFiles = @(Get-ChildItem -Path (Join-Path $root 'src') -Filter '*.java' -Recurse | Select-Object -ExpandProperty FullName)
$genFiles = @(Get-ChildItem -Path $gen -Filter '*.java' -Recurse | Select-Object -ExpandProperty FullName)
javac --release 8 -Xlint:-options -cp "$androidJar;$stubClasses" -d $classes ($srcFiles + $genFiles)
if ($LASTEXITCODE -ne 0) { throw "javac src failed" }

Write-Host "[4/6] D8 dexing..."
$classFiles = @(Get-ChildItem -Path $classes -Filter '*.class' -Recurse | Select-Object -ExpandProperty FullName)
java -cp $d8Jar com.android.tools.r8.D8 --min-api 28 --lib $androidJar --output $dexOut $classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "[5/6] Pack classes.dex + zipalign..."
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($unsignedApk, [System.IO.Compression.ZipArchiveMode]::Update)
try {
    $existing = $zip.GetEntry('classes.dex')
    if ($existing) { $existing.Delete() }
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, (Join-Path $dexOut 'classes.dex'), 'classes.dex', [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
} finally {
    $zip.Dispose()
}

$alignedApk = Join-Path $build 'aligned.apk'
& $zipalign -f -p 4 $unsignedApk $alignedApk
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "[6/6] Sign APK (v2+v3)..."
$ks = Join-Path $tools 'g733_debug.jks'
if (-not (Test-Path $ks)) {
    keytool -genkeypair -v -keystore $ks -storepass g733dash -keypass g733dash -alias g733dash `
        -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=G733Dash, OU=DIY, O=Local, C=CN" | Out-Null
}
$finalApk = Join-Path $dist 'g733-dash-v1.apk'
java -jar $apksignerJar sign --ks $ks --ks-pass pass:g733dash --key-pass pass:g733dash --ks-key-alias g733dash --out $finalApk $alignedApk
if ($LASTEXITCODE -ne 0) { throw "apksigner sign failed" }

java -jar $apksignerJar verify --print-certs $finalApk
if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed" }

$hash = (Get-FileHash -Algorithm SHA256 -Path $finalApk).Hash.ToLower()
$len = (Get-Item $finalApk).Length
Write-Host ""
Write-Host "BUILD SUCCESS: $finalApk ($len bytes, sha256=$hash)"
