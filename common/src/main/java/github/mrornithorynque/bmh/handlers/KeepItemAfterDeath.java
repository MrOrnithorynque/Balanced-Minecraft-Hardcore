package github.mrornithorynque.bmh.handlers;

import java.util.ArrayList;

import java.util.List;

import github.mrornithorynque.bmh.items.IEternalItem;
import github.mrornithorynque.bmh.utilities.BMHGameRules;

import net.minecraft.server.level.ServerPlayer;

import net.minecraft.world.entity.player.Player;
import net.minecraft.util.Prediction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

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
                        && serverPlayer.level().getGameRules().get(BMHGameRules.RULE_DAMAGE_ETERNAL_ITEM_WHEN_DEAD)) {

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
                serverPlayer.drop(stack, false, Prediction.SERVER_ONLY);
            }
        }
    }

    private static boolean isItemToKeep(ItemStack stack) {

        return stack.getItem() instanceof IEternalItem;
    }

    public static void write(List<ItemStack> items, ValueOutput output) {

        if (items.isEmpty()) {
            return;
        }

        ValueOutput.TypedOutputList<ItemStack> list = output.list(TAG, ItemStack.CODEC);

        for (ItemStack stack : items) {
            list.add(stack);
        }
    }

    // The list leaves out an item that no longer loads, for example when its mod is gone.
    public static List<ItemStack> read(ValueInput input) {

        List<ItemStack> items = new ArrayList<>();
        input.listOrEmpty(TAG, ItemStack.CODEC).forEach(items::add);

        return items;
    }
}
