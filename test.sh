#!/bin/bash
# Runs test/…/Checks.java on the JVM: the calendar and the update manifest, the logic that needs no device.
# android.jar is on the class path only so that the classes resolve; nothing of Android runs.
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
JAR="$SDK/platforms/android-35/android.jar"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17}"
export PATH="$JAVA_HOME/bin:$PATH"
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT

javac -Xlint:all,-options -Werror -source 8 -target 8 -cp "$JAR" -encoding UTF-8 -d "$OUT" \
    src/io/github/adyachenko/ipktheme/{Holidays,Cluster,Root,VProp,UpdateManifest}.java \
    test/io/github/adyachenko/ipktheme/Checks.java
java -cp "$OUT:$JAR" io.github.adyachenko.ipktheme.Checks
