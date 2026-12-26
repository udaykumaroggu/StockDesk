#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
mvn -q clean package
exec java -jar target/stockdesk.jar "$@"
