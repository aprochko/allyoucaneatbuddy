#!/usr/bin/env bash
# The release on the ps:ci panel (aprochko/psbuild, project «nyam», pipeline «Выпуск»): runs by itself on every commit
# of main, after the panel's server and web suites passed on it, so the build does not run the tests again.
# In the runner image: JDK 25 beside the default 21, Node, the Android SDK in $ANDROID_HOME (/cache/android, shared with
# ps:link), the owner's key in PSDISK_KEY (the APK is signed with it) and push rights to dist (git: true).
#   scripts/ci/release.sh <commit>
set -euo pipefail
cd "$(dirname "$0")/../.."
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
# Without the SDK or the key the build would have no APK, and /nyam.apk would vanish from the site: not released.
[ -n "${PSDISK_KEY:-}" ] || { echo "no PSDISK_KEY: the APK cannot be signed" >&2; exit 1; }
[ -d "${ANDROID_HOME:-/nonexistent}" ] || { echo "no Android SDK (ANDROID_HOME)" >&2; exit 1; }
# The panel checks the commit out detached: publish-dist.sh compares it with origin/main.
git fetch -q origin main
out="$(scripts/publish-dist.sh --skip-tests "${1:-origin/main}" 2>&1 | tee "$CI_ARTIFACTS/release.log" | tail -1)" || true
echo "$out"
printf '%s\n' "$out" > "$CI_ARTIFACTS/summary.txt"
grep -q '^published ' <<<"$out"
