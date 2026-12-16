#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
test "$(uname -s)" = Darwin
node portable/build.mjs
xcrun safari-web-extension-converter build/chrome --project-location build/apple \
  --app-name SplitTimeZone --bundle-identifier io.github.krotname.splittimezone --swift --no-open
