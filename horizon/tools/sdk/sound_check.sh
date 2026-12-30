#!/bin/bash
# Prove that the game makes sound. Record Horizon's final mix to WAV files for: nothing, damage, steps, block break,
# block place. Then measure the level of each file.
# The game writes the samples in the same callback that gives them to the sound device, so a file with a level means
# that the game sent this level to the device. It does not measure the loudspeaker.
# Usage: bash horizon/tools/sdk/sound_check.sh OUT_DIR     The game plays at 5 % volume for about 20 seconds.
set -eu
here="$(cd "$(dirname "$0")" && pwd)"
out="$1"
[ ! -e "$out" ] || { echo "$out exists: the game does not write over a WAV file. Give a new folder." >&2; exit 64; }
mkdir -p "$out"
bash "$here/client.sh" start --audio --world Sound
trap 'bash "$here/client.sh" stop' EXIT
c() { bash "$here/client.sh" ctl "$@"; }
q() { c "$@" > /dev/null; }
q command "gamerule minecraft:spawn_mobs false"
q command "difficulty normal"
q command "kill @e[type=!minecraft:player]"
# A clean stage high in the sky: no water, no mobs, no cave.
q command "fill 150 200 150 170 200 170 minecraft:stone"
q command "tp @s 160.5 201 152.5 0 0"
q command "setblock 160 201 160 minecraft:stone"
q command "give @s minecraft:stone 8"
q command "give @s minecraft:diamond_pickaxe"
sleep 8
c audio status | tee "$out/audio-status.json"; echo
record() { # name, then the action
    local name="$1"; shift
    q audio record start "$out/$name.wav"
    "$@" > "$out/$name.json" 2>&1 || echo "action $name: $(cat "$out/$name.json")"
    sleep 1
    q audio record stop; sleep 0.3
}
damage() { c command "damage @s 2 minecraft:generic"; sleep 0.8; c command "damage @s 2 minecraft:generic"; }
record nothing sleep 1.5
record damage damage
record steps c move forward 2
q command "tp @s 160.5 201 157.5 0 0"
record break c break 160 201 160 --timeout 10
record place c place 162 201 158 --item stone
# A sound of the mod itself (assets/bmh/sounds), to compare with the sounds of the game.
record mod_bell c command "playsound bmh:bell_sfx player @s"
c status | python3 -c "import json,sys; d=json.load(sys.stdin); print('events that the game played:', json.dumps(d['heard'])); print('sound engine:', d['sounds'])" | tee "$out/heard.txt"
c audio status > "$out/audio-status-end.json"
cp "${BMH_HORIZON_CACHE:-$HOME/.bmh-horizon}/run/client.log" "$out/client.log"
python3 -I "$here/wav_level.py" "$out"/{nothing,damage,steps,break,place,mod_bell}.wav | tee "$out/levels.txt"
