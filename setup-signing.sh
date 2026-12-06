#!/data/data/com.termux/files/usr/bin/bash
# One-time: creates a permanent signing key and stores it as GitHub secrets.
set -e
REPO="${1:-agrim16/focuslock}"

command -v keytool >/dev/null 2>&1 || { echo "Installing OpenJDK 17 (for keytool)..."; pkg install -y openjdk-17; }
command -v gh >/dev/null 2>&1 || pkg install -y gh
gh auth status >/dev/null 2>&1 || gh auth login

DIR="$HOME/focuslock-keystore-backup"
KS="$DIR/focuslock-release.jks"
mkdir -p "$DIR"

if [ -f "$KS" ]; then
  echo "Keystore already exists, reusing it."
  PASS="$(cat "$DIR/password.txt")"
else
  PASS="$(head -c 48 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 20)"
  keytool -genkeypair -keystore "$KS" -storetype PKCS12 -alias focuslock \
    -keyalg RSA -keysize 2048 -validity 36500 \
    -storepass "$PASS" -keypass "$PASS" -dname "CN=FocusLock"
  printf '%s' "$PASS" > "$DIR/password.txt"
fi

base64 -w0 "$KS" | gh secret set KEYSTORE_BASE64 -R "$REPO"
printf '%s' "$PASS" | gh secret set KEYSTORE_PASSWORD -R "$REPO"
printf '%s' "$PASS" | gh secret set KEY_PASSWORD -R "$REPO"
printf '%s' "focuslock" | gh secret set KEY_ALIAS -R "$REPO"

echo
echo "Done. Secrets saved to $REPO."
echo "BACK UP this folder somewhere safe (Drive, another device):"
echo "  $DIR"
echo "If you lose it you can never update the app without uninstalling."
