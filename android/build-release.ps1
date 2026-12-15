param([switch]$Offline)
$ErrorActionPreference='Stop'
Push-Location $PSScriptRoot
try {
    $keys=Join-Path $HOME '.android/fullauto100-signing'
    if (!(Test-Path -LiteralPath $keys)) { New-Item -ItemType Directory -Path $keys | Out-Null }
    $file=Join-Path $keys 'fullauto.p12'
    $secret=Join-Path $keys 'password.dpapi'
    if (!(Test-Path -LiteralPath $secret)) {
        if (Test-Path -LiteralPath $file) { throw 'Signing password missing. Restore it before building.' }
        $bytes=[System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32)
        ConvertTo-SecureString ([Convert]::ToBase64String($bytes)) -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -LiteralPath $secret
    }
    $password=Get-Content -LiteralPath $secret | ConvertTo-SecureString
    $env:FULLAUTO_PASSWORD=[Net.NetworkCredential]::new('', $password).Password
    $env:FULLAUTO_KEYSTORE=$file
    if (!(Test-Path -LiteralPath $file)) {
        & keytool -genkeypair -keystore $file -storetype PKCS12 -storepass:env FULLAUTO_PASSWORD -alias fullauto -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=FullAuto100 Android'
        if ($LASTEXITCODE) { throw 'Key generation failed' }
    }
    $flags=@()
    if ($Offline) { $flags+='--offline' }
    & ./gradlew.bat @flags :app:assembleRelease :app:testDebugUnitTest :app:lintDebug
    if ($LASTEXITCODE) { throw 'Gradle failed' }
    $tools=Join-Path $env:ANDROID_HOME 'build-tools/36.0.0'
    $build='app/build/outputs/apk/release'
    $version=(Get-Content "$build/output-metadata.json" -Raw | ConvertFrom-Json).elements[0].versionName
    $apk="$build/app-release.apk"
    & "$tools/apksigner.bat" verify --verbose --print-certs $apk
    if ($LASTEXITCODE) { throw 'APK signing verification failed' }
    & "$tools/zipalign.exe" -c 4 $apk
    if ($LASTEXITCODE) { throw 'ZIP alignment failed' }
    $zip=[IO.Compression.ZipFile]::OpenRead((Resolve-Path $apk))
    try {
        $entry=$zip.GetEntry('assets/stove-100.js').Open()
        try { $hash=(Get-FileHash -InputStream $entry).Hash } finally { $entry.Dispose() }
        if ($hash -ne (Get-FileHash ../outputs/stove-100.js).Hash) { throw 'Engine mismatch' }
        Write-Host "Engine SHA256 $hash"
    } finally { $zip.Dispose() }
    if (!(Test-Path ../dist/android)) { New-Item -ItemType Directory ../dist/android | Out-Null }
    Copy-Item $apk "../dist/android/FullAuto100-Android-v$version.apk"
} finally {
    Remove-Item Env:FULLAUTO_PASSWORD,Env:FULLAUTO_KEYSTORE -ErrorAction SilentlyContinue
    Pop-Location
}
