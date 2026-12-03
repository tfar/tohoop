#!/usr/bin/env bash
# Builds the native macOS app (ADR-0033) in the Release configuration and packs it as a DMG
# with an Applications link. Unsigned for now (ADR-0033): users allow it in System Settings.
#
#   scripts/package-macos-app.sh 1.2.3 out/Tohoop-1.2.3.dmg
#
# Needs Xcode 26 and xcodegen.
set -euo pipefail

version="${1:?Usage: package-macos-app.sh <version X.Y.Z> <output.dmg>}"
output="${2:?Usage: package-macos-app.sh <version X.Y.Z> <output.dmg>}"
[[ "$version" =~ ^([0-9]+)\.([0-9]+)\.([0-9]+)$ ]] || { echo "Version must be X.Y.Z" >&2; exit 1; }
# The build number grows with each release, as the Android versionCode (ADR-0006).
build_number=$((BASH_REMATCH[1] * 10000 + BASH_REMATCH[2] * 100 + BASH_REMATCH[3]))

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"
derived="$root/build/macos-release"

# Create the string catalog first, so that Xcode plans its .lproj outputs (project.yml).
./gradlew :shared-apple:generateStringCatalog
xcodegen generate --spec macosApp/project.yml
xcodebuild -project macosApp/Tohoop.xcodeproj -scheme Tohoop -configuration Release \
  -derivedDataPath "$derived" \
  MARKETING_VERSION="$version" CURRENT_PROJECT_VERSION="$build_number" \
  build

app="$derived/Build/Products/Release/Tohoop.app"
for language in en de nds; do
  [ -f "$app/Contents/Resources/$language.lproj/Localizable.strings" ] ||
    { echo "The app has no $language strings" >&2; exit 1; }
done

stage="$(mktemp -d)"
trap 'rm -rf "$stage"' EXIT
cp -R "$derived/Build/Products/Release/Tohoop.app" "$stage/"
ln -s /Applications "$stage/Applications"
mkdir -p "$(dirname "$output")"
rm -f "$output"
diskutil image create from --format UDZO --volumeName "Tohoop" "$stage" "$output"
echo "Wrote $output"
