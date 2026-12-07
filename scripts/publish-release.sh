#!/usr/bin/env bash
# Builds the release APK for the current commit and publishes it as a GitHub
# Release (tag v<versionName>) with comic-tracker.apk attached.
#
# Doesn't need GitHub Actions: it uses the GitHub REST API through the `gh` CLI,
# so it works when Actions minutes run out. The commit must already be pushed.
#
#   scripts/publish-release.sh
#
# Latest APK, always: https://github.com/<owner>/<repo>/releases/latest/download/comic-tracker.apk
set -euo pipefail
cd "$(dirname "$0")/.."

REPO="${REPO:-$(git remote get-url origin | sed -E 's#^.*github\.com[:/]##; s#\.git$##')}"
SHA="$(git rev-parse HEAD)"

if ! gh api "repos/$REPO/commits/$SHA" --silent 2>/dev/null; then
  echo "Commit $SHA isn't on GitHub yet; push it first." >&2
  exit 1
fi

./gradlew --quiet assembleRelease
APK=app/build/outputs/apk/release/app-release.apk
VERSION="$(grep -o '"versionName": *"[^"]*"' app/build/outputs/apk/release/output-metadata.json | sed -E 's/.*"([^"]*)"$/\1/')"
TAG="v$VERSION"

if gh api "repos/$REPO/releases/tags/$TAG" --silent 2>/dev/null; then
  echo "Release $TAG already exists; nothing to do."
  exit 0
fi

NOTES="Built from $(git log -1 --format='%h: %s')

Install: open comic-tracker.apk on your Android phone (allow \"Install unknown apps\" if asked). It installs over earlier versions and keeps your progress."

RELEASE_ID="$(gh api "repos/$REPO/releases" \
  -f tag_name="$TAG" -f target_commitish="$SHA" -f name="Comic Tracker $VERSION" \
  -f body="$NOTES" -f make_latest=true --jq .id)"

gh api --method POST \
  "https://uploads.github.com/repos/$REPO/releases/$RELEASE_ID/assets?name=comic-tracker.apk" \
  -H "Content-Type: application/vnd.android.package-archive" \
  --input "$APK" --jq .browser_download_url

echo "Published $TAG"
