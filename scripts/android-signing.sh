# The signing key of the Android app, kept in the repository only encrypted (android/release.p12.enc).
# Its password is derived from the owner's SSH key in PSDISK_KEY (the same key that signs ps:link's dist):
# the SHA-256 of an SSH signature of a fixed text, namespace "nyam-apk-keystore". Ed25519 and RSA signatures are
# deterministic, so the same key always gives the same password; without PSDISK_KEY nobody can open the keystore.
# PSDISK_KEY holds the private key file's text (line breaks may be lost) or its base64; a passphrase, if the key has
# one, in PSDISK_KEY_PASSPHRASE. Nothing here prints the key or the password.
#
# Sourced by scripts/publish-dist.sh:  source scripts/android-signing.sh; apk_keystore <dir>
#   sets NYAM_APK_KEYSTORE (the decrypted PKCS12 file in <dir>) and NYAM_APK_PASSWORD (not exported).
# Once, to make the key:  bash scripts/android-signing.sh init
# The key must stay the same for ever: phones refuse an update signed with another one.

apk_derive_password() {
  local dir key askpass pw sig
  dir="$(mktemp -d)"
  key="$dir/key" askpass="$dir/askpass"
  (
    umask 077
    if [[ "$PSDISK_KEY" == *"-----BEGIN OPENSSH PRIVATE KEY-----"* ]]; then
      body="$(printf '%s' "$PSDISK_KEY" | sed -e 's/-----BEGIN OPENSSH PRIVATE KEY-----//' \
        -e 's/-----END OPENSSH PRIVATE KEY-----//' | sed 's/\\n//g' | tr -d ' \r\n\t')"
      { echo "-----BEGIN OPENSSH PRIVATE KEY-----"; printf '%s\n' "$body" | fold -w 70
        echo "-----END OPENSSH PRIVATE KEY-----"; }
    else printf '%s' "$PSDISK_KEY" | tr -d ' \r\n' | base64 -d; fi > "$key"
  ) 2>/dev/null || { rm -rf "$dir"; echo "PSDISK_KEY is not a key file or its base64" >&2; return 1; }
  (umask 077; printf '#!/bin/sh\nprintf "%%s\\n" "$NYAM_ASKPASS_VALUE"\n' > "$askpass"; chmod 700 "$askpass")
  for pw in "" "''" '""' "${PSDISK_KEY_PASSPHRASE:-}"; do
    if NYAM_ASKPASS_VALUE="$pw" SSH_ASKPASS="$askpass" SSH_ASKPASS_REQUIRE=force DISPLAY="${DISPLAY:-:0}" \
        ssh-keygen -y -f "$key" < /dev/null > /dev/null 2>&1; then
      [[ -z "$pw" ]] || NYAM_ASKPASS_VALUE="$pw" SSH_ASKPASS="$askpass" SSH_ASKPASS_REQUIRE=force \
        DISPLAY="${DISPLAY:-:0}" ssh-keygen -q -p -N "" -f "$key" < /dev/null > /dev/null 2>&1
      sig="$(printf 'nyam: the Android signing keystore' | ssh-keygen -q -Y sign -f "$key" -n nyam-apk-keystore 2>/dev/null)"
      rm -rf "$dir"
      [[ -n "$sig" ]] || { echo "ssh-keygen could not sign with PSDISK_KEY" >&2; return 1; }
      NYAM_APK_PASSWORD="$(printf '%s' "$sig" | sha256sum | cut -c1-64)"
      return 0
    fi
  done
  rm -rf "$dir"
  echo "PSDISK_KEY needs a passphrase: set PSDISK_KEY_PASSPHRASE" >&2
  return 1
}

# apk_keystore <dir>: the keystore decrypted into <dir> (a directory only this user can read).
apk_keystore() {
  local repo
  repo="$(git -C "$(dirname "${BASH_SOURCE[0]}")/.." rev-parse --show-toplevel)"
  [[ -n "${PSDISK_KEY:-}" ]] || { echo "PSDISK_KEY is not set: no key to sign the Android app" >&2; return 1; }
  apk_derive_password || return 1
  NYAM_APK_KEYSTORE="$1/release.p12"
  (umask 077; NYAM_APK_PASSWORD="$NYAM_APK_PASSWORD" openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 \
    -pass env:NYAM_APK_PASSWORD -in "$repo/android/release.p12.enc" -out "$NYAM_APK_KEYSTORE") 2>/dev/null \
    || { echo "android/release.p12.enc does not open with PSDISK_KEY" >&2; return 1; }
}

if [[ "${BASH_SOURCE[0]}" == "$0" ]]; then
  set -euo pipefail
  case "${1:-}" in
    init)
      repo="$(git -C "$(dirname "$0")/.." rev-parse --show-toplevel)"
      out="$repo/android/release.p12.enc"
      [[ ! -e "$out" ]] || { echo "$out exists: the key must never change" >&2; exit 1; }
      [[ -n "${PSDISK_KEY:-}" ]] || { echo "PSDISK_KEY is not set" >&2; exit 1; }
      apk_derive_password
      tmp="$(mktemp -d)"
      trap 'rm -rf "$tmp"' EXIT
      NYAM_APK_PASSWORD="$NYAM_APK_PASSWORD" keytool -genkeypair -keystore "$tmp/release.p12" -storetype PKCS12 \
        -alias nyam -keyalg RSA -keysize 4096 -validity 18250 -dname "CN=Nyam, O=psapps.eu" \
        -storepass:env NYAM_APK_PASSWORD -keypass:env NYAM_APK_PASSWORD > /dev/null 2>&1
      NYAM_APK_PASSWORD="$NYAM_APK_PASSWORD" openssl enc -aes-256-cbc -pbkdf2 -iter 600000 -salt \
        -pass env:NYAM_APK_PASSWORD -in "$tmp/release.p12" -out "$out"
      echo "made $out; certificate SHA-256:"
      NYAM_APK_PASSWORD="$NYAM_APK_PASSWORD" keytool -list -v -keystore "$tmp/release.p12" -storetype PKCS12 \
        -storepass:env NYAM_APK_PASSWORD 2>/dev/null | sed -n 's/^\s*SHA256: //p'
      ;;
    check)
      tmp="$(mktemp -d)"
      trap 'rm -rf "$tmp"' EXIT
      apk_keystore "$tmp"
      NYAM_APK_PASSWORD="$NYAM_APK_PASSWORD" keytool -list -v -keystore "$NYAM_APK_KEYSTORE" -storetype PKCS12 \
        -storepass:env NYAM_APK_PASSWORD 2>/dev/null | sed -n 's/^\s*SHA256: /opens; certificate SHA-256: /p'
      ;;
    *) echo "usage: $0 init|check" >&2; exit 2 ;;
  esac
fi
