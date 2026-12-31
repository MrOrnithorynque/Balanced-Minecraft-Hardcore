package github.mrornithorynque.bmh.selftest;

import java.util.List;

import github.mrornithorynque.bmh.handlers.AmuletPoints;
import github.mrornithorynque.bmh.init.ItemInit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/**
 * The /bmh point command refuses what a player could type by hand: no amulet, a block too far or not a bed or a
 * lodestone, an empty name, two changes in one second, more points than the cap, and the Nether (which also hides the
 * stars). Each refusal has the accepted case next to it.
 */
final class AmuletCommandTest implements SelfTest.Test {

    @Override
    public String name() {
        return "amulet command";
    }

    @Override
    public void start(SelfTest.Ctx ctx) {
        ServerPlayer player = ctx.player("bmh_command", 0, 0);
        BlockPos lode = ctx.origin.offset(1, 1, 0);
        BlockPos second = ctx.origin.offset(-1, 1, 0);
        BlockPos stone = ctx.origin.offset(0, 1, 2);
        BlockPos far = ctx.origin.offset(12, 1, 0);
        for (BlockPos pos : new BlockPos[] { lode, second, far }) {
            ctx.level.setBlockAndUpdate(pos, Blocks.LODESTONE.defaultBlockState());
        }
        ctx.level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());

        ctx.later(10, () -> {
            refused(ctx, player, "with no amulet in hand", "bmh point save " + at(lode) + " Camp", "bmh.point.no_amulet");

            ctx.live(player).getInventory().setItem(0, new ItemStack(ItemInit.NAVIGATOR_AMULET.get()));
            MockPlayers.select(ctx.live(player), 0);
            refused(ctx, player, "for a lodestone 12 blocks away", "bmh point save " + at(far) + " Camp", "bmh.point.too_far");
            refused(ctx, player, "for a stone block", "bmh point save " + at(stone) + " Camp", "bmh.point.too_far");
            refused(ctx, player, "with a name of spaces", "bmh point save " + at(lode) + "    ", "bmh.point.no_name");

            String longName = "A name that is much longer than the cap";
            Inbox saved = command(ctx, player, "bmh point save " + at(lode) + " " + longName);
            List<AmuletPoints.Point> points = points(ctx, player);
            ctx.check("control: the same player saves a point on a lodestone nearby", saved.overlay("bmh.point.saved")
                    && points.size() == 1 && points.get(0).pos().equals(lode), "action bar " + saved.overlays + ", " + points);
            ctx.check("a long name is cut to 24 characters", points.size() == 1
                    && points.get(0).name().equals(longName.substring(0, AmuletPoints.MAX_NAME_LENGTH).trim()), points.toString());

            command(ctx, player, "bmh point save " + at(second) + " Quick");
            ctx.check("a second change in the same second is refused", points(ctx, player).size() == 1, points(ctx, player).toString());
            ctx.later(30, () -> limits(ctx, player, lode, second));
        });
    }

    private static void limits(SelfTest.Ctx ctx, ServerPlayer player, BlockPos lode, BlockPos second) {
        command(ctx, player, "bmh point save " + at(second) + " Second");
        ctx.check("control: one second later the change is taken", points(ctx, player).size() == 2, points(ctx, player).toString());

        ItemStack amulet = ctx.live(player).getInventory().getItem(0).copy();
        ctx.live(player).getInventory().setItem(0, ItemStack.EMPTY);
        refused(ctx, player, "for a delete with no amulet in hand", "bmh point delete " + at(second), "bmh.point.no_amulet");
        ctx.live(player).getInventory().setItem(0, amulet);
        command(ctx, player, "bmh point delete " + at(second.above(3)));
        ctx.check("a delete of a place with no point changes nothing", points(ctx, player).size() == 2,
                points(ctx, player).toString());

        ctx.later(30, () -> {
            // Fill the list to the cap with points far from the lodestones.
            for (int i = points(ctx, player).size(); i < AmuletPoints.max(); i++) {
                AmuletPoints.put(ctx.live(player), ctx.origin.offset(20 + i, 1, 0), Blocks.LODESTONE.defaultBlockState(), "Fill " + i);
            }
            ctx.level.setBlockAndUpdate(second, Blocks.AIR.defaultBlockState());
            BlockPos third = ctx.origin.offset(0, 1, -2);
            ctx.level.setBlockAndUpdate(third, Blocks.LODESTONE.defaultBlockState());
            refused(ctx, player, "for one point more than the cap of " + AmuletPoints.max(), "bmh point save " + at(third) + " More",
                    "bmh.point.full");
            Inbox renamed = command(ctx, player, "bmh point save " + at(lode) + " Renamed");
            ctx.check("control: at the cap a rename is still taken", renamed.overlay("bmh.point.renamed")
                    && points(ctx, player).size() == AmuletPoints.max(), "action bar " + renamed.overlays + ", " + points(ctx, player));
            ctx.later(30, () -> nether(ctx, player));
        });
    }

    private static void nether(SelfTest.Ctx ctx, ServerPlayer player) {
        ctx.server.getCommands().performPrefixedCommand(ctx.server.createCommandSourceStack(),
                "execute in minecraft:the_nether run tp bmh_command 0 120 0");
        ServerLevel nether = ctx.server.getLevel(Level.NETHER);
        BlockPos there = new BlockPos(1, 120, 0);
        nether.setBlockAndUpdate(there, Blocks.LODESTONE.defaultBlockState());
        ctx.later(20, () -> {
            ServerPlayer moved = ctx.live(player);
            ctx.check("the player is in the Nether", moved.level() == nether, "level " + moved.level().dimension());
            MockPlayers.sent(moved);
            moved.gameMode.useItem(moved, nether, moved.getMainHandItem(), InteractionHand.MAIN_HAND);
            Inbox stars = Inbox.read(moved);
            ctx.check("in the Nether the stars are hidden", stars.overlay("bmh.amulet.hidden.dimension"), "action bar " + stars.overlays);
            refused(ctx, player, "for a lodestone in the Nether", "bmh point save " + at(there) + " Nether", "bmh.point.overworld");
            nether.setBlockAndUpdate(there, Blocks.AIR.defaultBlockState());
        });
    }

    private static void refused(SelfTest.Ctx ctx, ServerPlayer player, String label, String command, String key) {
        List<AmuletPoints.Point> before = points(ctx, player);
        Inbox inbox = command(ctx, player, command);
        ctx.check("the command is refused " + label, inbox.overlay(key) && points(ctx, player).equals(before),
                "action bar " + inbox.overlays + ", chat " + inbox.chats + ", " + points(ctx, player));
    }

    private static Inbox command(SelfTest.Ctx ctx, ServerPlayer player, String command) {
        ServerPlayer now = ctx.live(player);
        MockPlayers.sent(now);
        MockPlayers.command(now, command);
        return Inbox.read(now);
    }

    private static List<AmuletPoints.Point> points(SelfTest.Ctx ctx, ServerPlayer player) {
        return AmuletPoints.get(ctx.live(player));
    }

    private static String at(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
