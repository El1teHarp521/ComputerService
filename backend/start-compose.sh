#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

./init-env.sh
exec docker compose up --build --wait "$@"
