#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
repo=target/demo-repository
mkdir -p "$repo"
temp=$(mktemp "$repo/pom.XXXXXX")
trap 'rm -f "$temp"' EXIT
descriptor() {
    path=$1
    hash=$2
    if [ -f "$repo/$path" ] && printf '%s  %s\n' "$hash" "$repo/$path" | sha256sum -c - >/dev/null; then
        return
    fi
    curl --fail --silent --show-error --retry 2 --max-time 60 "https://repo.maven.apache.org/maven2/$path" -o "$temp"
    printf '%s  %s\n' "$hash" "$temp" | sha256sum -c -
    mkdir -p "$repo/$(dirname "$path")"
    install -m 644 "$temp" "$repo/$path"
}
descriptor org/postgresql/postgresql/42.7.4/postgresql-42.7.4.pom ddfc1f093e5527af9b3d05a11beb09b4661f2c2b2ff337649a7369eea0cc71de
descriptor org/checkerframework/checker-qual/3.42.0/checker-qual-3.42.0.pom bf5fcaab272f54cbcf1bbe77c3bd963c821c9abad2058708bf0bed3c875494ca
