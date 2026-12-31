#!/bin/bash
# Make the full toolchain from zero: launcher, Nightly, SDK source, Minecraft files, prepared resources, checker.
# Usage: bash horizon/tools/sdk/setup.sh
# Needs: gh, python3, rustup with the Rust version of env.sh, and about 6 GB. Needs no account and no password.
# You can run it again: it keeps each part that is complete.
set -eu
. "$(dirname "$0")/env.sh"
REPO=horizon-rust/horizon
mkdir -p "$LS"

fetch() { # tag, folder, patterns: download the files of a release and check them
    local tag="$1" dir="$2" args=() p; shift 2
    if [ -f "$dir/.complete" ]; then return; fi
    mkdir -p "$dir"
    for p in "$@" 'SHA256SUMS*'; do args+=(-p "$p"); done
    gh release download "$tag" -R "$REPO" -D "$dir" --clobber "${args[@]}"
    ( cd "$dir" && shasum -a 256 --ignore-missing -c SHA256SUMS )
    touch "$dir/.complete"
}

echo "== launcher $LAUNCHER_TAG"
fetch "$LAUNCHER_TAG" "$C/dl/$LAUNCHER_TAG" horizon-launcher-macos-arm64.zip
[ -x "$LAUNCHER" ] || { mkdir -p "$C/launcher/$LAUNCHER_TAG"; ditto -x -k "$C/dl/$LAUNCHER_TAG/horizon-launcher-macos-arm64.zip" "$C/launcher/$LAUNCHER_TAG"; }

echo "== SDK source for $COMMIT"
fetch "sdk-$COMMIT" "$C/dl/sdk-$COMMIT" api-source.tar.xz
if [ ! -d "$API" ]; then
    mkdir -p "$API"
    tar -xf "$C/dl/sdk-$COMMIT/api-source.tar.xz" -C "$API"
fi

echo "== Nightly $NIGHTLY"
[ -x "$LS/versions/$NIGHTLY/horizon-client" ] || "$LAUNCHER" install "$NIGHTLY"

echo "== Minecraft $GAME"
python3 -I "$HERE/minecraft_dir.py" "$GAME" "$C/minecraft"
[ -f "$RES/horizon-resources.json" ] || "$LAUNCHER" prepare --minecraft "$C/minecraft" --version "$NIGHTLY" > "$C/prepare.log" 2>&1
echo "sounds in the prepared resources: $(find "$RES/assets/minecraft/sounds" -name '*.ogg' | wc -l)"

echo "== checker"
# The registry builds its checker with the same command (README of horizon-rust/horizon-mods).
# The shallow fetch gets one commit and not the full history (about 1 GB).
if [ ! -x "$CHECKER" ]; then
    export CARGO_HOME="$C/cargo-home"
    mkdir -p "$CARGO_HOME" "$(dirname "$CHECKER")"
    RUSTC_BOOTSTRAP=1 CARGO_TARGET_DIR="$C/tools-target" cargo "+$RUST" -Zgit=shallow-deps install --locked \
        --git "https://github.com/$REPO" --rev "$COMMIT" --root "$C/tools-root" cargo-horizon-mod
    mv "$C/tools-root/bin/cargo-horizon-mod" "$CHECKER"
    rm -rf "$C/tools-target" "$C/tools-root"
fi
echo "Ready. Next: bash horizon/tools/sdk/gates.sh, then native_build.sh, then play.sh"
