#!/bin/bash
# The gates: logic tests, SDK tests with warnings as errors, package build with the checker.
# Usage: bash horizon/tools/sdk/gates.sh   (logs in <cache>/gates, no game starts)
set -eu
. "$(dirname "$0")/env.sh"
O="$C/gates"
rm -rf "$O"; mkdir -p "$O"
run() { # name, command: run it with a log, stop on an error
    local log="$O/$1.log"; shift
    "$@" > "$log" 2>&1 || { echo "FAILED, see $log"; tail -30 "$log"; exit 1; }
}
echo "== logic tests"
run logic sh "$W/horizon/tools/test-logic.sh"
grep "test result" "$O/logic.log"
echo "== SDK tests"
run stage python3 "$W/horizon/tools/package-sdk.py" --stage "$O/stage"
mkdir -p "$O/stage/.horizon/sdk"; ln -sfn "$API" "$O/stage/.horizon/sdk/api"
sdk_tests() { cd "$O/stage" && RUSTFLAGS="-D warnings" CARGO_TARGET_DIR="$C/target/sdk" cargo "+$RUST" test; }
run sdk sdk_tests
cd "$W"
grep "test result" "$O/sdk.log"
echo "== package"
package() { python3 "$W/horizon/tools/package-sdk.py" --out "$O" --checker "$CHECKER"; }
run package package
shasum -a 256 "$O"/*.hmod
