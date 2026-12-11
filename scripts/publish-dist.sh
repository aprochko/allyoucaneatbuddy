#!/usr/bin/env bash
# Builds the server image from a commit of main (default: origin/main) and publishes it as the single commit of the
# branch "dist", which the server's deploy/autodeploy.sh picks up within 2 minutes. Needs docker and push rights.
#   scripts/publish-dist.sh [commit]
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
docker build -q -t nyam:server --build-arg NYAM_VERSION="$version" "$work/src" >/dev/null
mkdir -p "$work/dist/server"
docker save nyam:server | gzip -9 > "$work/dist/server/nyam-image.tar.gz"
size=$(stat -c %s "$work/dist/server/nyam-image.tar.gz")
(( size < 95 * 1024 * 1024 )) || { echo "image is $((size / 1048576)) MB: GitHub takes at most 100 MB per file" >&2; exit 1; }
printf '%s\n%s\n' "$version" "$(git rev-parse --short=12 "$commit")" > "$work/dist/server/version.txt"

cd "$work/dist"
git init -q -b dist
git add -A
git -c user.name="nyam dist" -c user.email="dist@nyam.psapps.eu" commit -q -m "nyam $version ($(git -C "$repo" rev-parse --short "$commit"))"
git push -q -f "$(git -C "$repo" remote get-url origin)" dist:dist
echo "published $version ($((size / 1048576)) MB)"
