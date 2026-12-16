#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
test "$(uname -s)" = Darwin
node portable/build.mjs
tool=safari-web-extension-packager
if ! xcrun --find "$tool" >/dev/null 2>&1; then tool=safari-web-extension-converter; fi
xcrun "$tool" build/safari --project-location build/apple \
  --app-name SplitTimeZone --bundle-identifier io.github.krotname.splittimezone --swift --no-open --no-prompt --copy-resources
