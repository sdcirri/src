#!/bin/sh
set -euC
umask 077

file=".env"

if [ -e "$file" ]; then
    printf '%s already exists; refusing to overwrite credentials.\n' "$file" >&2
    exit 1
fi

postgres_password="$(openssl rand -hex 64)"

access_key="GK$(openssl rand -hex 12)"
secret_key="$(openssl rand -hex 32)"
rpc_secret="$(openssl rand -hex 32)"
admin_token="$(openssl rand -base64 32)"
metrics_token="$(openssl rand -base64 32)"

cat > "$file" <<EOF_ENV
POSTGRES_USER=src
POSTGRES_PASSWORD=$postgres_password
POSTGRES_DB=src
SPRING_DATASOURCE_URL=jdbc:postgresql://db:5432/src

GARAGE_DEFAULT_BUCKET=src-avatars
GARAGE_DEFAULT_ACCESS_KEY=$access_key
GARAGE_DEFAULT_SECRET_KEY=$secret_key
GARAGE_RPC_SECRET=$rpc_secret
GARAGE_ADMIN_TOKEN=$admin_token
GARAGE_METRICS_TOKEN=$metrics_token
EOF_ENV

printf 'Created %s (mode 600).\n' "$file"
