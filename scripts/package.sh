#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
npm --prefix frontend ci
npm --prefix frontend run build
./mvnw -B clean verify
./scripts/prepare-demo.sh
