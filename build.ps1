$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$tools="$env:ANDROID_HOME/build-tools/36.0.0"
$jar="$env:ANDROID_HOME/platforms/android-30/android.jar"
$env:Path="$env:JAVA_HOME\bin;$tools;$env:Path"
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
New-Item -ItemType Directory -Force build/classes | Out-Null
$qr='mobile-app/libs/core-3.5.4.jar'
$src=@((Get-ChildItem src -Filter *.java).FullName) + 'mobile-app/src/Wire.java' + 'mobile-app/src/Invite.java' + 'mobile-app/src/PairStore.java' + 'mobile-app/src/Discovery.java'
javac -encoding UTF-8 --release 8 -classpath "$jar;$qr" -d build/classes $src
$a=(Get-ChildItem build/classes -Recurse -Filter *.class).FullName
java -cp "$tools/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $jar --output build $a $qr
aapt package -f -M AndroidManifest.xml -S res -A asset -A mobile-app/notices -I $jar -F build/unsigned.apk
Push-Location build
aapt add unsigned.apk classes.dex
zipalign -f 4 unsigned.apk aligned.apk
Pop-Location
if($env:ORBIT_KEY){
 java -jar "$tools/lib/apksigner.jar" sign --ks $env:ORBIT_KEY --ks-pass env:ORBIT_PASS --out build/OrbitTV.apk build/aligned.apk
 java -jar "$tools/lib/apksigner.jar" verify build/OrbitTV.apk
}
