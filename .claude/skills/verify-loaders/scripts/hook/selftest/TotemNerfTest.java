package github.mrornithorynque.bmh.selftest;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The Totem of Undying nerf. A totem still saves a player with Regeneration and Absorption, but gives no Fire
 * Resistance, from either hand. A cow that holds a totem keeps all three (mobs keep vanilla). A player with no totem
 * dies from the same damage (control: the damage is lethal).
 */
final class TotemNerfTest implements SelfTest.Test {

    @Override
    public String name() {
        return "totem nerf";
    }

    @Override
    public void start(SelfTest.Ctx ctx) {
        ServerPlayer offhand = ctx.player("bmh-nerf-off", 0, 0);
        MockPlayers.setOffhand(offhand, new ItemStack(Items.TOTEM_OF_UNDYING));
        ServerPlayer mainhand = ctx.player("bmh-nerf-main", 6, 0);
        mainhand.getInventory().setItem(0, new ItemStack(Items.TOTEM_OF_UNDYING));
        MockPlayers.select(mainhand, 0);
        ServerPlayer bare = ctx.player("bmh-nerf-none", 12, 0);
        LivingEntity cow = MockPlayers.cow(ctx.level, ctx.origin.getX() + 0.5, ctx.origin.getY() + 1, ctx.origin.getZ() + 6.5);
        cow.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));

        ctx.later(10, () -> {
            saved(ctx, "off hand", offhand);
            saved(ctx, "main hand", mainhand);

            ServerPlayer none = ctx.live(bare);
            MockPlayers.hurt(none, ctx.level.damageSources().generic(), 1000);
            ctx.check("control: the same damage kills a player with no totem", none.isDeadOrDying(), "health " + none.getHealth());

            MockPlayers.hurt(cow, ctx.level.damageSources().generic(), 1000);
            ctx.check("control: a cow with a totem keeps Fire Resistance", cow.isAlive()
                    && cow.hasEffect(MobEffects.FIRE_RESISTANCE) && cow.hasEffect(MobEffects.REGENERATION)
                    && cow.hasEffect(MobEffects.ABSORPTION), "health " + cow.getHealth() + ", effects " + cow.getActiveEffects());
            cow.discard();
        });
    }

    // Peaceful heals a player on each tick: all checks are in the same step as the damage.
    private static void saved(SelfTest.Ctx ctx, String hand, ServerPlayer player) {
        ServerPlayer now = ctx.live(player);
        MockPlayers.hurt(now, ctx.level.damageSources().generic(), 1000);
        String effects = "health " + now.getHealth() + ", effects " + now.getActiveEffects();
        ctx.check(hand + ": the totem saves the player and is used up", now.isAlive() && now.getHealth() > 0
                && now.getInventory().countItem(Items.TOTEM_OF_UNDYING) == 0, effects);
        ctx.check(hand + ": Regeneration and Absorption", now.hasEffect(MobEffects.REGENERATION)
                && now.hasEffect(MobEffects.ABSORPTION), effects);
        ctx.check(hand + ": no Fire Resistance", !now.hasEffect(MobEffects.FIRE_RESISTANCE), effects);
    }
}
