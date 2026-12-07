#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

if [[ -e .env ]]; then
    exit 0
fi

umask 077
env_file=$(mktemp .env.XXXXXX)
trap 'rm -f "$env_file"' EXIT

db_password=$(openssl rand -hex 24)
jwt_secret=$(openssl rand -base64 48)
admin_password="Aa1!$(openssl rand -hex 16)"

sed -e "s/^POSTGRES_PASSWORD=$/POSTGRES_PASSWORD=$db_password/" \
    -e "s|^JWT_SECRET_BASE64=$|JWT_SECRET_BASE64=$jwt_secret|" \
    -e "s/^BOOTSTRAP_ADMIN_PASSWORD=$/BOOTSTRAP_ADMIN_PASSWORD=$admin_password/" \
    .env.example > "$env_file"

ln "$env_file" .env
