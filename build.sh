#!/bin/bash
# Builds io.github.adyachenko.ipktheme without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
#   ./build.sh
# The release key: IPK_KEYSTORE (default ~/.config/ipk-theme/release.keystore, alias ipktheme), its password
# from IPK_KEYSTORE_PASS or the macOS keychain item ipk-theme-release-keystore (copy in Vaultwarden,
# "ipk-theme: ключ подписи"); the signed APK must carry the certificate RELEASE_CERT.
# versionCode and versionName come from AndroidManifest.xml.
# Output: build/ipktheme.apk (build/ is recreated).
set -euo pipefail
cd "$(dirname "$0")"

# SHA-256 of the release signing certificate, as apksigner verify --print-certs shows it.
RELEASE_CERT=637a10e8748527144843d0f4b27245a8beab0514c7b7741c79f07add70d12e05
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BT="$SDK/build-tools/35.0.0"
JAR="$SDK/platforms/android-35/android.jar"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17}"
export PATH="$JAVA_HOME/bin:$PATH"
OUT=build

rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/res"

"$BT/aapt2" compile --dir res -o "$OUT/res/res.zip"
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml "$OUT/res/res.zip" \
    --min-sdk-version 28 --target-sdk-version 28 -o "$OUT/base.apk"
javac -Xlint:all,-options -Werror -source 8 -target 8 -bootclasspath "$JAR:$BT/core-lambda-stubs.jar" \
    -encoding UTF-8 -d "$OUT/classes" $(find src -name '*.java')
"$BT/d8" --min-api 28 --lib "$JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')

cp "$OUT/base.apk" "$OUT/unsigned.apk"
zip -qj "$OUT/unsigned.apk" "$OUT/dex/classes.dex"
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

KS="${IPK_KEYSTORE:-$HOME/.config/ipk-theme/release.keystore}"
if [ ! -f "$KS" ]; then
    echo "release keystore $KS is missing (IPK_KEYSTORE)" >&2
    exit 1
fi
if [ -z "${IPK_KEYSTORE_PASS:-}" ]; then
    IPK_KEYSTORE_PASS=$(security find-generic-password -s ipk-theme-release-keystore -a ipktheme -w 2>/dev/null) || {
        echo "no IPK_KEYSTORE_PASS and no keychain item ipk-theme-release-keystore" >&2
        exit 1
    }
fi
export IPK_KEYSTORE_PASS
"$BT/apksigner" sign --ks "$KS" --ks-key-alias ipktheme --ks-pass env:IPK_KEYSTORE_PASS \
    --out "$OUT/ipktheme.apk" "$OUT/aligned.apk"
# An APK signed by another key does not update the installed app: never ship one by mistake.
"$BT/apksigner" verify --print-certs "$OUT/ipktheme.apk" | grep -q "SHA-256 digest: $RELEASE_CERT" || {
    echo "$KS is not the release key (certificate SHA-256 $RELEASE_CERT)" >&2
    rm -f "$OUT/ipktheme.apk"
    exit 1
}
echo "$OUT/ipktheme.apk"
