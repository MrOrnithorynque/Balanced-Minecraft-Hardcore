package github.mrornithorynque.bmh.selftest;

import github.mrornithorynque.bmh.init.ItemInit;
import github.mrornithorynque.bmh.utilities.BMHGameRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/**
 * One Totem of Eternity per container. A hopper pushes no second totem into a chest or into the other half of a double
 * chest. A shift click puts no second totem into a chest or a shulker box. Each case has a control container with no
 * totem. A number key swap skips the slot check: the player tick then drops the second totem on the ground.
 */
final class ContainerTotemTest implements SelfTest.Test {

    @Override
    public String name() {
        return "one totem per container";
    }

    @Override
    public void start(SelfTest.Ctx ctx) {
        // The player tick drops a second totem whatever this rule says: off, so no other rule does the work.
        ctx.rule(BMHGameRules.RULE_ONLY_CARRY_ONE_ETERNAL_ITEM_TYPE, false);
        hoppers(ctx);
        menus(ctx);
    }

    private static void hoppers(SelfTest.Ctx ctx) {
        // A hopper above a chest pushes down into it.
        BlockPos full = ctx.origin.offset(-12, 1, -6);
        BlockPos empty = ctx.origin.offset(-8, 1, -6);
        chest(ctx, full, Blocks.CHEST.defaultBlockState(), true);
        chest(ctx, empty, Blocks.CHEST.defaultBlockState(), false);
        chest(ctx, full.above(), Blocks.HOPPER.defaultBlockState(), true);
        chest(ctx, empty.above(), Blocks.HOPPER.defaultBlockState(), true);

        // Two double chests, a hopper above each right half. The first one holds a totem in the left half.
        BlockPos left = ctx.origin.offset(-2, 1, -6);
        BlockPos otherLeft = ctx.origin.offset(4, 1, -6);
        doubleChest(ctx, left, true);
        doubleChest(ctx, otherLeft, false);
        chest(ctx, left.east().above(), Blocks.HOPPER.defaultBlockState(), true);
        chest(ctx, otherLeft.east().above(), Blocks.HOPPER.defaultBlockState(), true);

        ctx.later(60, () -> {
            ctx.check("a hopper pushes no second totem into a chest", totems(ctx, full.above()) == 1 && totems(ctx, full) == 1,
                    "hopper " + totems(ctx, full.above()) + ", chest " + totems(ctx, full));
            ctx.check("control: a hopper pushes a totem into an empty chest", totems(ctx, empty.above()) == 0
                    && totems(ctx, empty) == 1, "hopper " + totems(ctx, empty.above()) + ", chest " + totems(ctx, empty));
            ctx.check("a hopper pushes no second totem into the other half of a double chest",
                    totems(ctx, left.east().above()) == 1 && totems(ctx, left.east()) == 0 && totems(ctx, left) == 1,
                    "hopper " + totems(ctx, left.east().above()) + ", left " + totems(ctx, left) + ", right "
                            + totems(ctx, left.east()) + ", " + ctx.level.getBlockState(left.east()));
            ctx.check("control: a hopper pushes a totem into an empty double chest",
                    totems(ctx, otherLeft.east().above()) == 0 && totems(ctx, otherLeft.east()) + totems(ctx, otherLeft) == 1,
                    "hopper " + totems(ctx, otherLeft.east().above()) + ", left " + totems(ctx, otherLeft) + ", right "
                            + totems(ctx, otherLeft.east()));
        });
    }

    private static void menus(SelfTest.Ctx ctx) {
        ctx.later(10, () -> {
            shift(ctx, "a chest", 0, Blocks.CHEST, true);
            shift(ctx, "a shulker box", 6, Blocks.SHULKER_BOX, true);
            shift(ctx, "an empty chest (control)", 12, Blocks.CHEST, false);
            swap(ctx, 18);
        });
    }

    // Opens the container like a right click, then shift clicks the totem of hotbar slot 0 (menu slot 54).
    private static void shift(SelfTest.Ctx ctx, String label, int dx, Block block, boolean holds) {
        ServerPlayer player = ctx.player("bmh-shift-" + dx, dx, 0);
        BlockPos pos = ctx.origin.offset(dx, 1, 2);
        chest(ctx, pos, block.defaultBlockState(), holds);
        player.getInventory().setItem(0, new ItemStack(ItemInit.TOTEM_OF_ETERNITY.get()));
        player.openMenu(ctx.level.getBlockState(pos).getMenuProvider(ctx.level, pos));
        boolean open = player.containerMenu != player.inventoryMenu && !player.containerMenu.getSlot(54).getItem().isEmpty();
        MockPlayers.quickMove(player.containerMenu, 54, player);
        int inside = totems(ctx, pos);
        int carried = carried(player);
        int expected = holds ? 1 : 0;
        ctx.check("a shift click into " + label + (holds ? " puts no second totem in it" : " moves the totem"),
                open && inside == 1 && carried == expected, "menu open " + open + ", container " + inside + ", inventory " + carried);
        player.closeContainer();
    }

    private static void swap(SelfTest.Ctx ctx, int dx) {
        ServerPlayer player = ctx.player("bmh-swap", dx, 0);
        BlockPos pos = ctx.origin.offset(dx, 1, 2);
        chest(ctx, pos, Blocks.CHEST.defaultBlockState(), true);
        player.getInventory().setItem(0, new ItemStack(ItemInit.TOTEM_OF_ETERNITY.get()));
        player.openMenu(ctx.level.getBlockState(pos).getMenuProvider(ctx.level, pos));
        MockPlayers.swapWithHotbar(player.containerMenu, 0, 1, player);
        ctx.check("a number key swap skips the slot check (2 totems before the tick)", carried(player) == 2 && totems(ctx, pos) == 0,
                "inventory " + carried(player) + ", chest " + totems(ctx, pos));
        player.closeContainer();
        ctx.later(10, () -> {
            int carried = carried(ctx.live(player));
            int ground = ctx.level.getEntitiesOfClass(ItemEntity.class, ctx.live(player).getBoundingBox().inflate(8),
                    e -> e.isAlive() && e.getItem().is(ItemInit.TOTEM_OF_ETERNITY.get())).size();
            ctx.check("the player tick drops the second totem", carried == 1 && ground == 1,
                    "inventory " + carried + ", ground " + ground);
        });
    }

    private static void chest(SelfTest.Ctx ctx, BlockPos pos, BlockState state, boolean totem) {
        ctx.level.setBlockAndUpdate(pos, state);
        if (totem) ((Container) ctx.level.getBlockEntity(pos)).setItem(0, new ItemStack(ItemInit.TOTEM_OF_ETERNITY.get()));
    }

    // Both halves with no shape update (flag 16), so the first half does not turn back into a single chest.
    private static void doubleChest(SelfTest.Ctx ctx, BlockPos left, boolean totem) {
        BlockState half = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        ctx.level.setBlock(left, half.setValue(ChestBlock.TYPE, ChestType.LEFT), 2 | 16);
        ctx.level.setBlock(left.east(), half.setValue(ChestBlock.TYPE, ChestType.RIGHT), 2 | 16);
        if (totem) ((Container) ctx.level.getBlockEntity(left)).setItem(0, new ItemStack(ItemInit.TOTEM_OF_ETERNITY.get()));
    }

    private static int totems(SelfTest.Ctx ctx, BlockPos pos) {
        Container container = (Container) ctx.level.getBlockEntity(pos);
        int count = 0;
        for (int i = 0; i < container.getContainerSize(); i++) {
            if (container.getItem(i).is(ItemInit.TOTEM_OF_ETERNITY.get())) count += container.getItem(i).getCount();
        }
        return count;
    }

    private static int carried(ServerPlayer player) {
        return player.getInventory().countItem(ItemInit.TOTEM_OF_ETERNITY.get());
    }
}
