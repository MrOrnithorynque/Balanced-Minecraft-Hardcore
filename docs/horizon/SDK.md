# Horizon SDK package

The SDK package uses native Horizon hooks and the same item IDs and resources as the original port.
It targets Minecraft 26.4.1 and Horizon Nightly `66610a21ef0f07dd79a9c333f58d96a10c3b4186`.
The manifest in `horizon/sdk/horizon-mod.toml` contains the build pins.

## Quick start on macOS

The scripts in `horizon/tools/sdk/` do every step. They keep their files in `~/.bmh-horizon`.
The variable `BMH_HORIZON_CACHE` changes that folder. Do not use `~/Library/Caches`: macOS can delete its files.

| Command (from the repository root) | Result |
|---|---|
| `bash horizon/tools/sdk/setup.sh` | The full toolchain from zero. It needs `gh`, `python3`, `rustup` and about 6 GB. |
| `bash horizon/tools/sdk/gates.sh` | The unit tests and the checked package. |
| `bash horizon/tools/sdk/native_build.sh` | The build of BMH in the game. |
| `bash horizon/tools/sdk/play.sh` | The game in a window, with sound. |
| `bash horizon/tools/sdk/client.sh start` | A test client without a window. |
| `bash horizon/tools/sdk/sound_check.sh <new folder>` | Recordings that prove the game makes sound. |

## Move to a new Nightly

1. Read the release `sdk-<commit>` of `horizon-rust/horizon`. Its `sdk.json` gives the game, mixins and Rust versions.
2. Change `horizon` (and `mixins` and `game`, if they changed) in `horizon/sdk/horizon-mod.toml`.
3. Change `NIGHTLY_DATE`, `LAUNCHER_TAG` and `RUST` in `horizon/tools/sdk/env.sh`, and the commit in this file.
4. Run `setup.sh`, `gates.sh` and `native_build.sh`. A new game version also needs new Minecraft files.
5. Test in the game: open each screen, die once, and do the moon ritual. The gates do not find a changed behavior.

## Build the package

Use `cargo-horizon-mod` from the pinned Horizon build and Rust 1.99.1.

```sh
python3 horizon/tools/package-sdk.py --checker /path/to/cargo-horizon-mod
```

This writes `horizon/build/bmh-1.10.0-horizon-26.4.1.hmod`.
It copies the shared Rust logic, assets, and data into a temporary project.
The Horizon tool checks the package before the script installs it in the output folder.

For a development build, stage the same project in a new folder and build it with the launcher.

```sh
python3 horizon/tools/package-sdk.py --stage /path/to/bmh-sdk-project
horizon-launcher native-build /path/to/bmh-sdk-project \
  --version nightly-2026-12-30-66610a2 --trust-native-code
```

Prepare the pinned Nightly's resources before the native build.
The launcher builds the mod against the published SDK and installs a separate version.
Use this version for BMH on the dedicated server and on each client.

## Test on a dedicated server

Give the test script the launcher's staged version folder and the prepared resources of its base Nightly.

```sh
python3 horizon/tools/test-dedicated.py --multiplayer \
  --launcher /path/to/horizon-launcher \
  --bin-dir /path/to/launcher/versions/native-66610a2-BUILD \
  --resources /path/to/prepared/resources/26.4.1 \
  --package horizon/build/bmh-1.10.0-horizon-26.4.1.hmod \
  --out horizon/build/test-results
```

The test starts a dedicated server on loopback with two offscreen Horizon clients.
It checks permissions, a totem in a pocket, per-player amulet state, and PvP.
It writes the server and client logs and the result of each check.

## Current differences

- A hopper cannot put a second Totem of Eternity in a container. A dropper can, and the mod puts the totem back in the dropper in the same tick. A hopper into a chest minecart, a hopper minecart or a chest boat is checked too. A hopper block does not pick up a second totem from the ground. A hopper minecart is not checked when it takes the item itself: it can take a second totem from the container above it or from the ground. For the container, Horizon's hooks do not name the minecart. For the ground, `hopper_pickup_item` does not run for a minecart.
- Horizon gives each mod one screen, and its id is the mod id. The amulet screens and the screen that holds the input during the journey share it (`sdk/src/screen.rs`).
- A pocket save uses Horizon's vanilla totem sprite during the activation animation.
- The package holds no Minecraft picture. The three totems, the filled Eternal Bundle and the Eternal tools hold parts of Minecraft pictures with other colors, so the player's game makes them at load time (`sdk/src/recolor.rs`, sprite source `bmh:recolor`). To change one, read "The pictures made at load time" in `horizon/content/NOTES.md`.
- The journey draws over the death screen and the HUD. Horizon's file loading and resource reload overlays use a different hook.
- The compass uses the local player's view. The constellation uses one color per triangle.
- The port reads the world's BMH rules file. A world without one imports the Java rule values from `data/minecraft/game_rules.dat`.
- The SDK has no call for the hardcore flag. The port reads it from the world's `level.dat`.
- Create New World shows "Balanced Hardcore: ON/OFF" under Allow Commands on the Game tab. The SDK does not tell a mod which tab is open, so the mod follows the tab bar clicks and the Ctrl (Cmd on macOS) tab keys. The window keeps the choice in `horizon-mod-data/bmh/new_world_choice.txt`. The single player server reads it when it opens a new world (game time 0) and writes the six rules into `bmh/rules.txt`. The button is not greyed in Hardcore or Debug, Re-Create starts it ON, and a tab picked with keyboard focus is not followed. See `docs/horizon/log/sdk-fix-ui.md`.
- Options > Mods > Config opens the SDK settings page with three sliders: the minimum and maximum respawn distance (steps of 1000 blocks) and the amulet points. A change writes `config/bmh-common.toml` at once. A minimum moved above the maximum moves the maximum too (the Java screen refuses to save instead).

## Publish

Follow the [Horizon publishing guide](https://playhorizon.dev/docs/publish-a-mod) for the SDK package.
Attach the checked `.hmod` to a GitHub release from the public BMH source repository.
Open a pull request to `horizon-rust/horizon-mods` with the asset link.
Add the version, filename, and SHA-256 to `mods/bmh.toml` as a `native-mod`.
