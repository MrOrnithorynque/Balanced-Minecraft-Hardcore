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
