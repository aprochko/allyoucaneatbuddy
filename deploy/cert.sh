#!/usr/bin/env bash
# Let's Encrypt certificate for NYAM_DOMAIN by HTTP-01: the edge (aprochko/server) serves
# /.well-known/acme-challenge from the shared volume instacards_certbot-www. Run by install.sh and daily by cron.
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")"
set -a; source .env; set +a
DOMAIN="${NYAM_DOMAIN:-nyam.psapps.eu}"
cert_dir="${NYAM_CERT_DIR:-./data/letsencrypt}"
mkdir -p "$cert_dir"
cert_dir="$(cd "$cert_dir" && pwd)"
if [ -n "${NYAM_ACME_EMAIL:-}" ]; then contact=(-m "$NYAM_ACME_EMAIL"); else contact=(--register-unsafely-without-email); fi
before=$(stat -c %Y "$cert_dir/live/$DOMAIN/fullchain.pem" 2>/dev/null || echo 0)
docker run --rm \
  -v instacards_certbot-www:/var/www/certbot \
  -v "$cert_dir:/etc/letsencrypt" \
  certbot/certbot:v4.0.0 certonly --webroot -w /var/www/certbot -d "$DOMAIN" \
  --non-interactive --agree-tos "${contact[@]}" --keep-until-expiring --quiet
after=$(stat -c %Y "$cert_dir/live/$DOMAIN/fullchain.pem" 2>/dev/null || echo 0)
if [ "$before" != "$after" ]; then
  echo "$(date -Is) certificate for $DOMAIN updated"
  docker compose exec -T nginx nginx -s reload 2>/dev/null || true
fi
