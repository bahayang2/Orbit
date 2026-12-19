$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$tools="$env:ANDROID_HOME/build-tools/34.0.0"
$jar="$env:ANDROID_HOME/platforms/android-30/android.jar"
if(Test-Path ../android-14/aapt.exe){$tools=(Resolve-Path ../android-14).Path;$jar=(Resolve-Path ../android-11/android.jar).Path}
$env:Path="$env:JAVA_HOME\bin;$tools;$env:Path"
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
New-Item -ItemType Directory -Force build/classes | Out-Null
$src=(Get-ChildItem src -Filter *.java).FullName
javac -encoding UTF-8 --release 8 -classpath $jar -d build/classes $src
$a=(Get-ChildItem build/classes -Recurse -Filter *.class).FullName
java -cp "$tools/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $jar --output build $a
aapt package -f -M AndroidManifest.xml -S res -A asset -I $jar -F build/unsigned.apk
Push-Location build
aapt add unsigned.apk classes.dex
zipalign -f 4 unsigned.apk aligned.apk
Pop-Location
if($env:ORBIT_KEY){
 java -jar "$tools/lib/apksigner.jar" sign --ks $env:ORBIT_KEY --ks-pass env:ORBIT_PASS --out build/OrbitTV.apk build/aligned.apk
 java -jar "$tools/lib/apksigner.jar" verify build/OrbitTV.apk
}
