package github.mrornithorynque.bmh.selftest;

import github.mrornithorynque.bmh.init.ItemInit;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Echo Strike. A full hit of the Eternal Sword echoes onto the nearest other husk for half the damage, and spares an
 * iron golem that stands nearer. Controls: a netherite sword gives no echo, and a weak swing of the Eternal Sword gives
 * no echo. The husks stand too far apart for a sweep.
 */
final class EchoStrikeTest implements SelfTest.Test {

    private record Fight(ServerPlayer player, LivingEntity near, LivingEntity far, LivingEntity golem) {
    }

    @Override
    public String name() {
        return "echo strike";
    }

    @Override
    public void start(SelfTest.Ctx ctx) {
        Difficulty before = ctx.level.getDifficulty();
        ctx.server.setDifficulty(Difficulty.EASY, true);

        Fight echo = fight(ctx, "bmh-echo", -16, ItemInit.ETERNAL_SWORD.get());
        Fight netherite = fight(ctx, "bmh-echo-netherite", 0, Items.NETHERITE_SWORD);
        Fight weak = fight(ctx, "bmh-echo-weak", 16, ItemInit.ETERNAL_SWORD.get());

        ctx.later(30, () -> {
            hit(ctx, echo, false);
            hit(ctx, netherite, false);
            hit(ctx, weak, true);
            ctx.later(20, () -> {
                float near = lost(echo.near);
                float far = lost(echo.far);
                ctx.check("a full hit echoes onto the other husk for about half", near > 0 && far > 0.3f * near && far < 0.7f * near,
                        "struck husk lost " + near + ", other husk lost " + far);
                ctx.check("the echo spares the iron golem that stands nearer", lost(echo.golem) == 0,
                        "golem lost " + lost(echo.golem));
                ctx.check("control: a netherite sword gives no echo", lost(netherite.near) > 0 && lost(netherite.far) == 0,
                        "struck husk lost " + lost(netherite.near) + ", other husk lost " + lost(netherite.far));
                ctx.check("control: a weak swing of the Eternal Sword gives no echo", lost(weak.near) > 0 && lost(weak.far) == 0,
                        "struck husk lost " + lost(weak.near) + ", other husk lost " + lost(weak.far));
                for (Fight fight : new Fight[] { echo, netherite, weak }) {
                    fight.near.discard();
                    fight.far.discard();
                    fight.golem.discard();
                }
                ctx.server.setDifficulty(before, true);
            });
        });
    }

    private static Fight fight(SelfTest.Ctx ctx, String name, int dx, Item sword) {
        ServerPlayer player = ctx.player(name, dx, 0);
        player.getInventory().setItem(0, new ItemStack(sword));
        MockPlayers.select(player, 0);
        double x = ctx.origin.getX() + dx + 0.5;
        double y = ctx.origin.getY() + 1;
        double z = ctx.origin.getZ() + 0.5;
        return new Fight(player, MockPlayers.husk(ctx.level, x, y, z + 2), MockPlayers.husk(ctx.level, x, y, z + 6),
                MockPlayers.golem(ctx.level, x + 2.5, y, z + 2));
    }

    private static void hit(SelfTest.Ctx ctx, Fight fight, boolean weak) {
        ServerPlayer player = ctx.live(fight.player);
        player.fallDistance = 0;
        player.setOnGround(true);
        if (weak) player.resetAttackStrengthTicker();
        player.attack(fight.near);
    }

    private static float lost(LivingEntity entity) {
        return entity.getMaxHealth() - entity.getHealth();
    }
}
