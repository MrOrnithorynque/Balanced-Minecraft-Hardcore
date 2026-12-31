package github.mrornithorynque.bmh.selftest;

import java.util.ArrayList;
import java.util.List;

import github.mrornithorynque.bmh.init.ItemInit;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Eternal Items on the ground. Explosion and cactus damage leave each of them, and they never despawn. Diamonds are the
 * controls: the same damage destroys them, and a diamond at the end of its lifetime despawns. The fake item that /give
 * spawns for its animation must disappear: a mod that keeps it leaves a ghost that nobody can pick up.
 */
final class GroundItemTest implements SelfTest.Test {

    @Override
    public String name() {
        return "eternal items on the ground";
    }

    @Override
    public void start(SelfTest.Ctx ctx) {
        ServerPlayer player = ctx.player("bmh_give", 0, 8);
        ctx.later(5, () -> {
            ctx.server.getCommands().performPrefixedCommand(ctx.server.createCommandSourceStack(),
                    "give bmh_give bmh:eternal_sword");
            ctx.server.getCommands().performPrefixedCommand(ctx.server.createCommandSourceStack(),
                    "give bmh_give minecraft:netherite_sword");
            ctx.check("control: /give spawns an item for its animation", !ctx.level.getEntitiesOfClass(ItemEntity.class,
                    ctx.live(player).getBoundingBox().inflate(4)).isEmpty(), "");
            ctx.later(10, () -> {
                List<ItemEntity> left = ctx.level.getEntitiesOfClass(ItemEntity.class,
                        ctx.live(player).getBoundingBox().inflate(4));
                ctx.check("/give puts the Eternal Sword in the inventory",
                        ctx.live(player).getInventory().contains(new ItemStack(ItemInit.ETERNAL_SWORD.get())), "");
                ctx.check("/give leaves no item on the ground", left.isEmpty(), "items " + left.stream()
                        .map(item -> item.getItem().getItem() + " age " + item.getAge()).toList());
                left.forEach(ItemEntity::discard);
            });
        });

        Item[] eternal = { ItemInit.ETERNAL_SWORD.get(), ItemInit.ETERNAL_AXE.get(), ItemInit.ETERNAL_PICKAXE.get(),
                ItemInit.ETERNAL_BUNDLE.get(), ItemInit.TOTEM_OF_ETERNITY.get(), ItemInit.DORMANT_TOTEM_OF_ETERNITY.get() };
        List<ItemEntity> items = new ArrayList<>();
        for (int i = 0; i < eternal.length; i++) items.add(drop(ctx, eternal[i], i * 2, 0));
        ItemEntity blown = drop(ctx, Items.DIAMOND, 0, 4);
        ItemEntity pricked = drop(ctx, Items.DIAMOND, 2, 4);
        ItemEntity old = drop(ctx, Items.DIAMOND, 4, 4);

        ctx.later(10, () -> {
            for (ItemEntity item : items) {
                MockPlayers.hurt(item, ctx.level.damageSources().explosion(null, null), 100);
                MockPlayers.hurt(item, ctx.level.damageSources().cactus(), 100);
            }
            MockPlayers.hurt(blown, ctx.level.damageSources().explosion(null, null), 100);
            MockPlayers.hurt(pricked, ctx.level.damageSources().cactus(), 100);
            // One tick before the end of the vanilla lifetime.
            for (ItemEntity item : items) setAge(item, 5999);
            setAge(old, 5999);
            ctx.check("control: explosion damage destroys a diamond", !blown.isAlive(), "removed " + blown.getRemovalReason());
            ctx.check("control: cactus damage destroys a diamond", !pricked.isAlive(), "removed " + pricked.getRemovalReason());

            ctx.later(20, () -> {
                ctx.check("control: a diamond at the end of its lifetime despawns", !old.isAlive(),
                        "removed " + old.getRemovalReason() + ", age " + old.getAge());
                for (ItemEntity item : items) {
                    ctx.check(item.getItem() + " stays after explosion, cactus and its lifetime", item.isAlive()
                            && item.getAge() == -32768, "removed " + item.getRemovalReason() + ", age " + item.getAge());
                    item.discard();
                }
            });
        });
    }

    private static ItemEntity drop(SelfTest.Ctx ctx, Item item, int dx, int dz) {
        ItemEntity entity = new ItemEntity(ctx.level, ctx.origin.getX() + dx + 0.5, ctx.origin.getY() + 1,
                ctx.origin.getZ() + dz + 0.5, new ItemStack(item), 0, 0, 0);
        entity.setNoPickUpDelay();
        ctx.level.addFreshEntity(entity);
        return entity;
    }

    private static void setAge(ItemEntity entity, int age) {
        try {
            java.lang.reflect.Field field = ItemEntity.class.getDeclaredField("age");
            field.setAccessible(true);
            field.setInt(entity, age);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
