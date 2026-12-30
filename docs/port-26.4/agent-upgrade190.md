# Upgrade test 1.9.0 (tag mc-26.1.2-v1.9.0) -> 26.4.1 (906bbed), agent-upgrade190

1. (2026-12-30 16:26) New tree: this worktree at 906bbed. Old tree: .claude/worktrees/upgrade-190 at the tag (dbb60d2). Tool copied to /private/tmp/claude-501/s/327980319586/scratchpad/upg19 (run.sh <loader> [old new control], Newer_old/new.java for the features 1.9.0 lacks). Logs /private/tmp/claude-501/s/327980319586/scratchpad/verify/upgrade190. Port 25678.
2. Ran run.sh fabric, forge, neoforge. Each loader: old 7/7, new 36/36, control 3/20 (the 3 passes are true on a fresh world: default rule, no homecoming record, advancement tab loaded). World DataVersion after upgrade: 5141. Summaries: summary-<loader>.txt in the log folder.
3. (2026-12-30 16:31) Checked the ERROR/WARN lines. Only upgrade line: NeoForge "version differences neoforge 26.1.2.126 -> 26.4.1.7-beta". Hooks removed (git status: this file only), old tree removed, port 25678 free. Nothing lost.
