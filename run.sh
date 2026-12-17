#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
[ -f dist/file-search-engine.jar ] || sh build.sh
exec java -jar dist/file-search-engine.jar "$@"
