#!/usr/bin/env bash
set -euo pipefail
root=$(cd -- "$(dirname -- "$0")" && pwd)
out="$root/build"
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}
tools="$sdk/build-tools/36.0.0"
jar="$sdk/platforms/android-30/android.jar"
if [[ -n ${JAVA_HOME:-} ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
if [[ ! -f "$jar" || ! -x "$tools/aapt" ]]; then
    echo 'Set ANDROID_HOME to an SDK containing Android 30 and Build Tools 36.0.0.' >&2
    exit 1
fi
tmp="$out/work"
rm -rf -- "$tmp"
mkdir -p "$tmp"
trap 'rm -rf -- "$tmp"' EXIT
for file in "$out"/OrbitPhone-[0-9]*.apk{,.idsig}; do
    if [[ ${file##*/} =~ ^OrbitPhone-[0-9][0-9A-Za-z._+-]*\.apk(\.idsig)?$ ]]; then
        rm -f -- "$file"
    fi
done
qr="$root/libs/core-3.5.4.jar"
javac -encoding UTF-8 --release 8 -classpath "$jar:$qr" -d "$tmp" "$root"/src/*.java
java -cp "$tools/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$jar" \
    --output "$tmp" "$tmp"/tw/local/orbitphone/*.class "$qr"
"$tools/aapt" package -f -M "$root/AndroidManifest.xml" -S "$root/res" -A "$root/notices" -I "$jar" -F "$tmp/package.ap_"
(cd "$tmp" && "$tools/aapt" add package.ap_ classes.dex)
badging=$("$tools/aapt" dump badging "$tmp/package.ap_")
if [[ ! $badging =~ versionName=\'([0-9][0-9A-Za-z._+-]*)\' ]]; then
    echo 'Invalid android:versionName' >&2
    exit 1
fi
base="$out/OrbitPhone-${BASH_REMATCH[1]}"
"$tools/zipalign" -f 4 "$tmp/package.ap_" "$base-unsigned.apk"
echo "$base-unsigned.apk (unsigned)"
if [[ -n ${ORBIT_KEY:-} ]]; then
    java -jar "$tools/lib/apksigner.jar" sign --ks "$ORBIT_KEY" --ks-pass env:ORBIT_PASS \
        --out "$base.apk" "$base-unsigned.apk"
    java -jar "$tools/lib/apksigner.jar" verify "$base.apk"
    echo "$base.apk (signed)"
fi
