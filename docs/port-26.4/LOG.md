# Port of BMH from Minecraft 26.1.2 to 26.4.1

Running log of the port. A fresh agent must be able to resume from this file alone.
Worktree: `/Users/louisobenicherousse/Projects/Balanced-Minecraft-Hardcore/.claude/worktrees/mc-26.4`.
Branch: `mc-26.4`, from `origin/mc-26.1` at a8b02bb (1.9.0 plus the unreleased 1.10.0 features).
Scratch (not in git, may be wiped): `SCRATCH=/private/tmp/claude-501/s/327980319586/scratchpad`.
Rules: no push, no tag, no release, no other branch.

## Step 1: measure (2026-12-30)

| Fact | Value | Source |
|---|---|---|
| Latest Minecraft release | 26.4.1 (2026-12-17) | Mojang `version_manifest_v2.json` |
| Java | 25 | `SCRATCH/facts/ver-26.4.1.json` |
| Mappings | none, the game ships unobfuscated | same, only `client` and `server` downloads |
| Protocol | 779. Resource pack 104, data pack 129 | `version.json` in the client jar |
| Forge | 26.4.1-68.0.4 (26.4 has 67.x, another major) | `maven.minecraftforge.net` metadata |
| NeoForge | 26.4.1.7-beta, only beta builds exist for 26.4.x | `maven.neoforged.net` metadata |
| NeoForm | 26.4.1-1 | same |
| Fabric | Loader 0.20.1, API 0.170.1+26.4.1 | `meta.fabricmc.net`, `maven.fabricmc.net` |
| Mod Menu | 22.0.0-rc.3 (beta) | Modrinth API |
| Gradle and plugins | Gradle 9.9.4, Loom 1.20.2, ForgeGradle 7.0.42, ModDevGradle 2.0.152 | FabricMC/fabric-example-mod `26.4.1`, NeoForgeMDKs, Forge `26.4.1` MDK |

## Step 2: build (done)

`sh ./gradlew projects` with JDK 25: BUILD SUCCESSFUL in 2m 51s (`SCRATCH/logs/g1-projects.log`).

First compile of `common` (`SCRATCH/logs/g2-common.log`): errors in `StarReadingRenderer`, `RitualHandRenderer`,
`JourneyOverlay`, `P_ItemInHandRitualMixin`, `EternalAxeItem`, `ItemInit`, `E_PlayerAttackMixin`,
`RespawnPositionHandler`, `J_CommandsMixin`, `CreateWorldGameTabMixin`, `BMHGameRules`, `EternalBundleItem`.
This is a lower bound: javac stops some checks after resolution errors.

Decompiled 26.4.1 sources: `SCRATCH/src264` (from `common/build/moddev/artifacts/vanilla-26.4.1-1-sources.jar`).

## Step 3: port

- Agent `port-client` (Opus, log `agent-client.md`): `client/**` and the client mixins.
- Coordinator (this log): items, init, handlers, game rules, server mixins, loader modules, build.

Coordinator and agent `port-client` finished the port: `agent-client.md` has one line per client mixin,
`agent-hooks.md` covers the verify hooks. The server mixin targets were checked in the Forge and NeoForge patched
sources. NeoForge renames `ModConfig.Type.COMMON` to `LOCAL` (the file stays `bmh-common.toml`).

## Step 4: verify (2026-12-30)

First matrix at 99511f0: build and jars OK, no server booted on any loader.
`UnsupportedOperationException: Invalid argument type: string()`: 26.4 refuses a plain Brigadier argument type in the
command tree. `AmuletPointCommand` now uses vanilla's `StringArgument` and `IntegerArgument` (3334c9e).
javac and jarcheck cannot see this: only a boot does.

One self-test then failed (`advancements / no exception`): 26.4 makes no monster in Peaceful, and another part of the
same test sets Peaceful. The 26.4 mock husk now skips the check (c1bb8b0).

Matrix at c1bb8b0, verbatim:
`26.4.1 c1bb8b0 build=ok jars=178/178 | forge up=1 bots=skipped (no bot data for 26.4) srvErr=0 tag=1 client=1 shots=9 cliErr=0 | fabric up=1 bots=skipped (no bot data for 26.4) srvErr=0 tag=1 client=1 shots=9 cliErr=0 | neoforge up=1 bots=skipped (no bot data for 26.4) srvErr=0 tag=1 client=1 shots=9 cliErr=0`
`26.4.1 c1bb8b0 selftest | forge up=1 selftest=133/133 end=1 fail=0 | fabric up=1 selftest=133/133 end=1 fail=0 | neoforge up=1 selftest=133/133 end=1 fail=0`

Real death (`death_client.sh`), each loader: the first position packet after the respawn packet is the far place
(fabric 10866,-60,2324, forge 10061,-60,4717, neoforge 11111,-60,-54), the journey overlay ends, the player is alive.

Production servers (official installers, the built jars in mods/), `up=1 mixinErrors=0` on all six:
26.4.1 with Forge 68.0.4, NeoForge 26.4.1.7-beta, Fabric Loader 0.20.1 and API 0.170.1+26.4.1;
26.4 with Forge 67.0.8, NeoForge 26.4.0.34-beta, Fabric Loader 0.20.1 and API 0.169.4+26.4. Boot only, no bot.

## Step 5: the gaps of step 4 (2026-12-30)

Three agents, one log each in this folder.
- `agent-gameplay.md`: 121 new self-test checks for what the bots covered. 254/254 on Forge, Fabric and NeoForge. No mod bug.
- `agent-screens.md`: the Create World button, the config screen, the point screens, the spyglass name and the Eternal tooltips work on the three loaders.
- `agent-upgrade.md`: a world made with `origin/mc-26.1` (a8b02bb) opened on 26.4.1 keeps everything, 34/34 on the three loaders; a fresh world fails 19 of 20 carry-over checks.

Seen, not from this port: no mod icon in Mod Menu (Fabric); a worn-out axe still shows the full attack damage line.

## Step 6: world from 1.9.0, real multiplayer, one bug (2026-12-30)

- `agent-upgrade190.md`: a world made with the tag `mc-26.1.2-v1.9.0` opens on 26.4.1 with nothing lost, 36/36 on the three
  loaders. On first join, such a player completes 7 BMH advancements at once, because they already hold the items.
- `agent-network.md`: a real client on a dedicated server, per loader: no multiplayer-only breakage.
- Bug found there, present in the released versions: `/give` of an Eternal Item left the fake item of its animation on
  the ground for ever. `G_ItemEntityMixin` gave it an unlimited lifetime. Fixed on this branch only; `GroundItemTest`
  had hidden it (it used `makeFakeItem` to age items). Red 255/256 before the fix, green 256/256 on the three loaders after.

## Not verified

- Two players at once, a server far away (latency), `online-mode=true`.
- The published 1.9.0 jar itself (the old side was built from its tag).
- The verify hook changes to the 1.x copies were not compiled.
- Looks and feel judged by a human.

## Left for the release

- Port the `/give` fix of `G_ItemEntityMixin` to every branch.
- Port `.claude/` and `CHANGELOG.md` to every other branch, and compile the hooks there. The new self-tests need helpers in the four other `MockPlayers` copies.
- Bump `mod_version` to 1.10.0, push `mc-26.4`, tag `mc-26.4.1-v1.10.0`, publish.
- Existing bug, not from this port: `totem_of_eternity.png.mcmeta` has the key `frame`, vanilla reads `frames`.
