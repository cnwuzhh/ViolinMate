#!/usr/bin/env bash
# Java-only OkHttp and Okio; cache outside of the source tree. Called from the project root.
set -euo pipefail
mkdir -p build/webdav
fetch() {
    local path=$1 hash=$2 target="build/webdav/${1##*/}"
    if ! printf '%s  %s\n' "$hash" "$target" | sha256sum --check --status 2>/dev/null; then
        curl -fsSL --proto '=https' --proto-redir '=https' --retry 2 "https://repo.maven.apache.org/maven2/com/squareup/$path" -o "$target"
    fi
    printf '%s  %s\n' "$hash" "$target" | sha256sum -c
}
fetch okhttp3/okhttp/3.14.9/okhttp-3.14.9.jar 2570fab55515cbf881d7a4ceef49fc515490bc027057e666776a2832465aeca0
fetch okio/okio/1.17.2/okio-1.17.2.jar f80ce42d2ffac47ad4c47e1d6f980d604d247ceb1a886705cf4581ab0c9fe2b8
