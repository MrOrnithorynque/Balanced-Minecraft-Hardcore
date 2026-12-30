package github.mrornithorynque.bmh.selftest;

import java.util.List;

import github.mrornithorynque.bmh.init.ItemInit;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * /give spawns a fake item for its animation, and that item must disappear on its first tick. A mod that keeps it
 * leaves a ghost that nobody can pick up. The netherite sword is the control.
 */
final class GiveTest implements SelfTest.Test {

    @Override
    public String name() {
        return "give";
    }

    @Override
    public void start(SelfTest.Ctx ctx) {
        ServerPlayer eternal = ctx.player("bmh_give_e", 0, 0);
        ServerPlayer vanilla = ctx.player("bmh_give_v", 0, 16);
        ctx.later(5, () -> {
            give(ctx, "bmh_give_e bmh:eternal_sword");
            give(ctx, "bmh_give_v minecraft:netherite_sword");
            ctx.check("control: /give spawns an item for its animation",
                    !near(ctx, eternal).isEmpty() && !near(ctx, vanilla).isEmpty(), "");
            ctx.later(10, () -> {
                verify(ctx, eternal, ItemInit.ETERNAL_SWORD.get(), "the Eternal Sword");
                verify(ctx, vanilla, Items.NETHERITE_SWORD, "control: a netherite sword");
            });
        });
    }

    private static void give(SelfTest.Ctx ctx, String arguments) {
        ctx.server.getCommands().performPrefixedCommand(ctx.server.createCommandSourceStack(), "give " + arguments);
    }

    private static List<ItemEntity> near(SelfTest.Ctx ctx, ServerPlayer player) {
        return ctx.level.getEntitiesOfClass(ItemEntity.class, ctx.live(player).getBoundingBox().inflate(6));
    }

    private static void verify(SelfTest.Ctx ctx, ServerPlayer player, Item item, String what) {
        List<ItemEntity> left = near(ctx, player);
        ctx.check(what + " from /give is in the inventory",
                ctx.live(player).getInventory().contains(new ItemStack(item)), "");
        ctx.check(what + " from /give leaves no item on the ground", left.isEmpty(), "items " + left.stream()
                .map(entity -> entity.getItem().getItem() + " age " + entity.getAge()).toList());
        left.forEach(ItemEntity::discard);
    }
}
