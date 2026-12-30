# Agent hooks: verify-loaders test harness on Minecraft 26.4.1

Log of the harness port. A fresh agent can resume from this file.
Worktree: `/Users/louisobenicherousse/Projects/Balanced-Minecraft-Hardcore/.claude/worktrees/mc-26.4` (branch `mc-26.4`).
Scope: `.claude/skills/verify-loaders/` only. Method copied from `docs/port-26/agent-hooks.md`.
Scratch (may be wiped): `/private/tmp/claude-501/s/327980319586/scratchpad/hooks/` holds `hc.sh` (all sources, harness errors only),
`server.sh` (self-test hook) and `client.sh` (client hooks).

## Step 1: measure (2026-12-30)
First compile of the hooks with the 26.1 copies failed on: the triggers package, `Blocks.RED_BED`, `EntityType.IRON_GOLEM`
and `HUSK`, `mc.screen`, `mc.getOverlay()`, `mc.options.hideGui`, `mc.getMainRenderTarget()`.

## Step 2: hooks (done)
- New `MockPlayers_26.4.java` and `ClientCompat_26.4.java`. Picked for 26.4 and later. 26.1 to 26.3 keep the 26.1 copies.
  The `case` blocks are in `selftest.sh`, `compile_check.sh` (two) and `lib.sh`: change them together.
- New helpers in every `MockPlayers` copy: `redBed()`, `triggerTick(player)` (used by `SleepTest` and `AdvancementTest`).
- New helpers in every `ClientCompat` copy: `screen(mc)`, `overlay(mc)`, `hideHud(mc, hidden)` (used by `SmokeClient` and
  `death/JourneySmoke`).

## Step 3: bots (done)
`has_bot_data` and `no_bot_word` in `lib.sh`. 26.2 and later: no bot. `branch.sh` keeps the server boot and the client and
writes `bots=skipped (no bot data for 26.4)`. `prod_server.sh` boots only. `server_only.sh`, `upgrade.sh`,
`cross_upgrade.sh` stop with the word. `fabric_bot_hook` does nothing there. `matrix.sh` needed no change.
`branches.txt` has the `mc-26.4` line (without a push, run `matrix.sh` with `BMH_LOCAL=1`).

## Step 4: checks
- `server.sh` (common without client classes, plus self-test hook, 26.4.1): `exit=0 errors=0 classes=88`.
- `client.sh` (client hooks, 26.4.1): `exit=0 errors=0 classes=6`.
- `BMH_TREE=<origin/mc-26.1 tree> compile_check.sh --selftest --client 26.1.2`: `26.1.2: OK (131 classes)`.
- `compile_check.sh --selftest --client 26.4.1` on this tree: fails in `common/.../client` only (the client port is in progress).
- 1.20.x and 1.21.1 copies: not compiled. The Loom jars are not in the Gradle cache on this machine.
- `fabric-registry-sync-v0` 8.1.17 still has `RegistrySyncManager.areAllRegistriesOptional(Map)`.
- Not run: any server, client or Gradle. `bash -n` passes on every script.

## Left to do
- After the client port: `compile_check.sh --selftest --client 26.4.1`, then `selftest.sh --local=<tree> 26.4.1 <label>`.
- Before a release: the 1.x copies need one `compile_check.sh --selftest --client` run with their Loom jars.

## For the coordinator
- `.claude/CLAUDE.md` still describes the 26.1 harness only: add the 26.4 row and the "no bot data" rule.
- On 26.4 no bot runs, so the bot-only features (Echo Sense, Echo Strike, totem nerf, anvil awakening, amulet scenario)
  have no automatic check there.
