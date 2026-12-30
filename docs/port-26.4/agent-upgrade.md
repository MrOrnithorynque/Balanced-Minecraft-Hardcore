# Upgrade test 26.1.2 -> 26.4.1 (agent-upgrade)

1. (2026-12-30 15:49) New tree: this worktree at 26adf7d. Old tree: .claude/worktrees/upgrade-26.1 at origin/mc-26.1 a8b02bb.
2. Hook written in /private/tmp/claude-501/s/327980319586/scratchpad/upg-hook/ (UpgradeHook.java, run.sh). Port 25678. run.sh <loader> [old new control].
3. (2026-12-30 16:01) Fabric done: old 5/5, new 34/34, control 1/20 (only the default rule passes, as expected). World DataVersion 4790 -> 5141. Forge and NeoForge running.
4. (2026-12-30 16:07) Forge and NeoForge done: old 5/5, new 34/34, control 1/20 each. Hooks removed, old worktree removed. Nothing lost. Only upgrade warning: NeoForge "version differences neoforge 26.1.2.126 -> 26.4.1.7-beta".
