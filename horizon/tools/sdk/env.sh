# Source this file from the other scripts of this folder. It sets the pins, the paths and the environment.
# BMH_HORIZON_CACHE names the cache folder (default: ~/.bmh-horizon). Do not put it in ~/Library/Caches:
# macOS can delete the files there.

# The pins. The commit and the game version come from horizon/sdk/horizon-mod.toml.
NIGHTLY_DATE=2026-12-29
LAUNCHER_TAG=launcher@0.2.167
RUST=1.99.1

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
W="$(cd "$HERE/../../.." && pwd)"
C="${BMH_HORIZON_CACHE:-$HOME/.bmh-horizon}"
pin() { sed -n "s/^$1 = \"\(.*\)\"$/\1/p" "$W/horizon/sdk/horizon-mod.toml"; }
COMMIT="$(pin horizon)"
GAME="$(pin game)"
NIGHTLY="nightly-$NIGHTLY_DATE-${COMMIT:0:7}"

LS="$C/launcher-state"
LAUNCHER="$C/launcher/Horizon.app/Contents/MacOS/horizon-launcher"
# BMH_HORIZON_RES names other prepared resources, for a test.
RES="${BMH_HORIZON_RES:-$LS/versions/$NIGHTLY/.local/horizon-client/$GAME}"
API="$C/sdk/$COMMIT/api-source"
MIRROR="$C/mirror"
CHECKER="$C/tools/cargo-horizon-mod"

# Never start the launcher without a subcommand, and never with --help: it opens a window.
# The SDK comes from Horizon's servers. Its signature must be on Horizon's current list of releases.
# BMH_HORIZON_OFFLINE=1 reads the SDK from the local mirror. This works only while the stored list is current.
[ -z "${BMH_HORIZON_OFFLINE:-}" ] || export HORIZON_SDK_BASE="$MIRROR"
export HORIZON_LAUNCHER_HOME="$LS" HORIZON_HOME="$C/launcher-home" HORIZON_LAUNCHER_NO_SELF_UPDATE=1 HORIZON_TELEMETRY_URL=off HORIZON_NO_DISCORD=1

# The newest build of BMH, or the version folder name in $1.
version_dir() {
    local name="${1:-}"
    [ -n "$name" ] || name="$(cat "$C/build/version" 2>/dev/null)"
    [ -n "$name" ] && [ -x "$LS/versions/$name/horizon-client" ] || {
        echo "No build of BMH. Run: bash horizon/tools/sdk/native_build.sh" >&2; return 1; }
    echo "$LS/versions/$name"
}

# One game at a time. The lock is a folder with the name of its owner.
take_lock() {
    mkdir "$C/game.lock" 2>/dev/null || { echo "A game runs: $(cat "$C/game.lock/owner" 2>/dev/null)" >&2; return 1; }
    echo "$1 (pid $$)" > "$C/game.lock/owner"
}
free_lock() { rm -rf "$C/game.lock"; }

# The game holds a lock file in <launcher-state>/run-leases for each folder that it uses, so that the launcher does
# not clean the folder while the game runs. The name is sha256("<st_dev>:<st_ino>") of the folder. Launcher 0.2.167
# makes the files at install time, but only for resources in a folder named 26.3 (launcher/src/run_leases.rs,
# `publish`). For another game version the game stops with "isn't registered". This function makes the missing files.
register_leases() {
    python3 -I - "$LS" "$RES" <<'PY'
import hashlib, os, sys
state, folder = sys.argv[1:]
while folder.startswith(state + "/"):
    stat = os.stat(folder)
    name = hashlib.sha256(f"{stat.st_dev}:{stat.st_ino}".encode()).hexdigest()
    open(os.path.join(state, "run-leases", name), "a").close()
    folder = os.path.dirname(folder)
PY
}
