# Port of BMH from Minecraft 26.1.2 to 26.2

Running log of the port. Branch `mc-26.2`, from the local branch `release/1.10.0-mc-26.1` (`release: 1.10.0`, 2e48c29:
`origin/mc-26.1` did not hold it yet). Local only: nothing pushed, tagged or published.

## Measure (2026-12-30)

| Fact | Value | Source |
|---|---|---|
| Java | 25 | Mojang version JSON, `javaVersion.majorVersion` |
| Mappings | none, the game ships unobfuscated | same, only `client` and `server` downloads |
| Protocol | 776. Resource pack 88.0, data pack 107.1 | `version.json` in the client jar |
| Patch releases | none (26.2 only) | `version_manifest_v2.json` |
| Forge | 26.2-65.1.11 | `maven.minecraftforge.net` metadata |
| NeoForge | 26.2.0.95 | `maven.neoforged.net` metadata |
| NeoForm | 26.2-2 | same |
| Fabric | Loader 0.20.1, API 0.161.2+26.2 | `meta.fabricmc.net`, `maven.fabricmc.net` |
| Mod Menu | 20.0.5 | Modrinth API |
| Gradle and plugins | as `mc-26.4`: Gradle 9.9.4, Loom 1.20.2, ForgeGradle 7.0.42, ModDevGradle 2.0.152 | `mc-26.4` |

javac of the 26.1 `common/src/main/java` against the 26.2 client jar: 46 errors in 7 files (`JourneyOverlay` 14,
`StarReadingRenderer` 13, `JourneyCinematic` 6, `EchoSenseHandler` 6, `PointSignal` 5, `RitualParticles` 1,
`ConfigScreen` 1). `compile_check.sh` prints the first 6 errors only.

## What changed from 26.1

- The screen and the overlay moved from `Minecraft` to `Gui` (`gui.screen()`, `gui.setScreen`, `gui.overlay()`,
  `gui.setOverlay`). The title, the spyglass and `getGuiTicks` moved to the new class `Hud`. Mixins
  `F_GuiTitleMixin` and `K_GuiSpyglassMixin` target `Hud`, `F_MinecraftOverlayMixin` targets `Gui`.
- `Overlay.isPauseScreen` is `isPausing`. `Screen.isPauseScreen` stays.
- `GameRenderer.getMainCamera()` is `mainCamera()`, `Minecraft.getMainRenderTarget()` is `gameRenderer.mainRenderTarget()`.
- The render pipeline builder takes bind group layouts, a vertex binding and a primitive topology. The star reading
  uploads its vertices to transient memory and still opens its own render pass.
- `ItemInHandRenderer.renderArmWithItem` is `submitArmWithItem`, with the same parameters. javac cannot see this:
  the mixin target is a string.
- The vanilla ore block tags are in `BlockItemTags`, the entity type constants in `EntityTypes`.
- No change: `Commands` constructor, range select item properties, screen method signatures.

Every mixin target name was found in the vanilla sources and in the Forge and NeoForge patched sources.

## Verification (2026-12-30, on this Mac)

| Check | Forge | Fabric | NeoForge |
|---|---|---|---|
| `gradlew build`, `jarcheck.py` (178/178) | ok | ok | ok |
| Dedicated server boot (`branch.sh`) | ok | ok | ok |
| Quick-play client, 9 screenshots, no BMH error | ok | ok | ok |
| Server self-tests (`selftest.sh`) | 260/260 | 260/260 | 260/260 |
| Real death (`death_client.sh`): first position after respawn is the far place, the journey overlay goes away | ok | ok | ok |

The first self-test run was 254/255, 254/255 and 253/255. Both causes were in the test harness, not in the mod:
the mock husk was not made in Peaceful, and the worn-out axe check counted health that the golem lost before the hit.

Not verified:
- The bot checks: minecraft-data has no 26.2 data.
- A server and a client that send real packets over a network, and two players.
- Looks and feel by a person. An agent looked at one screenshot each of the sky, the sword and the ritual.

## Release checks (2026-12-30)

### Production servers (`prod_server.sh`)

The release jar of each loader, alone in `mods/` (with Fabric API on Fabric), on a server from the official installer.
There is no bot data for 26.2, so this is a boot only: the server starts, the mixins apply, BMH loads.

| Forge | NeoForge | Fabric |
|---|---|---|
| up, 0 mixin errors | up, 0 mixin errors | up, 0 mixin errors |

### A 26.1.2 world opens on 26.2

Self-test based, no bots, on Gradle dev servers. The old mod makes a world: the released 1.9.0 (tag
`mc-26.1.2-v1.9.0`) and the 1.10.0 release commit (2e48c29). Each world then opens on 26.2 with the same loader.

The old world holds 15 stacks (inventory, ender chest, chest, ground), two amulet points (z = 0 and an accent),
changed vanilla and BMH game rules, a death statistic, a position and, from 1.10.0, a homecoming record and the
advancements. The new server compares all of it, then uses it: `/bmh` renames a point, the amulet reads the stars,
the anvil wakes the totem, the sword hits, the Totem of Eternity saves, a distant respawn keeps the Eternal Items.

| Loader | old world made | from 1.9.0 | from 1.10.0 | control: fresh world |
|---|---|---|---|---|
| Forge | 5/5, 5/5 | 37/38 | 37/38 | 8/38 |
| Fabric | 5/5, 5/5 | 37/38 | 37/38 | 8/38 |
| NeoForge | 5/5, 5/5 | 37/38 | 37/38 | 8/38 |

The one failed check is a bug of the test, not of the mod: the snapshot has 28 keys and the test asked for 30.
The control opens a fresh world with only the snapshot of the old one. Every check on carried state fails there. The
checks that still pass are true on any new world (default rules, a new respawn).

Not covered: an upgrade on production servers, worlds from 26.1 and 26.1.1, a player in the Nether or the End, two
players, and a move from 26.2 to 26.3.
