package github.mrornithorynque.bmh.selftest;

import github.mrornithorynque.bmh.handlers.MoonRitualHandler;
import github.mrornithorynque.bmh.init.ItemInit;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * The moon ritual of the Dormant Totem. At 18000 the moon is straight up. A held use of 300 ticks wakes the totem for
 * 30 levels. A release, a look away, damage or no level left end it: the totem stays dormant and the drained levels stay
 * gone. By day, or with a look at the horizon, the ritual does not start.
 */
final class MoonRitualTest implements SelfTest.Test {

    @Override
    public String name() {
        return "moon ritual";
    }

    @Override
    public void start(SelfTest.Ctx ctx) {
        long before = MockPlayers.dayTime(ctx.level);
        ctx.rule(MockPlayers.advanceTimeRule(), false);
        ctx.level.setRainLevel(0);
        MockPlayers.setDayTime(ctx.server, 6000);

        ServerPlayer day = holder(ctx, "bmh-moon-day", -20, 40);
        ctx.later(10, () -> {
            use(ctx, day, true);
            ServerPlayer d = ctx.live(day);
            Inbox inbox = Inbox.read(d);
            ctx.check("by day the ritual does not start", !d.isUsingItem() && d.experienceLevel == 40
                    && inbox.overlay("bmh.ritual.hidden.day"), "using " + d.isUsingItem() + ", action bar " + inbox.overlays);
            MockPlayers.setDayTime(ctx.server, 18000);
            ctx.later(10, () -> night(ctx, before));
        });
    }

    private static void night(SelfTest.Ctx ctx, long before) {
        ServerPlayer success = holder(ctx, "bmh-moon-done", -12, 40);
        ServerPlayer release = holder(ctx, "bmh-moon-release", -4, 40);
        ServerPlayer away = holder(ctx, "bmh-moon-away", 4, 40);
        ServerPlayer hurt = holder(ctx, "bmh-moon-hurt", 12, 40);
        ServerPlayer poor = holder(ctx, "bmh-moon-poor", 20, 3);
        ServerPlayer horizon = holder(ctx, "bmh-moon-horizon", 26, 40);

        use(ctx, horizon, false);
        ServerPlayer h = ctx.live(horizon);
        Inbox refused = Inbox.read(h);
        ctx.check("with a look at the horizon the ritual does not start", !h.isUsingItem() && refused.overlay("bmh.ritual.aim"),
                "using " + h.isUsingItem() + ", action bar " + refused.overlays);

        for (ServerPlayer player : new ServerPlayer[] { success, release, away, hurt, poor }) use(ctx, player, true);
        ServerPlayer s = ctx.live(success);
        ctx.check("at night with a look at the moon the ritual starts", s.isUsingItem(),
                String.format("using %s, %.1f degrees from the moon", s.isUsingItem(), MoonRitualHandler.aimError(s)));

        ctx.later(50, () -> {
            ServerPlayer a = ctx.live(away);
            look(a, false);
            MockPlayers.hurt(ctx.live(hurt), ctx.level.damageSources().generic(), 1);
            ctx.later(5, () -> {
                failed(ctx, "a look away", away, "bmh.ritual.looked_away", 34, 36);
                failed(ctx, "damage", hurt, "bmh.ritual.hurt", 34, 36);
                failed(ctx, "no level left", poor, "bmh.ritual.levels", 0, 0);
            });
        });

        ctx.later(100, () -> {
            ctx.live(release).releaseUsingItem();
            failed(ctx, "an early release", release, "bmh.ritual.released", 29, 31);
            int left = ctx.live(release).experienceLevel;
            ctx.later(40, () -> {
                ServerPlayer r = ctx.live(release);
                ctx.check("after a release the drained levels stay gone", r.experienceLevel == left
                        && r.getMainHandItem().is(ItemInit.DORMANT_TOTEM_OF_ETERNITY.get()), "levels " + left + " -> " + r.experienceLevel);
            });
        });

        ctx.later(MoonRitualHandler.RITUAL_TICKS + 10, () -> {
            ServerPlayer done = ctx.live(success);
            ctx.check("a full ritual wakes the totem", done.getMainHandItem().is(ItemInit.TOTEM_OF_ETERNITY.get())
                    && !done.isUsingItem(), "hand " + done.getMainHandItem() + ", using " + done.isUsingItem());
            ctx.check("it costs 30 levels", done.experienceLevel == 10, "levels " + done.experienceLevel);
            MockPlayers.setDayTime(ctx.server, before);
        });
    }

    private static void failed(SelfTest.Ctx ctx, String label, ServerPlayer player, String key, int min, int max) {
        ServerPlayer now = ctx.live(player);
        Inbox inbox = Inbox.read(now);
        ctx.check(label + " ends the ritual and the totem stays dormant", !now.isUsingItem()
                && now.getMainHandItem().is(ItemInit.DORMANT_TOTEM_OF_ETERNITY.get()) && inbox.overlay(key),
                "using " + now.isUsingItem() + ", hand " + now.getMainHandItem() + ", action bar " + inbox.overlays);
        ctx.check(label + ": the drained levels are gone", now.experienceLevel >= min && now.experienceLevel <= max,
                "levels " + now.experienceLevel + ", expected " + min + " to " + max);
    }

    private static ServerPlayer holder(SelfTest.Ctx ctx, String name, int dx, int levels) {
        ServerPlayer player = ctx.player(name, dx, 0);
        player.getInventory().setItem(0, new ItemStack(ItemInit.DORMANT_TOTEM_OF_ETERNITY.get()));
        MockPlayers.select(player, 0);
        player.giveExperienceLevels(levels);
        return player;
    }

    private static void look(ServerPlayer player, boolean up) {
        player.lookAt(EntityAnchorArgument.Anchor.EYES, player.getEyePosition().add(0, up ? 100 : 0, up ? 0 : 100));
    }

    // The use packet of a client ends in gameMode.useItem. SelfTest then ticks the player, which ticks the held use.
    private static void use(SelfTest.Ctx ctx, ServerPlayer player, boolean up) {
        ServerPlayer now = ctx.live(player);
        look(now, up);
        now.gameMode.useItem(now, ctx.level, now.getMainHandItem(), InteractionHand.MAIN_HAND);
    }
}
