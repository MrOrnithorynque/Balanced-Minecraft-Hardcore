# Gameplay self-tests on 26.4.1 (agent-gameplay)

Running log. A fresh agent must be able to resume from this file alone.
Tree: this worktree, detached at 26adf7d (tip of mc-26.4). Nothing is committed or pushed.
Task: write server self-tests for every mineflayer bot check that no self-test covers (bots have no 26.4 data),
add them to Tests.ALL, run them on forge, fabric and neoforge. Never change mod code. A red check caused by the mod
is the finding to report.

Run: `JAVA_HOME=/opt/homebrew/opt/openjdk@25 BMH_SELFTEST_PORT=25648 BMH_VERIFY_OUT=/private/tmp/claude-501/s/327980319586/scratchpad/verify/gameplay bash <tree>/.claude/skills/verify-loaders/scripts/selftest.sh --local=<tree> 26.4.1 gameplay [fabric]`

## Steps
1. Read CLAUDE.md, the skill, the bots, the existing self-tests and the handlers. Done.
2. Plan: new classes TotemNerfTest, EternityTotemTest, ContainerTotemTest, TotemAnvilTest, MoonRitualTest,
   GroundItemTest, EchoStrikeTest, EchoSenseTest, AmuletReadingTest, AmuletPointsTest, AmuletCommandTest.
   Version-specific calls go in MockPlayers_26.4.java only.
3. Wrote the 11 test classes, Inbox.java, the 26.4 mock helpers. compile_check --selftest 26.4.1 OK. Next: fabric run.
4. First fabric run: 240/243. 3 FAIL in amulet command: mock bug (command spam counter, mock disconnected). Fixed in the mock helper. Next: run all three loaders.
5. Three loaders 243/243 (forge, fabric, neoforge). Added ItemSetTest (the bot gives every item). Rerun all three.
6. Final run, three loaders: forge, fabric, neoforge 254/254 end=1 fail=0, exit 0. No mod bug found. Nothing committed.
   Still open: the helpers in the other MockPlayers copies (hurt, cow, customDataText, overlayText, chatText, command,
   dayTime, setDayTime, advanceTimeRule, swapWithHotbar, rejoin), and the docs that list the self-tests (SKILL.md table).
