#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
mkdir -p build/classes dist
javac --release 17 -encoding UTF-8 -d build/classes src/main/java/filesearch/*.java
jar --create --file dist/file-search-engine.jar --main-class filesearch.Main -C build/classes .
echo 'Build successful: dist/file-search-engine.jar'
