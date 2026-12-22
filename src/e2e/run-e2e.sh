#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/../.." && pwd)"
cd "${ROOT_DIR}"

APP_PID=""

cleanup() {
    if [ -n "${APP_PID}" ] && kill -0 "${APP_PID}" 2>/dev/null; then
        kill "${APP_PID}" 2>/dev/null || true
        wait "${APP_PID}" 2>/dev/null || true
    fi
}

trap cleanup EXIT INT TERM

java -jar target/openspec-demo-0.0.1-SNAPSHOT.jar &
APP_PID=$!

./compose/wait-for-it.sh "localhost:${SERVER_PORT:-7070}" -t 60 -- echo "Application is running"

docker run --rm --name e2e-runner --network host -v ./src/e2e:/e2e -v ./target:/target python:3.15.3-slim /e2e/e2e-runner.sh
