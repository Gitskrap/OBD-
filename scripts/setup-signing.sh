#!/usr/bin/env bash
# Run once, from a trusted local machine with Java and gh authenticated.
set -euo pipefail
umask 077
repo=Gitskrap/OBD-
dir="$HOME/.obdplus-signing"
mkdir -p "$dir"
key="$dir/obdplus.p12"
if [ -e "$key" ]; then
  echo "Existing key; refusing to replace it. Restore the original secrets instead." >&2
  exit 1
fi
echo "Only run for a new app with no existing permanent signing key."
read -r -p "Type CREATE to confirm: " answer
[ "$answer" = CREATE ] || exit 1
read -r -s -p "New signing password (at least 12 characters): " password
echo
[ "${#password}" -ge 12 ] || exit 1
export OBDPLUS_SIGNING_PASSWORD="$password"
trap 'unset password OBDPLUS_SIGNING_PASSWORD' EXIT
keytool -genkeypair -noprompt -keystore "$key" -storetype PKCS12 \
  -storepass:env OBDPLUS_SIGNING_PASSWORD -keypass:env OBDPLUS_SIGNING_PASSWORD \
  -alias obdplus -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=OBD Plus"
base64 < "$key" | tr -d '\r\n' | gh secret set OBDPLUS_KEYSTORE_BASE64 --repo "$repo"
printf '%s' "$password" | gh secret set OBDPLUS_SIGNING_PASSWORD --repo "$repo"
echo "Secrets configured. Back up $key and its password offline before publishing."
