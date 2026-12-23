#!/usr/bin/env bash

pip install --no-cache-dir -r /e2e/requirements.txt

echo ""
echo "                  |=======================================|"
echo "                  |          Running Robot tests          |"
echo "=============================================================================="
echo ""

robot --outputdir /target/robot --xunit xunit.xml /e2e/tests

chown -R $UID:$GID /target/robot
