package github.mrornithorynque.bmh.selftest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.GameRules;

/**
 * THROWAWAY (see selftest.sh): a player with a connection, placed like a joining one, for Minecraft 1.21.1.
 * The same steps as vanilla's GameTestHelper.makeMockServerPlayerInLevel.
 */
public final class MockPlayers {

    // The channel of each mock player: it keeps every packet the server sends, in order. A respawn keeps the connection.
    private static final Map<UUID, EmbeddedChannel> CHANNELS = new HashMap<>();

    private MockPlayers() {
    }

    public static ServerPlayer place(MinecraftServer server, ServerLevel level, String name) {
        return join(server, level, new GameProfile(UUID.randomUUID(), name));
    }

    /** The player leaves and joins again: the new ServerPlayer has only what the server saved. */
    public static ServerPlayer rejoin(MinecraftServer server, ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        GameProfile profile = player.getGameProfile();
        server.getPlayerList().remove(player);
        return join(server, level, profile);
    }

    private static ServerPlayer join(MinecraftServer server, ServerLevel level, GameProfile profile) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        CHANNELS.put(player.getUUID(), channel);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        endJoinImmunity(player);
        return player;
    }

    /**
     * Ends the damage immunity of a join (spawnInvulnerableTime, 60 ticks), as the 26.x copies do with their "loaded"
     * packet: a test can damage the player at once. A respawn keeps its immunity, which RespawnTest reads.
     */
    private static void endJoinImmunity(ServerPlayer player) {
        try {
            java.lang.reflect.Field field = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            field.setAccessible(true);
            field.setInt(player, 0);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    public static ServerPlayer respawn(MinecraftServer server, ServerPlayer player) {
        return server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
    }

    /** Every packet sent to this player since the last call, oldest first. */
    public static List<Packet<?>> sent(ServerPlayer player) {
        List<Packet<?>> packets = new ArrayList<>();
        EmbeddedChannel channel = CHANNELS.get(player.getUUID());
        if (channel == null) return packets;
        for (Object message = channel.readOutbound(); message != null; message = channel.readOutbound()) {
            if (message instanceof Packet<?> packet) packets.add(packet);
        }
        return packets;
    }

    // Version helpers: the calls the tests make that changed between Minecraft versions. Every copy has the same ones.

    /** The text of a title packet, or null for any other packet. */
    public static Component titleText(Packet<?> packet) {
        return packet instanceof ClientboundSetTitleTextPacket title ? title.text() : null;
    }

    /** The text of a subtitle packet, or null for any other packet. */
    public static Component subtitleText(Packet<?> packet) {
        return packet instanceof net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket subtitle ? subtitle.text() : null;
    }

    /** The data the server saves for a player (its NBT), as an opaque object: the type changes with the version. */
    public static Object saveData(ServerPlayer player) {
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        player.addAdditionalSaveData(tag);
        return tag;
    }

    /** Loads the data of saveData into the player, like a login does. */
    public static void loadData(ServerPlayer player, Object data) {
        player.readAdditionalSaveData((net.minecraft.nbt.CompoundTag) data);
    }

    private static Holder<Enchantment> sharpnessHolder(ServerLevel level) {
        return level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SHARPNESS);
    }

    public static void enchantSharpness(ServerLevel level, ItemStack stack, int value) {
        stack.enchant(sharpnessHolder(level), value);
    }

    public static int sharpness(ServerLevel level, ItemStack stack) {
        return EnchantmentHelper.getItemEnchantmentLevel(sharpnessHolder(level), stack);
    }

    /** Puts one stack in a bundle the way the Eternal Bundle stores it (the BUNDLE_CONTENTS component). */
    public static void fillBundle(ItemStack bundle, ItemStack content) {
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(content)));
    }

    public static boolean sameData(ItemStack a, ItemStack b) {
        return ItemStack.isSameItemSameComponents(a, b);
    }

    /** Kills a mock player. */
    public static void kill(ServerPlayer player) {
        player.kill();
    }

    /** Selects a hotbar slot. */
    public static void select(ServerPlayer player, int slot) {
        player.getInventory().selected = slot;
    }

    /** Puts a stack in the off hand without any equip side effect. */
    public static void setOffhand(ServerPlayer player, ItemStack stack) {
        player.getInventory().offhand.set(0, stack);
    }

    /** An iron golem without AI, added to the level: a target with 100 health that hits back at no one. */
    public static LivingEntity golem(ServerLevel level, double x, double y, double z) {
        IronGolem golem = EntityType.IRON_GOLEM.create(level);
        golem.moveTo(x, y, z, 0, 0);
        golem.setNoAi(true);
        level.addFreshEntity(golem);
        return golem;
    }

    /** A husk without AI, added to the level: an Enemy that the Eternal Sword's echo can pick, and that hits back at no one. */
    public static LivingEntity husk(ServerLevel level, double x, double y, double z) {
        Husk husk = EntityType.HUSK.create(level);
        husk.moveTo(x, y, z, 0, 0);
        husk.setNoAi(true);
        level.addFreshEntity(husk);
        return husk;
    }

    /** The world spawn point. */
    public static BlockPos worldSpawn(ServerLevel level) {
        return level.getSharedSpawnPos();
    }

    // A game rule key is a GameRules.Key up to 1.21.1 and a GameRule on 26.1: the tests hold it as an Object.

    @SuppressWarnings("unchecked")
    public static boolean getRule(MinecraftServer server, Object key) {
        return server.getGameRules().getRule((GameRules.Key<GameRules.BooleanValue>) key).get();
    }

    @SuppressWarnings("unchecked")
    public static void setRule(MinecraftServer server, Object key, boolean value) {
        server.getGameRules().getRule((GameRules.Key<GameRules.BooleanValue>) key).set(value, server);
    }

    /** The key of vanilla's reducedDebugInfo rule. */
    public static Object reducedDebugInfoRule() {
        return GameRules.RULE_REDUCEDDEBUGINFO;
    }

    /** The paths of the recipes in the bmh namespace, sorted. */
    public static Set<String> bmhRecipes(MinecraftServer server) {
        return server.getRecipeManager().getRecipeIds()
                .filter(id -> id.getNamespace().equals("bmh"))
                .map(id -> id.getPath())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /** The Haste effect of a player, or null. */
    public static MobEffectInstance haste(ServerPlayer player) {
        return player.getEffect(MobEffects.DIG_SPEED);
    }

    /** The Resistance effect of a player, or null. */
    public static MobEffectInstance resistance(ServerPlayer player) {
        return player.getEffect(MobEffects.DAMAGE_RESISTANCE);
    }

    /** Shift-clicks a slot of a menu like a player: the result of a smithing table or an anvil goes to the inventory. */
    public static void quickMove(AbstractContainerMenu menu, int slot, ServerPlayer player) {
        menu.clicked(slot, 0, ClickType.QUICK_MOVE, player);
    }

    /** True when the entity has this command tag. */
    public static boolean hasTag(Entity entity, String tag) {
        return entity.getTags().contains(tag);
    }

    /**
     * ServerPlayer.spawnInvulnerableTime, private on this version: read by reflection (Mojang names in dev). BMH sets it
     * to 200 after a distant respawn, vanilla to 60.
     */
    public static int immunityTicks(ServerPlayer player) {
        try {
            java.lang.reflect.Field field = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            field.setAccessible(true);
            return field.getInt(player);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The block of a red bed (26.4 groups the colored blocks). */
    public static net.minecraft.world.level.block.Block redBed() {
        return net.minecraft.world.level.block.Blocks.RED_BED;
    }

    /** Fires vanilla's tick advancement trigger for a player (26.4 moved the class of the triggers). */
    public static void triggerTick(ServerPlayer player) {
        net.minecraft.advancements.CriteriaTriggers.TICK.trigger(player);
    }

    /** Damages an entity, as the server does it. */
    public static void hurt(Entity target, net.minecraft.world.damagesource.DamageSource source, float amount) {
        target.hurt(source, amount);
    }

    /** A cow without AI, added to the level: a mob that can hold a totem. */
    public static LivingEntity cow(ServerLevel level, double x, double y, double z) {
        net.minecraft.world.entity.animal.Cow cow = EntityType.COW.create(level);
        cow.moveTo(x, y, z, 0, 0);
        cow.setNoAi(true);
        level.addFreshEntity(cow);
        return cow;
    }

    /** The custom data of a stack as SNBT text, or "" when it has none. */
    public static String customDataText(ItemStack stack) {
        net.minecraft.world.item.component.CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? "" : data.copyTag().toString();
    }

    /** The text of an action bar packet, or null for any other packet. */
    public static Component overlayText(Packet<?> packet) {
        if (packet instanceof net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket bar) return bar.text();
        if (packet instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat && chat.overlay()) return chat.content();
        return null;
    }

    /** The text of a chat packet (not the action bar), or null for any other packet. */
    public static Component chatText(Packet<?> packet) {
        return packet instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat && !chat.overlay()
                ? chat.content()
                : null;
    }

    /**
     * Runs a command (no slash) with the command source of this player, as the server does for a command that its client
     * sends. It skips the chat checks of the connection, which never ticks for a mock player.
     */
    public static void command(ServerPlayer player, String command) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
    }

    /** Sets the time of the Overworld, in ticks since the world began. */
    public static void setDayTime(MinecraftServer server, long ticks) {
        server.overworld().setDayTime(ticks);
    }

    /** The time of the Overworld, in ticks since the world began. */
    public static long dayTime(ServerLevel level) {
        return level.getDayTime();
    }

    /** The key of vanilla's daylight cycle rule. */
    public static Object advanceTimeRule() {
        return GameRules.RULE_DAYLIGHT;
    }

    /** A number key press on a menu slot: the slot and the hotbar slot swap their stacks. */
    public static void swapWithHotbar(AbstractContainerMenu menu, int slot, int hotbar, ServerPlayer player) {
        menu.clicked(slot, hotbar, ClickType.SWAP, player);
    }
}
