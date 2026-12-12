#!/usr/bin/env bash
# Builds the app from a commit of main (default: origin/main) and publishes it as the single commit of the branch
# "dist", which the server's deploy/autodeploy.sh picks up within 2 minutes. As in moneyflow and babydetails, dist
# holds the build, not a docker image: the server puts it on a JRE itself (deploy/Dockerfile.app).
#   server/app/            the boot jar unpacked (java -Djarmode=tools extract): nyam.jar + lib/*.jar, web inside
#   server/version.txt     line 1: version (0.1.<commits up to the commit>), line 2: the commit
#   server/SHA256SUMS      sha256 of every file under app/ (sha256sum -c), checked by autodeploy before the build
# Needs JDK 25 (JAVA_HOME), Node 24 and push rights; with the Android SDK (android/local.properties or ANDROID_HOME)
# and the owner's key in PSDISK_KEY the Android app is built and signed too and served as /nyam.apk.
#   scripts/publish-dist.sh [--skip-tests] [--no-push] [commit]
set -euo pipefail
tests=1 push=1
while [[ "${1:-}" == --* ]]; do
  case "$1" in
    --skip-tests) tests=0 ;;
    --no-push) push=0 ;;
    *) echo "unknown option $1" >&2; exit 2 ;;
  esac
  shift
done
repo="$(git -C "$(dirname "$0")/.." rev-parse --show-toplevel)"
cd "$repo"
git fetch -q origin main
commit="$(git rev-parse --verify "${1:-origin/main}^{commit}")"
version="0.1.$(git rev-list --count "$commit")"
work="$(mktemp -d)"
trap 'git worktree remove --force "$work/src" >/dev/null 2>&1 || true; rm -rf "$work"' EXIT

git worktree add -q --detach "$work/src" "$commit"
# The Android app goes into the web app as /nyam.apk (with /nyam-apk.json), when this machine has the Android SDK
# and the owner's key (PSDISK_KEY, scripts/android-signing.sh) to open the app's signing key. Without the key no APK:
# one signed otherwise would not install over the published app.
apk_dir=""
if [ -n "${PSDISK_KEY:-}" ] && { [ -f "$repo/android/local.properties" ] || [ -n "${ANDROID_HOME:-}" ]; }; then
  source "$repo/scripts/android-signing.sh"
  apk_dir="$(mktemp -d)"
  trap 'rm -rf "$apk_dir"; git worktree remove --force "$work/src" >/dev/null 2>&1 || true; rm -rf "$work"' EXIT
  apk_keystore "$apk_dir"
fi
# No build step below needs the owner's key: out of the environment of everything started from here on.
unset PSDISK_KEY PSDISK_KEY_PASSPHRASE
if [ -n "$apk_dir" ]; then
  [ -f "$repo/android/local.properties" ] && cp "$repo/android/local.properties" "$work/src/android/"
  (cd "$work/src/android" && NYAM_APK_KEYSTORE="$NYAM_APK_KEYSTORE" NYAM_APK_PASSWORD="$NYAM_APK_PASSWORD" \
    ./gradlew -q --no-daemon :app:assembleRelease -Pnyam.version="$version" \
    -Pnyam.versionCode="$(git rev-list --count "$commit")" 2>&1 | grep -v "^w:" || true)
  rm -rf "$apk_dir"
  unset NYAM_APK_PASSWORD
  apk="$work/src/android/app/build/outputs/apk/release/app-release.apk"
  [ -f "$apk" ] || { echo "Android build failed" >&2; exit 1; }
  cp "$apk" "$work/src/web/public/nyam.apk"
  printf '{"version":"%s","versionCode":%s,"bytes":%s}\n' "$version" "$(git rev-list --count "$commit")" \
    "$(stat -c %s "$apk")" > "$work/src/web/public/nyam-apk.json"
else
  echo "no Android SDK or no PSDISK_KEY here: this build has no APK" >&2
fi
(cd "$work/src/web" && npm ci --no-audit --no-fund -s && npm run -s build >/dev/null)
(cd "$work/src/server" && ./gradlew -q --no-daemon bootJar -PwithWeb -x webBuild -Pnyam.version="$version" \
  $([ "$tests" = 1 ] && echo test))
out="$work/dist/server"
mkdir -p "$out"
java -Djarmode=tools -jar "$work/src/server/build/libs/nyam-server-$version.jar" extract --destination "$out/app" >/dev/null
mv "$out/app/nyam-server-$version.jar" "$out/app/nyam.jar"
big="$(find "$out" -type f -size +95M)"
[ -z "$big" ] || { echo "over 95 MB (GitHub takes at most 100 MB per file): $big" >&2; exit 1; }
(cd "$out" && find app -type f | LC_ALL=C sort | xargs sha256sum > SHA256SUMS)
printf '%s\n%s\n' "$version" "$(git rev-parse --short=12 "$commit")" > "$out/version.txt"

cd "$work/dist"
git init -q -b dist
git add -A
git -c user.name="nyam dist" -c user.email="dist@nyam.psapps.eu" commit -q -m "nyam $version ($(git -C "$repo" rev-parse --short "$commit"))"
size="$(du -sm server | cut -f1)"
if [ "$push" = 1 ]; then
  git push -q -f "$(git -C "$repo" remote get-url origin)" dist:dist
  echo "published $version (${size} MB)"
else
  echo "built $version (${size} MB) in $work/dist, not pushed"; trap - EXIT
fi
