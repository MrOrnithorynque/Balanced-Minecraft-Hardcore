package github.mrornithorynque.bmh.selftest;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import github.mrornithorynque.bmh.init.ItemInit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/**
 * The star reading of the Navigator's Amulet: refused by day, in rain and under a roof, three charges a night with a
 * cooldown between two readings, and a refill at the next night. The reading with no point goes to the world spawn.
 */
final class AmuletReadingTest implements SelfTest.Test {

    @Override
    public String name() {
        return "amulet reading";
    }

    @Override
    public void start(SelfTest.Ctx ctx) {
        long before = MockPlayers.dayTime(ctx.level);
        ctx.rule(MockPlayers.advanceTimeRule(), false);
        ctx.level.setRainLevel(0);
        MockPlayers.setDayTime(ctx.server, 6000);
        ServerPlayer player = ctx.player("bmh-read", 0, 0);
        player.getInventory().setItem(0, new ItemStack(ItemInit.NAVIGATOR_AMULET.get()));
        MockPlayers.select(player, 0);

        ctx.later(10, () -> {
            Inbox day = use(ctx, player);
            ctx.check("by day the stars are hidden", day.overlay("bmh.amulet.hidden.day"), "action bar " + day.overlays);
            ctx.check("by day nothing is spent or written", !data(ctx, player).contains("bmh_reading")
                    && !data(ctx, player).contains("bmh_starlight"), data(ctx, player));
            MockPlayers.setDayTime(ctx.server, 18000);
            ctx.later(10, () -> night(ctx, player, before));
        });
    }

    private static void night(SelfTest.Ctx ctx, ServerPlayer player, long before) {
        Inbox first = use(ctx, player);
        String data = data(ctx, player);
        ctx.check("at night a reading shows on the action bar", first.overlay("bmh.amulet.reading"), "action bar " + first.overlays);
        ctx.check("a reading spends one charge and writes the night", number(data, "bmh_starlight") == 2
                && number(data, "bmh_night") == 1, data);
        ctx.check("with no point the reading goes to the world spawn alone", number(data, "spawn") == 0
                && data.contains("names:[\"\"]") && data.matches("(?s).*azimuths:\\[[-0-9.]+f\\].*") && data.contains("time:"), data);

        ctx.later(3, () -> {
            Inbox again = use(ctx, player);
            ctx.check("a second use during the cooldown does nothing", again.overlays.isEmpty()
                    && number(data(ctx, player), "bmh_starlight") == 2, "action bar " + again.overlays + ", " + data(ctx, player));
        });
        ctx.later(50, () -> {
            use(ctx, player);
            ctx.check("after the cooldown the second reading leaves 1 charge", number(data(ctx, player), "bmh_starlight") == 1,
                    data(ctx, player));
        });
        ctx.later(100, () -> {
            use(ctx, player);
            ctx.check("the third reading leaves 0 charges", number(data(ctx, player), "bmh_starlight") == 0, data(ctx, player));
        });
        ctx.later(150, () -> {
            Inbox empty = use(ctx, player);
            ctx.check("with no charge the player is told so", empty.overlay("bmh.amulet.empty")
                    && number(data(ctx, player), "bmh_starlight") == 0, "action bar " + empty.overlays);
            MockPlayers.setDayTime(ctx.server, 18000 + 24000);
            ctx.later(25, () -> weather(ctx, player, before));
        });
    }

    private static void weather(SelfTest.Ctx ctx, ServerPlayer player, long before) {
        String data = data(ctx, player);
        ctx.check("the next night gives the 3 charges back", number(data, "bmh_starlight") == 3 && number(data, "bmh_night") == 2,
                data);

        ctx.level.setRainLevel(1);
        Inbox rain = use(ctx, player);
        ctx.check("in rain the stars are hidden", rain.overlay("bmh.amulet.hidden.rain")
                && number(data(ctx, player), "bmh_starlight") == 3, "action bar " + rain.overlays);
        ctx.level.setRainLevel(0);

        BlockPos roof = ctx.live(player).blockPosition().above(2);
        ctx.level.setBlockAndUpdate(roof, Blocks.STONE.defaultBlockState());
        ctx.later(20, () -> {
            Inbox hidden = use(ctx, player);
            ctx.check("under a roof the stars are hidden", hidden.overlay("bmh.amulet.hidden.roof")
                    && number(data(ctx, player), "bmh_starlight") == 3, "action bar " + hidden.overlays);
            ctx.level.setBlockAndUpdate(roof, Blocks.AIR.defaultBlockState());
            ctx.later(20, () -> {
                Inbox open = use(ctx, player);
                ctx.check("control: with no roof and no rain the same spot reads", open.overlay("bmh.amulet.reading")
                        && number(data(ctx, player), "bmh_starlight") == 2, "action bar " + open.overlays);
                MockPlayers.setDayTime(ctx.server, before);
            });
        });
    }

    private static Inbox use(SelfTest.Ctx ctx, ServerPlayer player) {
        ServerPlayer now = ctx.live(player);
        MockPlayers.sent(now);
        now.gameMode.useItem(now, ctx.level, now.getMainHandItem(), InteractionHand.MAIN_HAND);
        return Inbox.read(now);
    }

    private static String data(SelfTest.Ctx ctx, ServerPlayer player) {
        return MockPlayers.customDataText(ctx.live(player).getMainHandItem());
    }

    /** The whole number after "name:" in the SNBT text, or -1. */
    private static long number(String data, String name) {
        Matcher matcher = Pattern.compile("\\b" + name + ":\\s*(\\d+)").matcher(data);
        return matcher.find() ? Long.parseLong(matcher.group(1)) : -1;
    }
}
