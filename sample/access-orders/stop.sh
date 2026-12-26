#!/bin/bash
# Stops what run.sh started; the data stay in their volume.
cd "$(dirname "$0")"
for name in orders gateway; do [ -f ".local/$name.pid" ] && kill "$(cat ".local/$name.pid")" 2>/dev/null; rm -f ".local/$name.pid"; done
SHOP_DB_PASSWORD=x docker compose stop
