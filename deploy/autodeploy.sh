#!/usr/bin/env bash
# Pull-based deploy (cron every 2 minutes, from the checkout's root). Two things can be new:
#   - a commit on main (compose file, nginx template, scripts): reset to it, `docker compose up -d`;
#   - the app: scripts/publish-dist.sh publishes the build as the single commit of the branch "dist" (server/app, the
#     unpacked boot jar, + version.txt + SHA256SUMS). After the checksums match, the image is built here from it
#     (deploy/Dockerfile.app: only a COPY onto the JRE, as in moneyflow and babydetails).
# A new image must answer GET /actuator/health/readiness within 90 s; otherwise the previous image (nyam:previous) is
# started again and the bad version is remembered in deploy/data/.image-bad and not tried again.
# Migrations only add (as in pslink), so the previous image still works after a rollback.
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")/.."
DATA=deploy/data
# One run at a time, cron or by hand (as in pslink): a second one waits for the first.
if [ -z "${NYAM_DEPLOY_LOCKED:-}" ]; then
  mkdir -p "$DATA"
  export NYAM_DEPLOY_LOCKED=1
  exec flock -w 900 "$DATA/.autodeploy.lock" bash "$(readlink -f "$0")" "$@"
fi
DIST="$DATA/dist"
STATE="$DATA/.image-version"
BAD="$DATA/.image-bad"
mkdir -p "$DATA"
compose() { (cd deploy && docker compose "$@"); }
log() { echo "$(date -Is) $*"; }

# 1. The branch: deploy files.
git fetch -q origin main
if [ "$(git rev-parse HEAD)" != "$(git rev-parse origin/main)" ]; then
  git reset -q --hard origin/main
  log "main at $(git rev-parse --short HEAD)"
  changed=1
fi

# 2. The image from dist.
remote="$(git ls-remote origin refs/heads/dist | cut -f1)"
if [ -n "$remote" ]; then
  if [ ! -d "$DIST/.git" ]; then
    git clone -q --depth 1 --branch dist "$(git remote get-url origin)" "$DIST"
  elif [ "$(git -C "$DIST" rev-parse HEAD)" != "$remote" ]; then
    git -C "$DIST" fetch -q --depth 1 origin dist && git -C "$DIST" reset -q --hard FETCH_HEAD
    git -C "$DIST" reflog expire --expire=now --all && git -C "$DIST" gc -q --prune=now
  fi
  version="$(head -1 "$DIST/server/version.txt")"
  if [ "$version" != "$(cat "$STATE" 2>/dev/null)" ] && ! grep -qx "$version" "$BAD" 2>/dev/null; then
    if ! (cd "$DIST/server" && sha256sum -c --quiet --strict SHA256SUMS); then
      log "dist $version: checksums do not match, not installed"; exit 1
    fi
    log "building image $version"
    docker image inspect nyam:server >/dev/null 2>&1 && docker tag nyam:server nyam:previous
    docker build -q -t nyam:server -f deploy/Dockerfile.app "$DIST/server" >/dev/null
    compose up -d
    ok=0
    for _ in $(seq 1 45); do
      if compose exec -T nginx wget -qO- http://app:8080/actuator/health/readiness 2>/dev/null | grep -q UP; then ok=1; break; fi
      sleep 2
    done
    if [ "$ok" = 1 ]; then
      echo "$version" > "$STATE"; log "image $version is up"
    else
      echo "$version" >> "$BAD"; log "image $version is not healthy: rolling back"
      if docker image inspect nyam:previous >/dev/null 2>&1; then docker tag nyam:previous nyam:server; compose up -d; fi
    fi
    changed=0
  fi
fi

if [ "${changed:-0}" = 1 ]; then compose up -d --remove-orphans; fi
