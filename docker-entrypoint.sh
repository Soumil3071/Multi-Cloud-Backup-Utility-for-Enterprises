#!/bin/sh
# Prepares runtime config for hosted environments (Railway, Render, Fly.io) before starting Tomcat.
set -e

mkdir -p "$STAGING_DIR" "$GOOGLE_TOKENS_DIR"

# 1. Bind Tomcat to the platform-assigned port (Railway injects $PORT).
if [ -n "$PORT" ] && [ "$PORT" != "8080" ]; then
  sed -i "s/port=\"8080\"/port=\"$PORT\"/" /usr/local/tomcat/conf/server.xml
fi

# 2. Build DB_URL from Railway MySQL plugin variables when DB_URL isn't set explicitly.
if [ -z "$DB_URL" ] && [ -n "$MYSQLHOST" ]; then
  export DB_URL="jdbc:mysql://${MYSQLHOST}:${MYSQLPORT:-3306}/${MYSQLDATABASE:-railway}?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
  export DB_USER="${DB_USER:-$MYSQLUSER}"
  export DB_PASSWORD="${DB_PASSWORD:-$MYSQLPASSWORD}"
fi

# 3. Restore Google Drive OAuth files from env vars (the browser consent flow can't run on a server).
#    GOOGLE_CLIENT_SECRET_B64     = base64 of client_secret.json
#    GOOGLE_STORED_CREDENTIAL_B64 = base64 of tokens/StoredCredential (created locally by reauthorize-drive.bat)
if [ -n "$GOOGLE_CLIENT_SECRET_B64" ]; then
  echo "$GOOGLE_CLIENT_SECRET_B64" | base64 -d > "$GOOGLE_CLIENT_SECRET_PATH"
fi
# Replace the token on the volume whenever the env var holds a different one (e.g. switching Drive accounts).
if [ -n "$GOOGLE_STORED_CREDENTIAL_B64" ]; then
  echo "$GOOGLE_STORED_CREDENTIAL_B64" | base64 -d > /tmp/StoredCredential
  if ! cmp -s /tmp/StoredCredential "$GOOGLE_TOKENS_DIR/StoredCredential" 2>/dev/null; then
    echo "Applying Google Drive token from GOOGLE_STORED_CREDENTIAL_B64"
    mv /tmp/StoredCredential "$GOOGLE_TOKENS_DIR/StoredCredential"
  else
    rm -f /tmp/StoredCredential
  fi
fi

exec "$@"
