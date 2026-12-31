package github.mrornithorynque.bmh.selftest;

import github.mrornithorynque.bmh.init.ItemInit;
import github.mrornithorynque.bmh.utilities.BMHGameRules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The save of the Totem of Eternity and its limits. A Totem of Undying in a hand is used first. Then the Totem of
 * Eternity saves from the main inventory and turns into the Dormant Totem, with Fire Resistance. The Dormant Totem
 * saves nobody and stays through the death, while dirt drops (control). The void still kills: the totem stays awake.
 */
final class EternityTotemTest implements SelfTest.Test {

    @Override
    public String name() {
        return "eternity totem";
    }

    @Override
    public void start(SelfTest.Ctx ctx) {
        ctx.rule(BMHGameRules.RULE_RANDOM_DEATH_SPAWN_POINT, false);

        ServerPlayer player = ctx.player("bmh-eternity", 0, 0);
        MockPlayers.setOffhand(player, new ItemStack(Items.TOTEM_OF_UNDYING));
        player.getInventory().setItem(12, new ItemStack(ItemInit.TOTEM_OF_ETERNITY.get()));
        player.getInventory().setItem(13, new ItemStack(Items.DIRT, 5));

        ServerPlayer voided = ctx.player("bmh-eternity-void", 8, 0);
        voided.getInventory().setItem(12, new ItemStack(ItemInit.TOTEM_OF_ETERNITY.get()));

        ctx.later(10, () -> {
            ServerPlayer now = ctx.live(player);
            MockPlayers.hurt(now, ctx.level.damageSources().generic(), 1000);
            ctx.check("a Totem of Undying in a hand is used first", now.isAlive() && count(now, Items.TOTEM_OF_UNDYING) == 0
                    && count(now, ItemInit.TOTEM_OF_ETERNITY.get()) == 1
                    && count(now, ItemInit.DORMANT_TOTEM_OF_ETERNITY.get()) == 0, totems(now));

            ServerPlayer gone = ctx.live(voided);
            MockPlayers.hurt(gone, ctx.level.damageSources().fellOutOfWorld(), 1000);
            ctx.check("the void still kills", gone.isDeadOrDying(), "health " + gone.getHealth());
            ctx.later(5, () -> {
                ServerPlayer back = MockPlayers.respawn(ctx.server, ctx.live(voided));
                ctx.check("after a void death the totem is still awake", count(back, ItemInit.TOTEM_OF_ETERNITY.get()) == 1
                        && count(back, ItemInit.DORMANT_TOTEM_OF_ETERNITY.get()) == 0, totems(back));
            });

            // Vanilla ignores damage for some ticks after a hit.
            ctx.later(30, () -> save(ctx, player));
        });
    }

    private static void save(SelfTest.Ctx ctx, ServerPlayer player) {
        ServerPlayer now = ctx.live(player);
        now.removeAllEffects();
        MockPlayers.hurt(now, ctx.level.damageSources().generic(), 1000);
        String effects = "health " + now.getHealth() + ", effects " + now.getActiveEffects();
        ctx.check("the Totem of Eternity saves from the main inventory", now.isAlive() && now.getHealth() > 0
                && now.getHealth() < 20, effects);
        ctx.check("it turns into the Dormant Totem", count(now, ItemInit.DORMANT_TOTEM_OF_ETERNITY.get()) == 1
                && count(now, ItemInit.TOTEM_OF_ETERNITY.get()) == 0 && count(now, ItemInit.HOLLOW_TOTEM.get()) == 0,
                totems(now));
        ctx.check("the save gives Regeneration, Absorption and Fire Resistance", now.hasEffect(MobEffects.REGENERATION)
                && now.hasEffect(MobEffects.ABSORPTION) && now.hasEffect(MobEffects.FIRE_RESISTANCE), effects);

        ctx.later(30, () -> {
            ServerPlayer dying = ctx.live(player);
            dying.removeAllEffects();
            MockPlayers.hurt(dying, ctx.level.damageSources().generic(), 1000);
            ctx.check("a Dormant Totem saves nobody", dying.isDeadOrDying(), "health " + dying.getHealth());
            ctx.later(5, () -> {
                ServerPlayer back = MockPlayers.respawn(ctx.server, ctx.live(player));
                ctx.check("the Dormant Totem stays through the death", count(back, ItemInit.DORMANT_TOTEM_OF_ETERNITY.get()) == 1,
                        totems(back));
                ctx.check("control: the dirt drops at the same death", count(back, Items.DIRT) == 0,
                        "dirt " + count(back, Items.DIRT));
            });
        });
    }

    private static int count(ServerPlayer player, Item item) {
        return player.getInventory().countItem(item);
    }

    private static String totems(ServerPlayer player) {
        return "awake " + count(player, ItemInit.TOTEM_OF_ETERNITY.get()) + ", dormant "
                + count(player, ItemInit.DORMANT_TOTEM_OF_ETERNITY.get()) + ", undying " + count(player, Items.TOTEM_OF_UNDYING)
                + ", health " + player.getHealth();
    }
}
