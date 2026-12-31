package github.mrornithorynque.bmh.selftest;

import java.util.List;

/** THROWAWAY (see selftest.sh): every feature test, in the order SelfTest runs them. GateTest first, always. */
final class Tests {

    static final List<SelfTest.Test> ALL = List.of(
            new GateTest(),
            new RecipeSetTest(),
            new OneEternalPerTypeTest(),
            new DeathKeepTest(),
            new RespawnTest(),
            new HomecomingTest(),
            new SleepTest(),
            new CoordinatesTest(),
            new AxeSmashTest(),
            new MenuTest(),
            new EternalWearTest(),
            new AdvancementTest(),
            new TotemNerfTest(),
            new EternityTotemTest(),
            new ContainerTotemTest(),
            new TotemAnvilTest(),
            new MoonRitualTest(),
            new GroundItemTest(),
            new EchoStrikeTest(),
            new EchoSenseTest(),
            new AmuletReadingTest(),
            new AmuletPointsTest(),
            new AmuletCommandTest(),
            new ItemSetTest());

    private Tests() {
    }
}
