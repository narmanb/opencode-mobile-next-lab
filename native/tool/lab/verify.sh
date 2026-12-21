#!/usr/bin/env bash
set -euo pipefail
[[ $# == 1 && -s "$1" ]]
apksigner verify --verbose "$1"
aapt dump badging "$1" > lab-badging.txt
grep -F "package: name='io.github.eslamasabry.opencode_mobile.lab'" lab-badging.txt
grep -Fx "application-label:'OpenCode Lab'" lab-badging.txt
grep -E "^native-code: 'arm64-v8a' *$" lab-badging.txt
cp "$1" OpenCode-Lab-arm64.apk
sha256sum OpenCode-Lab-arm64.apk > OpenCode-Lab-arm64.apk.sha256
