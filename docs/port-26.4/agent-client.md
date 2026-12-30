# Client port 26.1.2 to 26.4.1 (agent log)

Scope: `client/**`, the "client" list of `bmh.mixins.json`, client resources. All facts come from the decompiled
26.4.1 sources (`SCRATCH/src264`), the loader patches (Forge ref `26.4.1`, NeoForge branch `26.4.x`) and `javap` on the
Mojang client jar. `SCRATCH=/private/tmp/claude-501/s/327980319586/scratchpad`.
Compile script: `bash SCRATCH/client/cc.sh [javac args]` (whole common tree, own output folder).

## Step 1: baseline

`compile_check.sh 26.4.1` fails before any change. My files with errors: StarReadingRenderer, RitualHandRenderer,
RitualParticles, JourneyOverlay, JourneyCinematic, PointScreen, PointListScreen, PointSignal, ConfigScreen,
CreateWorldGameTabMixin, P_ItemInHandRitualMixin. Five more mixins compile but aim at a target that moved (step 3).

## Step 2: what changed in the game

- `Gui` holds the screen and the overlay: `minecraft.gui.screen()`, `setScreen`, `overlay()`, `setOverlay`. The title,
  the spyglass and `getGuiTicks` are in `Hud` (`minecraft.gui.hud`).
- `extractRenderState` and `extractBackground` take only the `GuiGraphicsExtractor`. `Overlay.isPauseScreen` is `isPausing`.
- An overlay has `update(DeltaTracker)`, called once per frame before the extraction (`Minecraft.renderFrame`).
- GUI elements name a `GuiPipeline`, not a `RenderPipeline`.
- `GameRenderer`: `mainCamera()`, `gameRenderState()`. `PoseStack.rotateDegrees(axis, degrees)`. `Math.clamp`, not `Mth.clamp`.
- `SoundEvents.AMETHYST_CLUSTER_BREAK` is `AMETHYST_CLUSTER.breakSound()`, an `Optional<Holder<SoundEvent>>`.
- The sky draws in one open render pass (`com.mojang.renderpearl`). A second pass cannot open inside it.
- First person hands: `FirstPersonHandsAndItemsRenderer.submitArmWithItem`, from an extracted state.
- `RangeSelectItemModelProperties` has no id map: it fills a client registry in `bootstrap(WritableRegistry)`.

## Step 3: ported files

- `StarReadingRenderer`: draws into the given pass. Transient vertex upload, pipeline compiled for `activeSubpass()`.
  The pipeline mirrors vanilla's STARS (globals snippet, same blend, cull on, no depth), with `core/position_color`.
- `RitualHandRenderer`: resolves its own `ItemStackRenderState` for the FIXED display, as `renderItem` did on 26.1.2.
- `JourneyOverlay`: the timeline moved to `update`, where vanilla's `LoadingOverlay` also removes itself. The drawing
  stays in `extractRenderState`. The dissolve computes the art size itself.
- `JourneyCinematic`, `PointSignal`, `PointScreen`, `PointListScreen`, `ConfigScreen`, `RitualParticles`: renames only.
- Read, no code change: `AmuletCompass` (same maths as `CompassAngleState`), `StarField` (same lines as `buildStars`),
  `RitualGlow`, `JourneyMusic`, `StarChain`, `StarTrace`. `data/minecraft/timeline/day.json` has the same star tracks.

## Step 4: mixin targets (source, javap descriptor, both patch sets)

- `CreateWorldGameTabMixin`: `CreateWorldScreen$GameTab.<init>(CreateWorldScreen)`. `GridLayoutTab` lost its title
  constructor. The loaders do not patch the tab.
- `D_LevelRendererSkyMixin`: `SkyRenderer.renderStars(RenderPass, float, PoseStack)`. No loader patches the class.
  NeoForge skips `SkyRenderer.render` only for a custom skybox.
- `F_GuiTitleMixin`: `Hud.setTitle(Component)`. The packet handler calls it. Not in the patches.
- `F_LocalPlayerRespawnMixin`: `LocalPlayer.respawn()`, unchanged. The patches do not touch it.
- `F_MinecraftOverlayMixin`: `Gui.setOverlay(Overlay)`. The patches do not touch it.
- `F_MusicManagerAccessor`: `MusicManager.currentMusic` (SoundInstance). NeoForge patches `tick` only.
- `F_SoundInstanceVolumeAccessor`: `AbstractSoundInstance.volume` (float). No patch.
- `I_ClientPacketListenerTotemMixin`: static `ClientPacketListener.findTotem(Player)`. The patches do not touch it.
- `K_GuiSpyglassMixin`: `Hud.extractSpyglassOverlay(GuiGraphicsExtractor, float)`. NeoForge changes only its texture.
  Forge (`ForgeLayeredDraw`) and NeoForge (layer CAMERA_OVERLAYS) both reach it through `extractCameraOverlays`.
- `M_RangeSelectPropertiesMixin`: `RangeSelectItemModelProperties.bootstrap(WritableRegistry)`, at the tail. The
  registry freezes only after every bootstrap. No loader patches the class.
- `P_ItemInHandRitualMixin`: `FirstPersonHandsAndItemsRenderer.submitArmWithItem` (11 parameters). Both loaders keep the
  signature and call it after their hand event.

## Step 5: resources

`items/*.json`, `models/item/*.json`: no change. Vanilla's own `compass`, `trident`, `bundle` definitions and the
`handheld` and `generated` models are the same on both versions.

## Step 6: checks

`cc.sh -XDshould-stop.ifError=FLOW` and `cc.sh -Xlint:all`: exit 0 on the whole common tree (it includes the
coordinator's changes). No game was started: nothing here proves a look or that a mixin applies.

## For the coordinator

1. `ClientCompat_26.4.java` (yours, seen in the tree) must use `mc.gameRenderer.mainRenderTarget()`,
   `mc.gui.overlay()` and `mc.gui.hud.isHidden()`: the 26.1 names are gone. I did not review or compile it.
2. No loader module needs a change for this port: no access widener, no loader hook, same mixin class names.
3. CLAUDE.md for the branch: the names of step 2 replace `Gui.extractSpyglassOverlay`, `ItemInHandRenderer` and
   `RangeSelectItemModelProperties`' id map.
4. Older than this port: `textures/item/totem_of_eternity.png.mcmeta` says `"frame"`, but vanilla reads `"frames"`.
   The per-frame times in it are ignored, on 26.4.1 at least. Not changed, because it would change the look.
