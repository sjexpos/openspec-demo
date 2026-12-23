#!/usr/bin/env bash

# This script is used by root Makefile and github action test-docker-image (CI pipeline)

echo "Waiting for service localhost:7070..."
./support/wait-for-it.sh "localhost:${SERVER_PORT:-7070}" -t 300 -- echo "Application is running!"

echo "Starting up e2e runner in docker ..."
docker run --rm --name e2e-runner --network host \
    -e UID=$(id -u) \
    -e GID=$(id -g) \
    -v ./support/e2e-runner-cmd.sh:/e2e/e2e-runner-cmd.sh \
    -v ./support/requirements.txt:/e2e/requirements.txt \
    -v ./src/test/robot:/e2e/tests \
    -v ./target:/target \
    python:3.15.3-slim \
    /e2e/e2e-runner-cmd.sh
