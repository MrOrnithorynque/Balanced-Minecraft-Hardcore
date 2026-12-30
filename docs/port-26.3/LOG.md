# Port of BMH from Minecraft 26.2 to 26.3

Running log of the port. Branch `mc-26.3`, from `mc-26.2` (see `docs/port-26.2/LOG.md`). Local only: nothing pushed,
tagged or published.

## Measure (2026-12-30)

| Fact | Value | Source |
|---|---|---|
| Java | 25 | Mojang version JSON |
| Mappings | none | same |
| Protocol | 777. Resource pack 97.1, data pack 121.0 | `version.json` in the client jar |
| Patch releases | none (26.3 only) | `version_manifest_v2.json` |
| Forge | 26.3-66.1.14 | `maven.minecraftforge.net` metadata |
| NeoForge | 26.3.0.119 | `maven.neoforged.net` metadata |
| NeoForm | 26.3-2 | same |
| Fabric | Loader 0.20.1, API 0.170.0+26.3 | `meta.fabricmc.net`, `maven.fabricmc.net` |
| Mod Menu | 21.0.3 | Modrinth API |

javac of the 26.1 `common/src/main/java` against the 26.3 client jar: 88 errors in 17 files. The 26.2 port left 48.

## What changed from 26.2

Most of it is what `mc-26.4` also has, so these files come from `mc-26.4`:
- The graphics API moved to `com.mojang.renderpearl`. `SkyRenderer.renderStars` takes the open sky render pass, so
  `D_LevelRendererSkyMixin` passes it on and the star reading draws into it.
- `ItemInHandRenderer` is `FirstPersonHandsAndItemsRenderer`. `PoseStack.mulPose` no longer takes a `Quaternionf`.
- `AxeItem` is gone: `EternalAxeItem` is an `Item` with `properties.axe(...)`.
- `drop` takes a `Prediction`. `BundleContents.Mutable` changed.
- NeoForge renames `ModConfig.Type.COMMON` to `LOCAL`. BMH names the file, so it stays `bmh-common.toml`.

Differences from `mc-26.4` (keep the 26.2 code):
- `Commands` keeps its constructor, and the screens and the overlay keep their 26.1 method signatures.
- Brigadier argument types are still accepted in the command tree (`ArgumentTypeInfos` registers `brigadier:string`).
- The star pipeline is compiled with `getCompiledPipeline(pipeline)` (no subpass argument).

The 26.2 test hooks (`MockPlayers_26.2`, `ClientCompat_26.2`) compile on 26.3 unchanged.

Every mixin target name was found in the vanilla sources and in the Forge and NeoForge patched sources.

## Verification (2026-12-30, on this Mac)

| Check | Forge | Fabric | NeoForge |
|---|---|---|---|
| `gradlew build`, `jarcheck.py` (178/178) | ok | ok | ok |
| Dedicated server boot (`branch.sh`) | ok | ok | ok |
| Quick-play client, 9 screenshots, no BMH error | ok | ok | ok |
| Server self-tests (`selftest.sh`) | 260/260 | 260/260 | 260/260 |
| Real death (`death_client.sh`): first position after respawn is the far place, the journey overlay goes away | ok | ok | ok |

Not verified:
- The bot checks: minecraft-data has no 26.3 data.
- The jars on production servers (`prod_server.sh`).
- The upgrade of a 26.1 world (`cross_upgrade.sh` needs the bots).
- A server and a client that send real packets over a network, and two players.
- Looks and feel by a person. An agent looked at one screenshot each of the sky, the sword and the ritual.
