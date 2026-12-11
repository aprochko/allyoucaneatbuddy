#!/usr/bin/env bash
# Builds the server image from a commit of main (default: origin/main) and publishes it as the single commit of the
# branch "dist", which the server's deploy/autodeploy.sh picks up within 2 minutes. Needs docker and push rights.
# The gzipped image is split into parts of 45 MB (GitHub refuses files over 100 MB and warns over 50 MB).
#   scripts/publish-dist.sh [commit]
# NYAM_PREBUILT=1: publish the local image nyam:server as is (built from that commit some other way).
set -euo pipefail
repo="$(git -C "$(dirname "$0")/.." rev-parse --show-toplevel)"
cd "$repo"
git fetch -q origin main
commit="$(git rev-parse --verify "${1:-origin/main}^{commit}")"
count="$(git rev-list --count "$commit")"
version="0.1.$count"
work="$(mktemp -d)"
trap 'git worktree remove --force "$work/src" >/dev/null 2>&1 || true; rm -rf "$work"' EXIT

git worktree add -q --detach "$work/src" "$commit"
[ "${NYAM_PREBUILT:-}" = 1 ] || docker build -q -t nyam:server --build-arg NYAM_VERSION="$version" "$work/src" >/dev/null
mkdir -p "$work/dist/server"
docker save nyam:server | gzip -9 | split -b 45m -d -a 2 - "$work/dist/server/nyam-image.tar.gz.part-"
size=$(cat "$work/dist/server/"nyam-image.tar.gz.part-* | wc -c)
printf '%s\n%s\n' "$version" "$(git rev-parse --short=12 "$commit")" > "$work/dist/server/version.txt"

cd "$work/dist"
git init -q -b dist
git add -A
git -c user.name="nyam dist" -c user.email="dist@nyam.psapps.eu" commit -q -m "nyam $version ($(git -C "$repo" rev-parse --short "$commit"))"
git push -q -f "$(git -C "$repo" remote get-url origin)" dist:dist
echo "published $version ($((size / 1048576)) MB)"
