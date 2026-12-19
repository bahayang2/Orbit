#requires -Version 7.3
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
$sdk=$env:ANDROID_HOME ?? $env:ANDROID_SDK_ROOT
$tools="$sdk/build-tools/36.0.0"
$jar="$sdk/platforms/android-30/android.jar"
if($env:JAVA_HOME){$env:Path="$env:JAVA_HOME\bin;$env:Path"}
$out="$PSScriptRoot/build"
$tmp=New-Item -ItemType Directory -Force "$out/work.$([guid]::NewGuid())"
try {
    $src=(Get-ChildItem "$PSScriptRoot/src" -Filter *.java).FullName
    $qr="$PSScriptRoot/libs/core-3.5.4.jar"
    javac -encoding UTF-8 --release 8 -classpath "$jar;$qr" -d $tmp.FullName $src
    $classes=(Get-ChildItem $tmp.FullName -Recurse -Filter *.class).FullName
    java -cp "$tools/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $jar --output $tmp.FullName $classes $qr
    & "$tools/aapt.exe" package -f -M "$PSScriptRoot/AndroidManifest.xml" -S "$PSScriptRoot/res" -A "$PSScriptRoot/notices" -I $jar -F "$tmp/unsigned.apk"
    Push-Location $tmp.FullName
    try { & "$tools/aapt.exe" add unsigned.apk classes.dex }
    finally { Pop-Location }
    & "$tools/zipalign.exe" -f 4 "$tmp/unsigned.apk" "$out/aligned.apk"
    Write-Output "$out/aligned.apk (unsigned)"
    if($env:ORBIT_KEY){
        java -jar "$tools/lib/apksigner.jar" sign --ks $env:ORBIT_KEY --ks-pass env:ORBIT_PASS --out "$out/OrbitPhone.apk" "$out/aligned.apk"
        java -jar "$tools/lib/apksigner.jar" verify "$out/OrbitPhone.apk"
        Write-Output "$out/OrbitPhone.apk (signed)"
    }
} finally { Remove-Item -LiteralPath $tmp.FullName -Force -Recurse }
