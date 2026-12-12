#!/usr/bin/env bash
# Pull-based deploy (cron every 2 minutes, from the checkout's root). Two things can be new:
#   - a commit on main (compose file, nginx template, scripts): reset to it, `docker compose up -d`;
#   - the app: scripts/publish-dist.sh publishes the build as the single commit of the branch "dist" (server/app, the
#     unpacked boot jar, + version.txt + SHA256SUMS). After the checksums match, the image is built here from it
#     (deploy/Dockerfile.app: only a COPY onto the JRE, as in moneyflow and babydetails).
# Without downtime (as moneyflow's blue/green): a new app container (new image or new settings) starts next to the
# running one; once it answers GET /actuator/health/readiness with UP (within 120 s), nginx is pointed at it
# (deploy/data/upstream/app.conf, a graceful reload: requests under way finish) and only then the old one stops. A new image that does not is removed, the old container
# keeps serving, and the version is remembered in deploy/data/.image-bad and not tried again.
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

# ready <container>: up to 120 s for the readiness probe; a container that exited or restarted failed at startup.
ready() {
  for _ in $(seq 1 60); do
    [ "$(docker inspect -f '{{.State.Running}} {{.RestartCount}}' "$1" 2>/dev/null)" = "true 0" ] || return 1
    docker exec "$1" wget -qO- http://127.0.0.1:8080/actuator/health/readiness 2>/dev/null | grep -q UP && return 0
    sleep 2
  done
  return 1
}

UPSTREAM="$DATA/upstream/app.conf"
# point_nginx <container id>…: nginx sends requests to these app containers (by name), after a graceful reload.
point_nginx() {
  local c lines=""
  for c in "$@"; do lines+="server $(docker inspect -f '{{.Name}}' "$c" | tr -d /):8080;"$'\n'; done
  upstream_writable
  printf '%s' "$lines" > "$UPSTREAM.new" && mv -f "$UPSTREAM.new" "$UPSTREAM"
  compose exec -T nginx nginx -s reload 2>/dev/null || true
}

# The folder is ours: docker creates a missing bind-mount source as root, and the nginx entrypoint may write the
# fallback file as root. Taken back with a throwaway container (the deploy user is in the docker group).
upstream_writable() {
  mkdir -p "$DATA/upstream" 2>/dev/null || true
  if [ -w "$DATA/upstream" ] && { [ ! -e "$UPSTREAM" ] || [ -w "$UPSTREAM" ]; }; then return 0; fi
  docker run --rm -v "$(readlink -f "$DATA/upstream"):/u" nginx:1.27-alpine chown -R "$(id -u):$(id -g)" /u
  log "upstream folder: ownership taken back"
}

# nginx does not start with a name that does not resolve: before the first deploy, or after `compose down` removed
# the containers it names, the file names the service instead (any app container).
upstream_usable() {
  local n ok=1
  upstream_writable
  [ -s "$UPSTREAM" ] || ok=0
  for n in $(sed -n 's/^server \([^:]*\):.*/\1/p' "$UPSTREAM" 2>/dev/null); do
    [ "$n" = app ] || docker inspect "$n" >/dev/null 2>&1 || ok=0
  done
  # replaced in one step, never removed: nginx may restart at any moment
  [ "$ok" = 1 ] || { echo "server app:8080;" > "$UPSTREAM.new" && mv -f "$UPSTREAM.new" "$UPSTREAM"; }
}

# rollout: the app on the current image and settings, without a moment when nothing answers.
rollout() {
  local running new
  upstream_usable
  compose up -d --no-recreate db nginx backup
  running="$(compose ps -q app)"
  if [ -z "$running" ] || ! ready "$(head -1 <<<"$running")"; then
    # nothing that serves (first start, or it is broken anyway): start it the plain way
    compose up -d app
    new="$(compose ps -q app | head -1)"
    ready "$new" && point_nginx "$new"; return
  fi
  compose up -d --no-deps --no-recreate --scale "app=$(( $(wc -w <<<"$running") + 1 ))" app
  new="$(comm -13 <(sort <<<"$running") <(compose ps -q app | sort))"
  if [ "$(wc -w <<<"$new")" -ne 1 ] || ! ready "$new"; then
    log "the new app container is not ready, the running one stays"
    for c in $new; do docker logs --tail 30 "$c" 2>&1 | sed 's/^/    /'; docker rm -f "$c" >/dev/null; done
    return 1
  fi
  point_nginx "$new"
  sleep 2 # the reload has new workers; the old ones finish their requests to the old container
  docker stop -t 40 $running >/dev/null && docker rm $running >/dev/null
  log "app switched to the new container"
}

# app_outdated: a running app container was made from other settings than the compose file has now.
app_outdated() {
  local want c
  want="$(compose config --hash app | awk '{print $2}')"
  for c in $(compose ps -q app); do
    [ "$(docker inspect -f '{{index .Config.Labels "com.docker.compose.config-hash"}}' "$c")" = "$want" ] || return 0
  done
  return 1
}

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
    if rollout; then
      echo "$version" > "$STATE"; log "image $version is up"
    else
      echo "$version" >> "$BAD"; log "image $version is not healthy: staying on the previous one"
      if docker image inspect nyam:previous >/dev/null 2>&1; then docker tag nyam:previous nyam:server; fi
    fi
  fi
fi

# nginx must point at the app containers that run (after a restart of the server, a manual `up`…)
upstream_usable
names="$(compose ps --format '{{.Name}}' app 2>/dev/null | sort)"
if [ -n "$names" ] && [ "$names" != "$(sed -n 's/^server \([^:]*\):.*/\1/p' "$UPSTREAM" 2>/dev/null | sort)" ]; then
  point_nginx $(compose ps -q app); log "nginx pointed at $(echo $names)"
fi

if [ "${changed:-0}" = 1 ]; then
  # new settings for the app: switched without downtime too; the rest as compose wants it
  if app_outdated; then rollout || log "the app with the new settings is not ready: the old one keeps running"; fi
  compose up -d --remove-orphans
  # a changed nginx template (compose does not see it): rendered again and reloaded, open connections stay
  compose exec -T nginx sh -c '/docker-entrypoint.d/20-envsubst-on-templates.sh >/dev/null && nginx -t -q && nginx -s reload' \
    || log "nginx: the new configuration is broken, the old one stays in memory"
fi
