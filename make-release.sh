#!/usr/bin/env bash
# Builds dart-client-launcher.zip for a GitHub release.
# 1. Bump VERSION in peregrine/__init__.py
# 2. Run ./make-release.sh
# 3. On GitHub: Releases → Draft a new release, tag it v<VERSION>,
#    attach dart-client-launcher.zip, publish. Installed launchers pick it up.
set -euo pipefail
cd "$(dirname "$0")"
VERSION="$(sed -n 's/^VERSION = "\(.*\)"/\1/p' peregrine/__init__.py)"
OUT="$(pwd)/../dart-client-launcher.zip"
STAGE="$(mktemp -d)"
mkdir "$STAGE/dart-client"
cp -r peregrine assets .gitignore install.sh make-release.sh requirements.txt README.md dart-client.svg "$STAGE/dart-client/"
find "$STAGE" -name __pycache__ -prune -exec rm -rf {} +
rm -f "$OUT"
(cd "$STAGE" && zip -qr "$OUT" dart-client)
rm -rf "$STAGE"
echo "Built $OUT for v$VERSION. Tag the GitHub release v$VERSION and attach it."
