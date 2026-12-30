package github.mrornithorynque.bmh.handlers;

import java.util.ArrayList;

import java.util.List;

import github.mrornithorynque.bmh.items.IEternalItem;
import github.mrornithorynque.bmh.utilities.BMHGameRules;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

public class KeepItemAfterDeath {

    private static final String TAG = "bmh_kept_items";

    /**
     * The Eternal Items that a player gets back at the next respawn. mixin/C_ServerPlayerMixin saves them with the
     * player, so they stay when the player leaves or the server stops on the death screen.
     */
    public interface Holder {

        List<ItemStack> bmh$getKeptItems();

        void bmh$setKeptItems(List<ItemStack> items);
    }

    // Called when a player dies, before the inventory drops.
    public static void onPlayerDeath(ServerPlayer serverPlayer) {
        // Add to the list: it can hold items from a death that another mod cancelled.
        List<ItemStack> savedItems = new ArrayList<>(((Holder) serverPlayer).bmh$getKeptItems());

        for (int i = 0; i < serverPlayer.getInventory().getContainerSize(); i++) {
            ItemStack stack = serverPlayer.getInventory().getItem(i);

            if (isItemToKeep(stack)) {

                if ((serverPlayer.gameMode.getGameModeForPlayer() == GameType.SURVIVAL)
                        && serverPlayer.serverLevel().getGameRules()
                                .getBoolean(BMHGameRules.RULE_DAMAGE_ETERNAL_ITEM_WHEN_DEAD)) {

                    IEternalItem eternalItem = (IEternalItem) stack.getItem();
                    eternalItem.reduceDurability(stack, 7);
                }

                savedItems.add(stack.copy());
                serverPlayer.getInventory().removeItem(stack);
            }
        }

        ((Holder) serverPlayer).bmh$setKeptItems(savedItems);
    }

    public static void onPlayerRespawn(Player player) {

        if (player instanceof ServerPlayer serverPlayer) {
            giveBack(serverPlayer);
        }
    }

    // A revival mod can cancel a death after onPlayerDeath took the items. A player who lives gets them back.
    public static void onPlayerTick(ServerPlayer serverPlayer) {

        if (!serverPlayer.isDeadOrDying()) {
            giveBack(serverPlayer);
        }
    }

    private static void giveBack(ServerPlayer serverPlayer) {

        List<ItemStack> savedItems = ((Holder) serverPlayer).bmh$getKeptItems();

        if (savedItems.isEmpty()) {
            return;
        }

        ((Holder) serverPlayer).bmh$setKeptItems(new ArrayList<>());

        for (ItemStack stack : savedItems) {

            // With a full inventory, the item falls at the feet of the player. An Eternal Item does not despawn.
            if (!serverPlayer.getInventory().add(stack)) {
                serverPlayer.drop(stack, false);
            }
        }
    }

    private static boolean isItemToKeep(ItemStack stack) {

        return stack.getItem() instanceof IEternalItem;
    }

    public static void write(List<ItemStack> items, CompoundTag tag, HolderLookup.Provider registries) {

        if (items.isEmpty()) {
            return;
        }

        ListTag list = new ListTag();

        for (ItemStack stack : items) {
            list.add(stack.save(registries));
        }

        tag.put(TAG, list);
    }

    public static List<ItemStack> read(CompoundTag tag, HolderLookup.Provider registries) {

        ListTag list = tag.getList(TAG, Tag.TAG_COMPOUND);
        List<ItemStack> items = new ArrayList<>();

        for (int i = 0; i < list.size(); i++) {
            // Empty when the mod of the item is gone.
            ItemStack.parse(registries, list.getCompound(i)).ifPresent(items::add);
        }

        return items;
    }
}
