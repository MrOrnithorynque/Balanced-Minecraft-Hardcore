package github.mrornithorynque.bmh.selftest;

import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * The bmh items are exactly the ones the mod means to ship, and /give puts one of each in the inventory of a player.
 * A new item must be added to EXPECTED. Control: an id that does not exist gives nothing.
 */
final class ItemSetTest implements SelfTest.Test {

    private static final Set<String> EXPECTED = new TreeSet<>(Set.of(
            "dormant_totem", "echo_heart", "eternal_axe", "eternal_bundle", "eternal_pickaxe", "eternal_sword",
            "navigator_amulet", "sleeping_totem", "totem_of_eternity"));

    @Override
    public String name() {
        return "items";
    }

    @Override
    public void start(SelfTest.Ctx ctx) {
        Set<String> actual = BuiltInRegistries.ITEM.keySet().stream().map(Object::toString)
                .filter(id -> id.startsWith("bmh:")).map(id -> id.substring(4)).collect(Collectors.toCollection(TreeSet::new));
        ctx.check("the registry has the expected items and no other", actual.equals(EXPECTED), "items " + actual);

        ServerPlayer player = ctx.player("bmh_items", 0, 0);
        give(ctx, "no_such_item");
        ctx.check("control: an id that does not exist gives nothing", ctx.live(player).getInventory().isEmpty(), "inventory not empty");
        for (String id : EXPECTED) {
            ctx.live(player).getInventory().clearContent();
            give(ctx, id);
            // ItemStack.toString() leaves out the namespace before 1.21: read the id from the registry.
            ItemStack stack = ctx.live(player).getInventory().getItem(0);
            String got = stack.getCount() + " " + BuiltInRegistries.ITEM.getKey(stack.getItem());
            ctx.check("/give bmh:" + id, got.equals("1 bmh:" + id), "slot 0 " + got);
        }
    }

    private static void give(SelfTest.Ctx ctx, String id) {
        ctx.server.getCommands().performPrefixedCommand(ctx.server.createCommandSourceStack(), "give bmh_items bmh:" + id);
    }
}
