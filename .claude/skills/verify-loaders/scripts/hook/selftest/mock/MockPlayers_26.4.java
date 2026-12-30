package github.mrornithorynque.bmh.selftest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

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
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * THROWAWAY (see selftest.sh): a player with a connection, placed like a joining one, for Minecraft 26.4 (built on 26.4.1).
 * The same steps as vanilla's GameTestHelper.makeMockServerPlayerInLevel.
 */
public final class MockPlayers {

    // The channel of each mock player: it keeps every packet the server sends, in order. A respawn keeps the connection.
    private static final Map<UUID, EmbeddedChannel> CHANNELS = new HashMap<>();

    private MockPlayers() {
    }

    public static ServerPlayer place(MinecraftServer server, ServerLevel level, String name) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
        ServerPlayer player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        CHANNELS.put(player.getUUID(), channel);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        clientLoaded(player);
        return player;
    }

    /**
     * Since 26.1 a player takes no damage, not even /kill, until its client says that it has loaded (hasClientLoaded):
     * 60 ticks after a join, and after a death until the Respawn command. A real client sends ServerboundPlayerLoadedPacket
     * then. The mock does the same, or it could not die.
     */
    private static void clientLoaded(ServerPlayer player) {
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
    }

    /**
     * The Respawn button: the same packet that a client sends, so the connection also forgets that it waits for the respawn.
     * BMH holds that packet while its background search for the landing spot runs, and the connection's tick drives the
     * search. The server never ticks the connection of a mock player, so the mock drives the search itself, with the server
     * waiting the way vanilla waits for a chunk (managedBlock), until the held packet is answered.
     */
    public static ServerPlayer respawn(MinecraftServer server, ServerPlayer player) {
        ServerGamePacketListenerImpl connection = player.connection;
        connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        if (connection.getPlayer() == player && player.getHealth() <= 0.0F) {
            long deadline = System.currentTimeMillis() + 60_000L;
            server.managedBlock(() -> {
                github.mrornithorynque.bmh.handlers.RespawnSearch.tick(player);
                return connection.getPlayer() != player || System.currentTimeMillis() > deadline;
            });
        }
        ServerPlayer back = connection.getPlayer();
        clientLoaded(back);
        return back;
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
        net.minecraft.world.level.storage.TagValueOutput output = net.minecraft.world.level.storage.TagValueOutput
                .createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, player.registryAccess());
        player.saveWithoutId(output);
        return output.buildResult();
    }

    /** Loads the data of saveData into the player, like a login does. */
    public static void loadData(ServerPlayer player, Object data) {
        player.load(net.minecraft.world.level.storage.TagValueInput.create(
                net.minecraft.util.ProblemReporter.DISCARDING, player.registryAccess(), (net.minecraft.nbt.CompoundTag) data));
    }

    private static Holder<Enchantment> sharpnessHolder(ServerLevel level) {
        return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS);
    }

    public static void enchantSharpness(ServerLevel level, ItemStack stack, int value) {
        stack.enchant(sharpnessHolder(level), value);
    }

    public static int sharpness(ServerLevel level, ItemStack stack) {
        return EnchantmentHelper.getItemEnchantmentLevel(sharpnessHolder(level), stack);
    }

    /** Puts one stack in a bundle the way the Eternal Bundle stores it (the BUNDLE_CONTENTS component). */
    public static void fillBundle(ItemStack bundle, ItemStack content) {
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(ItemStackTemplate.fromNonEmptyStack(content))));
    }

    public static boolean sameData(ItemStack a, ItemStack b) {
        return ItemStack.isSameItemSameComponents(a, b);
    }

    /** Kills a mock player. */
    public static void kill(ServerPlayer player) {
        player.kill(player.level());
    }

    /** Selects a hotbar slot. */
    public static void select(ServerPlayer player, int slot) {
        player.getInventory().setSelectedSlot(slot);
    }

    /** Puts a stack in the off hand without any equip side effect. */
    public static void setOffhand(ServerPlayer player, ItemStack stack) {
        player.getInventory().setItem(Inventory.SLOT_OFFHAND, stack);
    }

    /** An iron golem without AI, added to the level: a target with 100 health that hits back at no one. */
    public static LivingEntity golem(ServerLevel level, double x, double y, double z) {
        IronGolem golem = net.minecraft.world.entity.EntityTypes.IRON_GOLEM.create(level, EntitySpawnReason.COMMAND);
        golem.snapTo(x, y, z, 0, 0);
        golem.setNoAi(true);
        level.addFreshEntity(golem);
        return golem;
    }

    /** A husk without AI, added to the level: an Enemy that the Eternal Sword's echo can pick, and that hits back at no one. */
    public static LivingEntity husk(ServerLevel level, double x, double y, double z) {
        // 26.4 makes no monster in Peaceful. Another part of the same test can set Peaceful, so skip the check.
        Husk husk = net.minecraft.world.entity.EntityTypes.HUSK.create(level,
                new net.minecraft.world.entity.EntitySpawnRequest(EntitySpawnReason.COMMAND, true));
        husk.snapTo(x, y, z, 0, 0);
        husk.setNoAi(true);
        level.addFreshEntity(husk);
        return husk;
    }

    /** The world spawn point. */
    public static BlockPos worldSpawn(ServerLevel level) {
        return level.getRespawnData().pos();
    }

    // A game rule key is a GameRules.Key up to 1.21.1 and a GameRule on 26.1: the tests hold it as an Object.

    @SuppressWarnings("unchecked")
    public static boolean getRule(MinecraftServer server, Object key) {
        return server.getGameRules().get((GameRule<Boolean>) key);
    }

    @SuppressWarnings("unchecked")
    public static void setRule(MinecraftServer server, Object key, boolean value) {
        server.getGameRules().set((GameRule<Boolean>) key, value, server);
    }

    /** The key of vanilla's reducedDebugInfo rule. */
    public static Object reducedDebugInfoRule() {
        return GameRules.REDUCED_DEBUG_INFO;
    }

    /** The paths of the recipes in the bmh namespace, sorted. */
    public static Set<String> bmhRecipes(MinecraftServer server) {
        Set<String> paths = new TreeSet<>();
        for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
            Identifier id = holder.id().identifier();
            if (id.getNamespace().equals("bmh")) paths.add(id.getPath());
        }
        return paths;
    }

    /** The Haste effect of a player, or null. */
    public static MobEffectInstance haste(ServerPlayer player) {
        return player.getEffect(MobEffects.HASTE);
    }

    /** The Resistance effect of a player, or null. */
    public static MobEffectInstance resistance(ServerPlayer player) {
        return player.getEffect(MobEffects.RESISTANCE);
    }

    /** Shift-clicks a slot of a menu like a player: the result of a smithing table or an anvil goes to the inventory. */
    public static void quickMove(AbstractContainerMenu menu, int slot, ServerPlayer player) {
        menu.clicked(slot, 0, ContainerInput.QUICK_MOVE, player);
    }

    /** True when the entity has this command tag. */
    public static boolean hasTag(Entity entity, String tag) {
        return entity.entityTags().contains(tag);
    }

    /**
     * The ticks of damage immunity a player has left after a respawn. BMH sets 200 after a distant respawn. 26.1 removed
     * vanilla's counter (ServerPlayer.spawnInvulnerableTime), so this reads the private counter that BMH's
     * F_ServerPlayerJourneyMixin adds: 0 when no journey shield is on, and vanilla's 60 does not show here.
     */
    public static int immunityTicks(ServerPlayer player) {
        try {
            java.lang.reflect.Field field = ServerPlayer.class.getDeclaredField("bmh$journeyTicks");
            field.setAccessible(true);
            return field.getInt(player);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The block of a red bed (26.4 groups the colored blocks). */
    public static net.minecraft.world.level.block.Block redBed() {
        return net.minecraft.world.level.block.Blocks.BED.red();
    }

    /** Fires vanilla's tick advancement trigger for a player (26.4 moved the class of the triggers). */
    public static void triggerTick(ServerPlayer player) {
        net.minecraft.advancements.triggers.CriteriaTriggers.TICK.trigger(player);
    }

    /** Damages an entity, as the server does it. */
    public static void hurt(Entity target, net.minecraft.world.damagesource.DamageSource source, float amount) {
        target.hurtServer((ServerLevel) target.level(), source, amount);
    }

    /** A cow without AI, added to the level: a mob that can hold a totem. */
    public static LivingEntity cow(ServerLevel level, double x, double y, double z) {
        net.minecraft.world.entity.animal.cow.Cow cow = net.minecraft.world.entity.EntityTypes.COW.create(level, EntitySpawnReason.COMMAND);
        cow.snapTo(x, y, z, 0, 0);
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

    /** The command (no slash) that the client of this player sends: the server parses and runs it as typed. */
    public static void command(ServerPlayer player, String command) {
        decayCommandSpam(player.connection);
        player.connection.handleChatCommand(new net.minecraft.network.protocol.game.ServerboundChatCommandPacket(command));
    }

    /**
     * Each command raises the spam counter of the connection, and each tick of the connection lowers it. The server never
     * ticks the connection of a mock player: without this, vanilla disconnects the mock at its tenth command. One call is
     * worth one second of ticks.
     */
    private static void decayCommandSpam(ServerGamePacketListenerImpl connection) {
        try {
            java.lang.reflect.Field field = ServerGamePacketListenerImpl.class.getDeclaredField("commandSpamThrottler");
            field.setAccessible(true);
            net.minecraft.util.TickThrottler throttler = (net.minecraft.util.TickThrottler) field.get(connection);
            for (int i = 0; i < 20; i++) throttler.tick();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Sets the time of the Overworld clock, in ticks since the world began. */
    public static void setDayTime(MinecraftServer server, long ticks) {
        server.clockManager().setTotalTicks(server.registryAccess().getOrThrow(net.minecraft.world.clock.WorldClocks.OVERWORLD), ticks);
    }

    /** The time of the Overworld clock, in ticks since the world began. */
    public static long dayTime(ServerLevel level) {
        return level.getOverworldClockTime();
    }

    /** The key of vanilla's daylight cycle rule. */
    public static Object advanceTimeRule() {
        return GameRules.ADVANCE_TIME;
    }

    /** A number key press on a menu slot: the slot and the hotbar slot swap their stacks. */
    public static void swapWithHotbar(AbstractContainerMenu menu, int slot, int hotbar, ServerPlayer player) {
        menu.clicked(slot, hotbar, ContainerInput.SWAP, player);
    }

    /**
     * The player leaves and joins again with the same profile. The leave saves the player to disk. The join loads that
     * file into a new ServerPlayer, as the server does before it places a player who logs in.
     */
    public static ServerPlayer rejoin(MinecraftServer server, ServerPlayer player) {
        GameProfile profile = player.getGameProfile();
        ServerLevel level = player.level();
        server.getPlayerList().remove(player);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer back = new ServerPlayer(server, level, profile, cookie.clientInformation());
        net.minecraft.nbt.CompoundTag data = server.getPlayerList().loadPlayerData(back.nameAndId())
                .orElseThrow(() -> new IllegalStateException("no saved data for " + profile.name()));
        loadData(back, data);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        CHANNELS.put(back.getUUID(), new EmbeddedChannel(connection));
        server.getPlayerList().placeNewPlayer(connection, back, cookie);
        clientLoaded(back);
        return back;
    }
}
