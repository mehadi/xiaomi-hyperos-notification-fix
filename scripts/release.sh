#!/bin/bash
# Builds Thaw-<version>.apk and publishes it as a GitHub release.
# First: set the version in version.properties, add it to CHANGELOG.md, commit and push.
set -euo pipefail
cd "$(dirname "$0")/.."

VERSION="$(sed -n 's/^versionName=//p' version.properties)"
TAG="v$VERSION"
APK="Thaw-$VERSION.apk"
NOTES="$(awk -v h="## $VERSION" '$0 == h {on=1; next} /^## / {on=0} on' CHANGELOG.md)"

fail() { echo "$1"; exit 1; }
[ -n "$NOTES" ] || fail "CHANGELOG.md has no section for $VERSION"
[ -z "$(git status --porcelain)" ] || fail "Commit your changes first"
git fetch -q origin --tags
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || fail "HEAD isn't the same as origin/main. Push first"
[ -z "$(git ls-remote --tags origin "refs/tags/$TAG")" ] || fail "$TAG already exists. Raise the version in version.properties"
# Updates only install over an APK signed with the same key, so never make a new one here.
[ -f debug.keystore ] || fail "debug.keystore is missing. Restore your backup of the signing key"

scripts/build.sh

ARGS=(--title "Thaw $VERSION" --notes "$NOTES" --target "$(git rev-parse HEAD)")
case "$VERSION" in *-*) ARGS+=(--prerelease) ;; esac
gh release create "$TAG" "$APK" "${ARGS[@]}"
