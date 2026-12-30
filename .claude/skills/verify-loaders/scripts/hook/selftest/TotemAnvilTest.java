package github.mrornithorynque.bmh.selftest;

import github.mrornithorynque.bmh.init.ItemInit;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/**
 * The anvil step of the Totem of Eternity, taken with a shift click. A Hollow Totem and an Echo Heart give the Totem of
 * Eternity for 39 levels. With 38 levels, the player cannot take it. A Dormant Totem and an Echo Heart give nothing:
 * only the moon wakes it.
 */
final class TotemAnvilTest implements SelfTest.Test {

    @Override
    public String name() {
        return "totem anvil";
    }

    @Override
    public void start(SelfTest.Ctx ctx) {
        ServerPlayer player = ctx.player("bmh-awaken", 0, 0);
        AnvilMenu menu = anvil(ctx, player, 0, ItemInit.HOLLOW_TOTEM.get(), 40);
        ItemStack result = menu.getSlot(2).getItem().copy();
        ctx.check("Hollow Totem + Echo Heart give the Totem of Eternity for 39 levels",
                result.is(ItemInit.TOTEM_OF_ETERNITY.get()) && menu.getCost() == 39, "result " + result + ", cost " + menu.getCost());
        MockPlayers.quickMove(menu, 2, player);
        ctx.check("taking it costs 39 levels and uses both inputs up", player.experienceLevel == 1
                && !menu.getSlot(0).hasItem() && !menu.getSlot(1).hasItem()
                && player.getInventory().countItem(ItemInit.TOTEM_OF_ETERNITY.get()) == 1,
                "levels " + player.experienceLevel + ", left " + menu.getSlot(0).getItem() + ", right " + menu.getSlot(1).getItem()
                        + ", totems " + player.getInventory().countItem(ItemInit.TOTEM_OF_ETERNITY.get()));
        menu.removed(player);

        ServerPlayer poor = ctx.player("bmh-awaken-poor", 8, 0);
        AnvilMenu refused = anvil(ctx, poor, 8, ItemInit.HOLLOW_TOTEM.get(), 38);
        MockPlayers.quickMove(refused, 2, poor);
        ctx.check("control: with 38 levels the player cannot take it", poor.experienceLevel == 38
                && poor.getInventory().countItem(ItemInit.TOTEM_OF_ETERNITY.get()) == 0 && refused.getSlot(0).hasItem(),
                "levels " + poor.experienceLevel + ", left " + refused.getSlot(0).getItem());
        refused.removed(poor);

        ServerPlayer dormant = ctx.player("bmh-awaken-dormant", 16, 0);
        AnvilMenu nothing = anvil(ctx, dormant, 16, ItemInit.DORMANT_TOTEM_OF_ETERNITY.get(), 40);
        boolean empty = nothing.getSlot(2).getItem().isEmpty();
        MockPlayers.quickMove(nothing, 2, dormant);
        ctx.check("Dormant Totem + Echo Heart give nothing", empty && dormant.experienceLevel == 40
                && nothing.getSlot(0).getItem().is(ItemInit.DORMANT_TOTEM_OF_ETERNITY.get())
                && nothing.getSlot(1).getItem().is(ItemInit.ECHO_HEART.get())
                && dormant.getInventory().countItem(ItemInit.TOTEM_OF_ETERNITY.get()) == 0,
                "result empty " + empty + ", levels " + dormant.experienceLevel + ", left " + nothing.getSlot(0).getItem()
                        + ", right " + nothing.getSlot(1).getItem());
        nothing.removed(dormant);
    }

    private static AnvilMenu anvil(SelfTest.Ctx ctx, ServerPlayer player, int dx, Item left, int levels) {
        player.giveExperienceLevels(levels);
        ctx.level.setBlockAndUpdate(ctx.origin.offset(dx, 1, 2), Blocks.ANVIL.defaultBlockState());
        AnvilMenu menu = new AnvilMenu(12, player.getInventory(), ContainerLevelAccess.create(ctx.level, ctx.origin.offset(dx, 1, 2)));
        menu.getSlot(0).set(new ItemStack(left));
        menu.getSlot(1).set(new ItemStack(ItemInit.ECHO_HEART.get()));
        return menu;
    }
}
