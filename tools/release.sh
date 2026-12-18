#!/usr/bin/env bash
# One release, end to end: build the signed APK, publish it next to the older ones, write
# version.json from the APK itself, commit, and push. The update prompt in the app reads
# version.json, so this is the only step that has to be right.
#
# The token never lives in this file or in the repo. It comes from the vault:
#   tools vault fill ...  ->  GITHUB_TOKEN in this shell only
#
# Usage:  GITHUB_TOKEN=... tools/release.sh "1.0.37" "ملاحظات الإصدار بالعربي"
set -euo pipefail

VERSION="${1:?usage: release.sh <versionName> <notes>}"
NOTES="${2:?usage: release.sh <versionName> <notes>}"
REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$REPO_ROOT"

: "${JAVA_HOME:=/home/sandbox/jdk17}"
: "${ANDROID_HOME:=/home/sandbox/android-sdk}"
export JAVA_HOME ANDROID_HOME

BRANCH="$(git rev-parse --abbrev-ref HEAD)"
if [ "$BRANCH" = "main" ]; then
  echo "refusing to release from main: the version bump belongs on the work branch" >&2
  exit 1
fi
if [ -n "$(git status --porcelain)" ]; then
  echo "working tree is not clean; commit or stash before releasing" >&2
  exit 1
fi

# The APK that ships is the signed release build; debug builds never go out.
./gradlew :app:assembleRelease --offline --no-daemon --max-workers=1 \
  -Dorg.gradle.jvmargs="-Xmx900m -XX:MaxMetaspaceSize=280m"

APK="$(ls -t app/build/outputs/apk/release/*.apk | head -1)"
DEST="download/GPrayer-${VERSION}.apk"
cp "$APK" "$DEST"
cp "$APK" download/GPrayer-latest.apk

SHA="$(sha256sum "$DEST" | awk '{print $1}')"
SIZE="$(stat -c %s "$DEST")"
CODE="$(grep -oP 'versionCode\s+\K[0-9]+' app/build.gradle | head -1)"

# version.json is written from the file that was just built, never from what we hoped.
python3 - "$VERSION" "$CODE" "$SHA" "$SIZE" "$NOTES" <<'PY'
import json, sys
version, code, sha, size, notes = sys.argv[1:6]
doc = {
    "versionCode": int(code),
    "versionName": version,
    "downloadUrl": f"https://mohamedtayep.github.io/GPrayer-global-free-prayer-android-app/download/GPrayer-{version}.apk",
    "notes": notes,
    "sha256": sha,
    "size": int(size),
}
with open("version.json", "w", encoding="utf-8") as f:
    json.dump(doc, f, ensure_ascii=False, indent=2)
    f.write("\n")
print(json.dumps(doc, ensure_ascii=False))
PY

git add version.json "$DEST" download/GPrayer-latest.apk
git -c user.name="GPrayer Build" -c user.email="build@gprayer.local" \
  commit -q -m "${VERSION} (vc${CODE}): ${NOTES}"

if [ -z "${GITHUB_TOKEN:-}" ]; then
  echo "built and committed; no GITHUB_TOKEN in the environment, so nothing was pushed" >&2
  exit 0
fi

REMOTE="https://x-access-token:${GITHUB_TOKEN}@github.com/mohamedtayep/GPrayer-global-free-prayer-android-app.git"
# The token goes on the command line of one push and nowhere else.
git push "$REMOTE" "$BRANCH"
echo "pushed ${VERSION} (vc${CODE}) to ${BRANCH}"

# The app reads version.json from main (UpdateChecker), so the update prompt only appears once
# that file is on main. Committing to main is the user's call, never a side effect of a build:
# it happens only when ALLOW_MAIN_PUSH=1 is set for this run.
if [ "${ALLOW_MAIN_PUSH:-0}" != "1" ]; then
  echo "version.json is committed on ${BRANCH} only; the update prompt needs it on main (ALLOW_MAIN_PUSH=1)" >&2
  exit 0
fi

# The one approved write to main: version.json, alone, at release time, fast-forward only.
TMP="$(mktemp -d)"
git fetch --quiet "$REMOTE" main
git worktree add --detach "$TMP/main" FETCH_HEAD >/dev/null
cp version.json "$TMP/main/version.json"
git -C "$TMP/main" -c user.name="GPrayer Build" -c user.email="build@gprayer.local" \
  commit -q -am "version.json: ${VERSION} (vc${CODE})"

# Nothing but version.json may ride along; anything else aborts before the push.
CHANGED="$(git -C "$TMP/main" diff --name-only HEAD~1 HEAD)"
if [ "$CHANGED" != "version.json" ]; then
  echo "refusing to push: main commit touches [$CHANGED], not version.json alone" >&2
  git worktree remove --force "$TMP/main"
  exit 1
fi

# No force: a plain push, so main must fast-forward or the push fails and we look again.
git -C "$TMP/main" push "$REMOTE" HEAD:main
git worktree remove --force "$TMP/main"
echo "main: version.json → vc${CODE}/${VERSION}"
