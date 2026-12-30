# agent-network: real client against a dedicated server, 26.4.1 (906bbed)

1. Worktree detached at 906bbed. Output: /private/tmp/claude-501/s/327980319586/scratchpad/verify/network/<loader>/.
2. Temporary hook (never committed): network/hook/NetSmoke.java reads commands from <loader>/cmd.txt; network/hook/session.sh <loader> boots server (25688) and client (game dir run-client) under the lib.sh locks.
3. Fabric session run, all steps played (logs in network/fabric/). No encode/decode error; the control (oversized command packet) gave EncoderException + disconnect.
4. Fabric finding: /give of an Eternal Item leaves a permanent ghost item entity (PickupDelay 32767, Age -32768); control netherite_sword leaves none. G_ItemEntityMixin overrides the age of vanilla's fake item.
5. Scenario fixes before the next loaders: Echo Sense needs ores of one family, Echo Strike needs hostile mobs. 16:45

6. Forge: full scenario run. All parts pass. The /give ghost item reproduces (PickupDelay 32767, Age -32768).
7. NeoForge: full scenario run. All parts pass. The ghost item reproduces.
8. Fabric: second run for Echo Sense and Echo Strike (both pass). The ghost item is still there after 30 s and after a rejoin.
9. Cleanup: run-client folders removed, server lock and Gradle slots free, ports 25688 and 25788 free. Final report sent to the caller.
