#!/bin/sh
# Copy the web app into the APK's assets. Run before building.
set -e
here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/.." && pwd)
www="$here/app/src/main/assets/www"

rm -rf "$www"
mkdir -p "$www/js"

cp "$root/index.html" "$root/styles.css" "$root/manifest.json" "$root/logo.png" "$www/"
cp "$root"/icon-*.png "$www/" 2>/dev/null || true
cp "$root"/js/*.js "$www/js/"

echo "web app copied into $www"
