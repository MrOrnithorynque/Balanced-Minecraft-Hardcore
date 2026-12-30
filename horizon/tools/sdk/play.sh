#!/bin/bash
# Start the BMH build in a window, with sound. Worlds, options and logs stay in <cache>/play.
# Usage: bash horizon/tools/sdk/play.sh [game arguments...]    Example: --world Test --seed 5
# BMH_HORIZON_VERSION picks another build (a folder name in <cache>/launcher-state/versions).
set -eu
. "$(dirname "$0")/env.sh"
BIN="$(version_dir "${BMH_HORIZON_VERSION:-}")"
register_leases
P="$C/play"
mkdir -p "$P/home" "$P/game"
find "$RES/assets/minecraft/sounds" -name '*.ogg' 2>/dev/null | grep -q . || echo "WARNING: the game has no sound files. Run setup.sh." >&2
echo "worlds: $P/game/saves   log: $P/client.log"
HORIZON_HOME="$P/home" exec "$BIN/horizon-client" --resources "$RES" --game-dir "$P/game" --home "$P/home" "$@" > "$P/client.log" 2>&1
