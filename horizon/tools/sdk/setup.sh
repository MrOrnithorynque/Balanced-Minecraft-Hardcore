#!/bin/bash
# Make the full toolchain from zero: launcher, Nightly, SDK mirror, Minecraft files, prepared resources, checker.
# Usage: bash horizon/tools/sdk/setup.sh
# Needs: gh, python3, rustup with the Rust version of env.sh, and about 6 GB. Needs no account and no password.
# You can run it again: it keeps each part that is complete.
set -eu
. "$(dirname "$0")/env.sh"
REPO=horizon-rust/horizon
mkdir -p "$C/tools" "$MIRROR" "$LS"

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
[ -x "$LAUNCHER" ] || { mkdir -p "$C/launcher"; ditto -x -k "$C/dl/$LAUNCHER_TAG/horizon-launcher-macos-arm64.zip" "$C/launcher"; }

echo "== SDK mirror for $COMMIT"
fetch "sdk-$COMMIT" "$MIRROR/sdk-$COMMIT" '*aarch64-apple-darwin*' api-source.tar.xz build-data.tar.xz calls.json surface.json sdk.json
# The release of the newest Nightly has the tag `nightly`. An older one has the tag `nightly-<date>`.
tag=nightly
gh release view nightly -R "$REPO" --json body -q .body | grep -q "$COMMIT" || tag="nightly-$NIGHTLY_DATE"
fetch "$tag" "$MIRROR/nightly" horizon-macos-arm64.zip horizon-source.tar.gz sdk.json
ln -sfn nightly "$MIRROR/nightly-$NIGHTLY_DATE"
if [ ! -d "$API" ]; then
    mkdir -p "$API"
    tar -xf "$MIRROR/sdk-$COMMIT/api-source.tar.xz" -C "$API"
fi

echo "== Nightly $NIGHTLY"
[ -x "$LS/versions/$NIGHTLY/horizon-client" ] || "$LAUNCHER" install "$NIGHTLY"

echo "== Minecraft $GAME"
python3 -I "$HERE/minecraft_dir.py" "$GAME" "$C/minecraft"
[ -f "$RES/horizon-resources.json" ] || "$LAUNCHER" prepare --minecraft "$C/minecraft" --version "$NIGHTLY" > "$C/prepare.log" 2>&1
echo "sounds in the prepared resources: $(find "$RES/assets/minecraft/sounds" -name '*.ogg' | wc -l)"

echo "== checker"
if [ ! -x "$CHECKER" ]; then
    mkdir -p "$C/src"
    tar -xzf "$MIRROR/nightly/horizon-source.tar.gz" -C "$C/src"
    ( cd "$C/src/horizon-${COMMIT:0:7}" && CARGO_TARGET_DIR="$C/tools-target" cargo "+$RUST" build --release --locked -p cargo-horizon-mod )
    cp "$C/tools-target/release/cargo-horizon-mod" "$CHECKER"
    rm -rf "$C/tools-target"
fi
echo "Ready. Next: bash horizon/tools/sdk/gates.sh, then native_build.sh, then play.sh"
