#!/usr/bin/env bash
# Builds the release APK for the current commit and publishes it.
#
#   scripts/publish-release.sh            # create a GitHub Release v<version> with comic-tracker.apk
#   scripts/publish-release.sh --commit   # instead, commit the APK to releases/comic-tracker.apk
#
# Neither mode needs GitHub Actions. Release mode uses the GitHub REST API via
# the `gh` CLI (logged in, with permission to create releases), and the commit
# must already be pushed. Commit mode just makes a git commit; push it afterwards.
set -euo pipefail
cd "$(dirname "$0")/.."

./gradlew --quiet assembleRelease
APK=app/build/outputs/apk/release/app-release.apk
VERSION="$(grep -o '"versionName": *"[^"]*"' app/build/outputs/apk/release/output-metadata.json | sed -E 's/.*"([^"]*)"$/\1/')"
TAG="v$VERSION"

if [[ "${1:-}" == "--commit" ]]; then
  mkdir -p releases
  cp "$APK" releases/comic-tracker.apk
  echo "$VERSION" > releases/VERSION
  # The website (docs/, served by GitHub Pages from main) is rebuilt from the same lists.
  python3 site/build.py docs >/dev/null
  git add releases/comic-tracker.apk releases/VERSION docs
  git commit -q -m "Update APK to $VERSION"
  echo "Committed releases/comic-tracker.apk ($VERSION). Push to publish it."
  exit 0
fi

REPO="${REPO:-$(git remote get-url origin | sed -E 's#^.*github\.com[:/]##; s#\.git$##')}"
SHA="$(git rev-parse HEAD)"

if ! gh api "repos/$REPO/commits/$SHA" --silent 2>/dev/null; then
  echo "Commit $SHA isn't on GitHub yet; push it first." >&2
  exit 1
fi

if gh api "repos/$REPO/releases/tags/$TAG" --silent 2>/dev/null; then
  echo "Release $TAG already exists; nothing to do."
  exit 0
fi

NOTES="Built from $(git log -1 --format='%h: %s')

Install: open comic-tracker.apk on your Android phone (allow \"Install unknown apps\" if asked). It installs over earlier versions and keeps your progress."

RELEASE_ID="$(gh api "repos/$REPO/releases" \
  -f tag_name="$TAG" -f target_commitish="$SHA" -f name="Djaunt Comic Tracker $VERSION" \
  -f body="$NOTES" -f make_latest=true --jq .id)"

gh api --method POST \
  "https://uploads.github.com/repos/$REPO/releases/$RELEASE_ID/assets?name=comic-tracker.apk" \
  -H "Content-Type: application/vnd.android.package-archive" \
  --input "$APK" --jq .browser_download_url

echo "Published $TAG"
