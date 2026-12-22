#!/usr/bin/env bash

pip install --no-cache-dir -r /e2e/requirements.txt

robot --outputdir /target/robot --xunit xunit.xml /e2e/tests
