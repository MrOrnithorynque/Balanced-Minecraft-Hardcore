package github.mrornithorynque.bmh.selftest;

import java.util.Set;
import java.util.stream.Collectors;

import github.mrornithorynque.bmh.handlers.EchoSenseHandler;
import github.mrornithorynque.bmh.init.ItemInit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * Echo Sense. A real block break with the Eternal Pickaxe lights the iron and deepslate iron ores within 8 blocks with
 * glowing block displays. A coal ore and an iron ore 12 blocks away stay dark. A mined lit ore loses its display, and
 * all displays end after 5 seconds. Control: a netherite pickaxe lights nothing.
 */
final class EchoSenseTest implements SelfTest.Test {

    @Override
    public String name() {
        return "echo sense";
    }

    @Override
    public void start(SelfTest.Ctx ctx) {
        BlockPos broken = ctx.origin.offset(0, 1, 2);
        BlockPos iron = set(ctx, broken.offset(3, 0, 0), Blocks.IRON_ORE);
        BlockPos deepslate = set(ctx, broken.offset(-3, 1, 0), Blocks.DEEPSLATE_IRON_ORE);
        set(ctx, broken.offset(0, 0, 3), Blocks.COAL_ORE);
        set(ctx, broken.offset(0, 0, 12), Blocks.IRON_ORE);
        set(ctx, broken, Blocks.IRON_ORE);
        BlockPos plain = ctx.origin.offset(24, 1, 2);
        set(ctx, plain, Blocks.IRON_ORE);
        set(ctx, plain.offset(3, 0, 0), Blocks.IRON_ORE);

        ServerPlayer player = holding(ctx, "bmh-ore", 0, ItemInit.ETERNAL_PICKAXE.get());
        ServerPlayer control = holding(ctx, "bmh-ore-netherite", 24, Items.NETHERITE_PICKAXE);

        ctx.later(10, () -> {
            boolean done = ctx.live(player).gameMode.destroyBlock(broken);
            boolean plainDone = ctx.live(control).gameMode.destroyBlock(plain);
            Set<BlockPos> lit = lit(ctx, broken);
            ctx.check("the same ore within 8 blocks glows", done && lit.equals(Set.of(iron, deepslate)),
                    "broke " + done + ", displays at " + lit + ", expected " + iron + " and " + deepslate);
            ctx.check("the displays glow", displays(ctx, broken).size() == 2
                    && displays(ctx, broken).stream().allMatch(Display.BlockDisplay::isCurrentlyGlowing),
                    "displays " + displays(ctx, broken).size());
            ctx.check("control: a netherite pickaxe lights nothing", plainDone && lit(ctx, plain).isEmpty(),
                    "broke " + plainDone + ", displays at " + lit(ctx, plain));

            ctx.level.setBlockAndUpdate(iron, Blocks.AIR.defaultBlockState());
            ctx.later(5, () -> ctx.check("a lit ore that is gone loses its display", lit(ctx, broken).equals(Set.of(deepslate)),
                    "displays at " + lit(ctx, broken)));
            ctx.later(60, () -> ctx.check("a display still glows after 3 seconds", lit(ctx, broken).equals(Set.of(deepslate)),
                    "displays at " + lit(ctx, broken)));
            ctx.later(120, () -> ctx.check("the displays end after 5 seconds", lit(ctx, broken).isEmpty(),
                    "displays at " + lit(ctx, broken)));
        });
    }

    private static BlockPos set(SelfTest.Ctx ctx, BlockPos pos, Block block) {
        ctx.level.setBlockAndUpdate(pos, block.defaultBlockState());
        return pos;
    }

    private static ServerPlayer holding(SelfTest.Ctx ctx, String name, int dx, Item item) {
        ServerPlayer player = ctx.player(name, dx, 0);
        player.getInventory().setItem(0, new ItemStack(item));
        MockPlayers.select(player, 0);
        return player;
    }

    private static java.util.List<Display.BlockDisplay> displays(SelfTest.Ctx ctx, BlockPos around) {
        return ctx.level.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(around).inflate(10),
                e -> e.isAlive() && MockPlayers.hasTag(e, EchoSenseHandler.ECHO_TAG));
    }

    private static Set<BlockPos> lit(SelfTest.Ctx ctx, BlockPos around) {
        return displays(ctx, around).stream().map(Display.BlockDisplay::blockPosition).collect(Collectors.toSet());
    }
}
