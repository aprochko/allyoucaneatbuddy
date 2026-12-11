#!/usr/bin/env bash
# One-time setup on the psapps.eu server, as root. Needs the front door (github.com/aprochko/server) installed:
# the docker network "edge" and a route for nyam.psapps.eu in its nginx/routes.conf (to nyam-tls:443).
#   curl -fsSL https://raw.githubusercontent.com/aprochko/allyoucaneatbuddy/main/deploy/install.sh | sudo bash
set -euo pipefail
REPO=https://github.com/aprochko/allyoucaneatbuddy.git
DIR=/opt/nyam
USER_NAME=deploy
as_deploy() { sudo -u "$USER_NAME" -H "$@"; }
random() { head -c 48 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c "${1:-24}"; }

[ "$(id -u)" = 0 ] || { echo "run as root" >&2; exit 1; }
id "$USER_NAME" >/dev/null 2>&1 || { echo "user $USER_NAME is missing" >&2; exit 1; }
docker network inspect edge >/dev/null 2>&1 || { echo "network edge is missing: install github.com/aprochko/server first" >&2; exit 1; }
docker volume inspect instacards_certbot-www >/dev/null 2>&1 || docker volume create instacards_certbot-www >/dev/null

echo "== Clone"
if [ ! -d "$DIR/.git" ]; then
  git clone --quiet "$REPO" "$DIR"
  chown -R "$USER_NAME:$USER_NAME" "$DIR"
fi

echo "== .env"
ENV="$DIR/deploy/.env"
if [ ! -f "$ENV" ]; then
  admin_password="$(random 16)"
  sed -e "s/^POSTGRES_PASSWORD=.*/POSTGRES_PASSWORD=$(random 32)/" \
      -e "s/^NYAM_ADMIN_PASSWORD=.*/NYAM_ADMIN_PASSWORD=$admin_password/" \
      "$DIR/deploy/.env.example" > "$ENV"
  chown "$USER_NAME:$USER_NAME" "$ENV"; chmod 600 "$ENV"
  echo "   admin password: $admin_password (also in $ENV; change it in the app)"
fi
mkdir -p "$DIR/deploy/data"; chown -R "$USER_NAME:$USER_NAME" "$DIR/deploy/data"

echo "== Certificate"
as_deploy bash "$DIR/deploy/cert.sh" || echo "   failed: is nyam.psapps.eu pointing here and routed by the edge? Run deploy/cert.sh again later."

echo "== Image and start"
as_deploy bash -c "cd $DIR && deploy/autodeploy.sh"

echo "== Cron"
cat > /etc/cron.d/nyam <<CRON
*/2 * * * * $USER_NAME cd $DIR && deploy/autodeploy.sh >> $DIR/deploy/data/autodeploy.log 2>&1
17 4 * * * $USER_NAME cd $DIR/deploy && ./cert.sh >> $DIR/deploy/data/cert.log 2>&1
CRON
echo "Done: https://nyam.psapps.eu"
