$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$tools="$env:ANDROID_HOME/build-tools/36.0.0"
$jar="$env:ANDROID_HOME/platforms/android-30/android.jar"
$env:Path="$env:JAVA_HOME\bin;$tools;$env:Path"
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
$version=([xml](Get-Content -Raw AndroidManifest.xml)).manifest.versionName
if($version -notmatch '^[0-9][0-9A-Za-z._+-]*$'){throw 'Invalid android:versionName'}
$base="OrbitTV-$version"
New-Item -ItemType Directory -Force build/classes | Out-Null
$qr='mobile-app/libs/core-3.5.4.jar'
$src=@((Get-ChildItem src -Filter *.java).FullName) + 'mobile-app/src/Wire.java' + 'mobile-app/src/Invite.java' + 'mobile-app/src/PairStore.java' + 'mobile-app/src/Discovery.java' + 'mobile-app/src/SpeechInput.java' + 'mobile-app/src/VoiceProfile.java' + 'mobile-app/src/VoiceApi.java' + 'mobile-app/src/VoiceSetup.java'
javac -encoding UTF-8 --release 8 -classpath "$jar;$qr" -d build/classes $src
$a=(Get-ChildItem build/classes -Recurse -Filter *.class).FullName
java -cp "$tools/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $jar --output build $a $qr
aapt package -f -M AndroidManifest.xml -S res -A asset -A mobile-app/notices -I $jar -F "build/$base.ap_"
Push-Location build
try {
    aapt add "$base.ap_" classes.dex
    zipalign -f 4 "$base.ap_" "$base-unsigned.apk"
} finally { Pop-Location }
Write-Output "build/$base-unsigned.apk (unsigned)"
if($env:ORBIT_KEY){
 java -jar "$tools/lib/apksigner.jar" sign --ks $env:ORBIT_KEY --ks-pass env:ORBIT_PASS --out "build/$base.apk" "build/$base-unsigned.apk"
 java -jar "$tools/lib/apksigner.jar" verify "build/$base.apk"
 Write-Output "build/$base.apk (signed)"
}
