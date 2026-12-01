#!/bin/bash
# Publishes a release on GitHub (adyachenko/ipk-theme), where installed copies find it (Updater, UpdateManifest).
#   tools/release.sh --notes "text" [--dry-run]
# Checks: gh is logged in; the tree is clean and HEAD = origin/main; there is no tag v<versionName> here, on
# origin or among the releases; versionCode is above the one in the published latest.json. Then ./test.sh,
# ./build.sh (release key) and build/release/{ipktheme-<versionName>.apk,latest.json}. Without --dry-run: the
# annotated tag v<versionName> goes to origin, the release with both files is created as the latest one, and
# latest.json and the APK are read back from GitHub and compared with the built ones.
#   --notes TEXT   what is new, plain text, lines split by real newlines (--notes $'one\ntwo');
#                  goes into latest.json ("Что нового" in the app), the tag message and the release
#   --dry-run      everything except the tag and the release; tree and origin mismatches are warnings
# versionCode and versionName come from AndroidManifest.xml.
#
# latest.json, format 1: {"format": 1, "versionCode": N, "versionName": "X.Y.Z",
#   "url": "https://github.com/adyachenko/ipk-theme/releases/download/vX.Y.Z/ipktheme-X.Y.Z.apk",
#   "size": bytes, "sha256": "64 lower-case hex digits", "notes": "text"}
set -euo pipefail
cd "$(dirname "$0")/.."

REPO=adyachenko/ipk-theme
DOWNLOAD="https://github.com/$REPO/releases/download"
LATEST="https://github.com/$REPO/releases/latest/download/latest.json"

NOTES=
DRY=
while [ $# -gt 0 ]; do
    case "$1" in
        --notes) [ $# -ge 2 ] || { echo "--notes needs a text" >&2; exit 2; }; NOTES="$2"; shift ;;
        --dry-run) DRY=1 ;;
        -h|--help) sed -n '2,17p' "$0"; exit 0 ;;
        *) echo "unknown option: $1" >&2; exit 2 ;;
    esac
    shift
done
[ -n "$(printf '%s' "$NOTES" | tr -d '[:space:]')" ] || {
    echo "usage: tools/release.sh --notes \"text\" [--dry-run]" >&2
    exit 2
}

die() { echo "release: $*" >&2; exit 1; }
soft() { if [ -n "$DRY" ]; then echo "release: warning: $*" >&2; else die "$*"; fi; }
step() { printf '\n== %s\n' "$*"; }

for tool in git gh curl python3 shasum; do
    command -v "$tool" > /dev/null || die "$tool is missing"
done
gh auth status > /dev/null 2>&1 || die "gh is not logged in: gh auth login"

read -r CODE VER < <(python3 -I -c '
import sys, xml.etree.ElementTree as ET
a = "{http://schemas.android.com/apk/res/android}"
r = ET.parse(sys.argv[1]).getroot()
print(r.get(a + "versionCode", ""), r.get(a + "versionName", ""))
' AndroidManifest.xml)
[[ "$CODE" =~ ^[1-9][0-9]*$ ]] || die "versionCode '$CODE' in AndroidManifest.xml is not a positive number"
[[ "$VER" =~ ^[0-9]+(\.[0-9]+)*$ ]] || die "versionName '$VER' in AndroidManifest.xml is not like 1.4.0"
TAG="v$VER"
step "release $VER (versionCode $CODE)${DRY:+, dry run}"

step "checks"
[ -z "$(git status --porcelain)" ] || soft "the tree has uncommitted changes"
git fetch -q origin main
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || soft "HEAD is not origin/main: push or pull first"
git rev-parse -q --verify "refs/tags/$TAG" > /dev/null && die "tag $TAG exists here"
[ -z "$(git ls-remote --tags origin "refs/tags/$TAG")" ] || die "tag $TAG exists on origin"
gh release view "$TAG" --repo "$REPO" > /dev/null 2>&1 && die "release $TAG exists"
PUBLISHED=$(curl -fsSL -m 20 "$LATEST" 2>/dev/null \
    | python3 -I -c 'import json, sys; print(json.load(sys.stdin)["versionCode"])' 2>/dev/null || echo 0)
echo "published versionCode: $PUBLISHED"
[ "$CODE" -gt "$PUBLISHED" ] || die "versionCode $CODE is not above the published $PUBLISHED"

step "tests"
./test.sh

step "build"
./build.sh
OUT=build/release
mkdir -p "$OUT"
APK="$OUT/ipktheme-$VER.apk"
cp build/ipktheme.apk "$APK"
SHA=$(shasum -a 256 "$APK" | cut -d' ' -f1)
SIZE=$(wc -c < "$APK" | tr -d ' ')
NOTES="$NOTES" python3 -I -c '
import json, os, sys
code, ver, url, size, sha, out = sys.argv[1:]
m = {"format": 1, "versionCode": int(code), "versionName": ver, "url": url, "size": int(size), "sha256": sha,
     "notes": os.environ["NOTES"].strip()}
with open(out, "w", encoding="utf-8") as f:
    json.dump(m, f, ensure_ascii=False, indent=2)
    f.write("\n")
' "$CODE" "$VER" "$DOWNLOAD/$TAG/ipktheme-$VER.apk" "$SIZE" "$SHA" "$OUT/latest.json"
cat "$OUT/latest.json"

if [ -n "$DRY" ]; then
    step "dry run: no tag, no release"
    exit 0
fi

step "tag and release"
git tag -a "$TAG" -m "Приборка $VER" -m "$NOTES"
git push -q origin "$TAG"
gh release create "$TAG" --repo "$REPO" --title "Приборка $VER" --notes "$NOTES" --latest \
    "$APK" "$OUT/latest.json"

step "read back"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
for i in 1 2 3 4 5 6; do
    curl -fsSL -m 30 -o "$TMP/latest.json" "$LATEST" && cmp -s "$TMP/latest.json" "$OUT/latest.json" && break
    sleep 5
done
cmp -s "$TMP/latest.json" "$OUT/latest.json" || die "latest.json on GitHub differs from $OUT/latest.json"
curl -fsSL -m 60 -o "$TMP/app.apk" "$DOWNLOAD/$TAG/ipktheme-$VER.apk"
[ "$(shasum -a 256 "$TMP/app.apk" | cut -d' ' -f1)" = "$SHA" ] || die "the APK on GitHub differs from $APK"
echo "published: https://github.com/$REPO/releases/tag/$TAG"
