#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")/../.." && pwd)
engine=${CONTAINER_ENGINE:-docker}
APP_USER="CALLORA_$(openssl rand -hex 6 | tr 'a-f' 'A-F')"
APP_USER_PASSWORD="Test$(openssl rand -hex 12)"
ORACLE_PASSWORD="Admin$(openssl rand -hex 12)"
export APP_USER APP_USER_PASSWORD ORACLE_PASSWORD

container=$("$engine" run --detach --publish 127.0.0.1::1521 \
    --env APP_USER --env APP_USER_PASSWORD --env ORACLE_PASSWORD \
    docker.io/gvenzl/oracle-free:23-slim-faststart)
trap '"$engine" rm --force --volumes "$container" >/dev/null' EXIT
unset ORACLE_PASSWORD

echo "Waiting for the isolated Oracle Free instance..."
for attempt in {1..90}; do
    if "$engine" logs "$container" 2>&1 | grep -F 'DATABASE IS READY TO USE' >/dev/null &&
       "$engine" exec "$container" healthcheck.sh >/dev/null 2>&1; then
        address=$("$engine" port "$container" 1521/tcp)
        export CALLORA_TEST_PORT="${address##*:}"
        "$root/mvnw" -f "$root/examples/plain-java/pom.xml" -Poracle clean verify "$@"
        exit 0
    fi
    sleep 4
done
echo "Oracle Free did not become ready within six minutes." >&2
exit 1
