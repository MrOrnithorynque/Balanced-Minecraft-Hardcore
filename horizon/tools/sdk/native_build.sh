#!/bin/bash
# Build BMH into the game with the Horizon launcher. The new version folder name goes to <cache>/build/version.
# Usage: bash horizon/tools/sdk/native_build.sh
# --trust-native-code lets the launcher compile and run this repository's own Rust source with your rights.
set -eu
. "$(dirname "$0")/env.sh"
O="$C/build"
mkdir -p "$O"; rm -rf "$O/stage"
python3 "$W/horizon/tools/package-sdk.py" --stage "$O/stage" > "$O/stage.log" 2>&1 || { cat "$O/stage.log"; exit 1; }
"$LAUNCHER" native-build "$O/stage" --version "$NIGHTLY" --trust-native-code > "$O/native-build.log" 2>&1 \
    || { echo "native build failed, see $O/native-build.log"; tail -40 "$O/native-build.log"; exit 1; }
find "$LS/versions" -maxdepth 1 -name 'native-*' -exec stat -f '%m %N' {} + | sort -n | tail -1 | sed 's#.*/##' > "$O/version"
tail -3 "$O/native-build.log"
echo "version $(cat "$O/version")"
