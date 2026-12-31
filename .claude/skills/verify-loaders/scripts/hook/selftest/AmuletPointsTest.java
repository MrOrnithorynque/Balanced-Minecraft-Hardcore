package github.mrornithorynque.bmh.selftest;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import github.mrornithorynque.bmh.handlers.AmuletPoints;
import github.mrornithorynque.bmh.init.ItemInit;
import github.mrornithorynque.bmh.utilities.BMHGameRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The named points, as a client makes them. Sneak and use on a lodestone or a bed opens the naming screen (a title
 * signal). The screen answers with the real /bmh command. Sneak and use in the air sends the list. A reading points to
 * the point with the right azimuth from four sides. The points stay through a death and through a relog from disk.
 */
final class AmuletPointsTest implements SelfTest.Test {

    @Override
    public String name() {
        return "amulet points";
    }

    @Override
    public void start(SelfTest.Ctx ctx) {
        long before = MockPlayers.dayTime(ctx.level);
        ctx.rule(MockPlayers.advanceTimeRule(), false);
        ctx.rule(BMHGameRules.RULE_RANDOM_DEATH_SPAWN_POINT, false);
        ctx.level.setRainLevel(0);
        MockPlayers.setDayTime(ctx.server, 18000);
        ServerPlayer player = ctx.player("bmh_points", 0, 0);
        player.getInventory().setItem(0, new ItemStack(ItemInit.NAVIGATOR_AMULET.get()));
        MockPlayers.select(player, 0);

        BlockPos lode = ctx.origin.offset(1, 1, 0);
        BlockPos head = ctx.origin.offset(2, 1, 2);
        BlockPos foot = head.south();
        ctx.level.setBlockAndUpdate(lode, Blocks.LODESTONE.defaultBlockState());
        BlockState bed = MockPlayers.redBed().defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        ctx.level.setBlock(foot, bed.setValue(BedBlock.PART, BedPart.FOOT), 2 | 16);
        ctx.level.setBlock(head, bed.setValue(BedBlock.PART, BedPart.HEAD), 2 | 16);

        ctx.later(10, () -> {
            Inbox plain = click(ctx, player, lode, false);
            ctx.check("control: a use on a lodestone with no sneak opens no naming screen", plain.title("bmh.point.open") == null,
                    "titles " + plain.titles);
            Inbox open = click(ctx, player, lode, true);
            String signal = open.title("bmh.point.open");
            ctx.check("sneak and use on a lodestone opens the naming screen", signal != null && signal.endsWith("|lodestone")
                    && signal.contains("|" + lode.getX() + "|" + lode.getY() + "|" + lode.getZ() + "|"), "titles " + open.titles);

            Inbox saved = command(ctx, player, "bmh point save " + at(lode) + " Base Camp");
            ctx.check("the command saves the point", saved.overlay("bmh.point.saved")
                    && points(ctx, player).equals(List.of(new AmuletPoints.Point("Base Camp", lode))),
                    "action bar " + saved.overlays + ", " + points(ctx, player));
            // The server takes one point change per second, and a click has a cooldown.
            ctx.later(30, () -> beds(ctx, player, lode, head, foot, before));
        });
    }

    private static void beds(SelfTest.Ctx ctx, ServerPlayer player, BlockPos lode, BlockPos head, BlockPos foot, long before) {
        Inbox open = click(ctx, player, foot, true);
        String signal = open.title("bmh.point.open");
        ctx.check("sneak and use on a bed opens the naming screen", signal != null && signal.endsWith("|bed"), "titles " + open.titles);
        Inbox saved = command(ctx, player, "bmh point save " + at(foot) + " Bed");
        ctx.check("a point on the foot of a bed is kept on the head", saved.overlay("bmh.point.saved")
                && points(ctx, player).contains(new AmuletPoints.Point("Bed", head)), points(ctx, player).toString());

        ctx.later(30, () -> {
            Inbox renamed = command(ctx, player, "bmh point save " + at(lode) + " Old Camp");
            ctx.check("a second save on a point renames it", renamed.overlay("bmh.point.renamed") && points(ctx, player).equals(
                    List.of(new AmuletPoints.Point("Old Camp", lode), new AmuletPoints.Point("Bed", head))),
                    "action bar " + renamed.overlays + ", " + points(ctx, player));
            ctx.later(30, () -> {
                Inbox removed = command(ctx, player, "bmh point remove " + at(lode));
                ctx.check("the command removes the point of a block", removed.overlay("bmh.point.removed")
                        && points(ctx, player).equals(List.of(new AmuletPoints.Point("Bed", head))),
                        "action bar " + removed.overlays + ", " + points(ctx, player));
                ctx.later(30, () -> list(ctx, player, lode, head, before));
            });
        });
    }

    private static void list(SelfTest.Ctx ctx, ServerPlayer player, BlockPos lode, BlockPos head, long before) {
        ServerPlayer now = ctx.live(player);
        MockPlayers.sent(now);
        now.setShiftKeyDown(true);
        now.gameMode.useItem(now, ctx.level, now.getMainHandItem(), InteractionHand.MAIN_HAND);
        now.setShiftKeyDown(false);
        Inbox listed = Inbox.read(now);
        String signal = listed.title("bmh.point.list");
        ctx.check("sneak and use in the air sends the list of points", signal != null && signal.contains("|Bed|"),
                "titles " + listed.titles);

        command(ctx, player, "bmh point save " + at(lode) + " Lost");
        ctx.check("a second point is saved", points(ctx, player).size() == 2, points(ctx, player).toString());
        ctx.level.setBlockAndUpdate(lode, Blocks.AIR.defaultBlockState());
        ctx.later(30, () -> {
            Inbox deleted = command(ctx, player, "bmh point delete " + at(lode));
            String again = deleted.title("bmh.point.list");
            ctx.check("delete removes a point whose block is gone", deleted.overlay("bmh.point.removed")
                    && points(ctx, player).equals(List.of(new AmuletPoints.Point("Bed", head))),
                    "action bar " + deleted.overlays + ", " + points(ctx, player));
            ctx.check("delete sends the list again, without the point", again != null && again.contains("|Bed|")
                    && !again.contains("Lost"), "titles " + deleted.titles);
            ctx.live(player).setGameMode(GameType.CREATIVE);
            azimuth(ctx, player, head, 0, before);
        });
    }

    private static final String[] SIDES = { "south", "west", "north", "east" };
    private static final int[][] OFFSETS = { { 0, 30 }, { -30, 0 }, { 0, -30 }, { 30, 0 } };

    // Creative readings are free. A reading has a cooldown of 40 ticks.
    private static void azimuth(SelfTest.Ctx ctx, ServerPlayer player, BlockPos head, int side, long before) {
        if (side == SIDES.length) {
            deathAndRelog(ctx, player, head, before);
            return;
        }
        ServerPlayer now = ctx.live(player);
        double x = head.getX() + 0.5 + OFFSETS[side][0];
        double z = head.getZ() + 0.5 + OFFSETS[side][1];
        now.teleportTo(x, head.getY(), z);
        ctx.later(45, () -> {
            ServerPlayer reader = ctx.live(player);
            MockPlayers.sent(reader);
            reader.gameMode.useItem(reader, ctx.level, reader.getMainHandItem(), InteractionHand.MAIN_HAND);
            Inbox inbox = Inbox.read(reader);
            String data = MockPlayers.customDataText(reader.getMainHandItem());
            Matcher matcher = Pattern.compile("azimuths:\\[([-0-9.]+)f").matcher(data);
            double got = matcher.find() ? Double.parseDouble(matcher.group(1)) : -1;
            // Degrees clockwise from north (-Z), from the player to the point.
            double expected = (Math.toDegrees(Math.atan2(head.getX() + 0.5 - x, z - (head.getZ() + 0.5))) + 360) % 360;
            ctx.check("azimuth from the " + SIDES[side] + " of the point is " + expected, Math.abs(got - expected) < 0.01,
                    "got " + got + ", action bar " + inbox.overlays + ", " + data);
            if (side == 0) {
                ctx.check("the reading has the point name, an empty name for the world spawn, and no chat line",
                        data.contains("names:[\"Bed\",\"\"]") && data.matches("(?s).*\\bspawn:1\\b.*")
                                && inbox.chats.stream().noneMatch(c -> c.contains("Bed")), data + ", chat " + inbox.chats);
            }
            azimuth(ctx, player, head, side + 1, before);
        });
    }

    private static void deathAndRelog(SelfTest.Ctx ctx, ServerPlayer player, BlockPos head, long before) {
        ServerPlayer now = ctx.live(player);
        now.setGameMode(GameType.SURVIVAL);
        now.teleportTo(ctx.origin.getX() + 0.5, ctx.origin.getY() + 1, ctx.origin.getZ() + 0.5);
        List<AmuletPoints.Point> expected = List.of(new AmuletPoints.Point("Bed", head));
        MockPlayers.kill(now);
        ctx.later(5, () -> {
            ServerPlayer back = MockPlayers.respawn(ctx.server, ctx.live(player));
            ctx.check("the points stay through a death", AmuletPoints.get(back).equals(expected), AmuletPoints.get(back).toString());
            ctx.later(20, () -> {
                ServerPlayer old = ctx.live(player);
                ServerPlayer again = MockPlayers.rejoin(ctx.server, old);
                ctx.check("the points stay through a relog from disk", again != old && AmuletPoints.get(again).equals(expected),
                        "new object " + (again != old) + ", " + AmuletPoints.get(again));
                ServerPlayer fresh = ctx.player("bmh_points_new", 4, 4);
                ctx.check("control: a new player has no point", AmuletPoints.get(fresh).isEmpty(), AmuletPoints.get(fresh).toString());
                MockPlayers.setDayTime(ctx.server, before);
            });
        });
    }

    // The click of a client: useItemOn with the block under the crosshair.
    private static Inbox click(SelfTest.Ctx ctx, ServerPlayer player, BlockPos pos, boolean sneak) {
        ServerPlayer now = ctx.live(player);
        MockPlayers.sent(now);
        now.setShiftKeyDown(sneak);
        now.gameMode.useItemOn(now, ctx.level, now.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        now.setShiftKeyDown(false);
        return Inbox.read(now);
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
