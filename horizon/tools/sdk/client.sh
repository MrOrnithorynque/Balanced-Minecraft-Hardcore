#!/bin/bash
# Test client without a window. It takes the game lock, and it stops only the process that it started.
# Usage: bash horizon/tools/sdk/client.sh start [--audio] [--world NAME] [--seed N]
#        bash horizon/tools/sdk/client.sh ctl <horizon-ctl words...>     Example: ctl screenshot /tmp/a.png
#        bash horizon/tools/sdk/client.sh stop
# --audio opens the sound output, at 5 % volume. Without it the game has no sound output.
set -eu
. "$(dirname "$0")/env.sh"
R="$C/run"; SOCK="$R/ctl.sock"
ctl() { "$BIN/horizon-ctl" --socket "$SOCK" --timeout 120 "$@"; }
command="$1"; shift
case "$command" in
start)
    BIN="$(version_dir "${BMH_HORIZON_VERSION:-}")"
    audio=0; world=Smoke; seed=1
    while [ $# -gt 0 ]; do case "$1" in
        --audio) audio=1; shift ;;
        --world) world="$2"; shift 2 ;;
        --seed) seed="$2"; shift 2 ;;
        *) echo "unknown option $1" >&2; exit 64 ;;
    esac; done
    register_leases
    take_lock "client.sh $world" || exit 1
    rm -rf "$R"; mkdir -p "$R/home" "$R/game"
    echo "$BIN" > "$R/bin"
    printf 'soundCategory_master:0.05\nsoundCategory_music:0.0\npauseOnLostFocus:false\nonboardAccessibility:false\nguiScale:2\n' > "$R/game/options.txt"
    [ "$audio" = 1 ] || export HORIZON_NO_AUDIO=1
    HORIZON_HOME="$R/home" nohup "$BIN/horizon-client" --resources "$RES" --game-dir "$R/game" --home "$R/home" \
        --offscreen --control --control-socket "$SOCK" --world "$world" --seed "$seed" > "$R/client.log" 2>&1 < /dev/null &
    echo $! > "$R/pid"
    for _ in $(seq 1 120); do
        [ -S "$SOCK" ] && break
        kill -0 "$(cat "$R/pid")" 2>/dev/null || { echo "the game stopped:"; tail -20 "$R/client.log"; free_lock; exit 1; }
        sleep 0.5
    done
    ctl wait-ready 120 > /dev/null && echo "ready: pid $(cat "$R/pid")"
    ;;
ctl)
    BIN="$(cat "$R/bin")"; ctl "$@" ;;
stop)
    BIN="$(cat "$R/bin")"; pid="$(cat "$R/pid")"
    ctl quit > /dev/null 2>&1 || true
    for _ in $(seq 1 40); do kill -0 "$pid" 2>/dev/null || break; sleep 0.5; done
    kill "$pid" 2>/dev/null || true
    free_lock; echo "stopped $pid" ;;
esac
