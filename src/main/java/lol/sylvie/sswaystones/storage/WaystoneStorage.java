/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.storage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.*;
import lol.sylvie.sswaystones.Waystones;
import lol.sylvie.sswaystones.util.NameGenerator;
import lol.sylvie.sswaystones.util.WaystonePermissions;
import lol.sylvie.sswaystones.worldgen.Landmarks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.minecraft.world.scores.PlayerTeam;

public class WaystoneStorage extends SavedData {
    public HashMap<String, WaystoneRecord> waystones;
    public HashMap<UUID, PlayerData> players;

    public WaystoneStorage() {
        this(new HashMap<>(), new HashMap<>());
    }

    public WaystoneStorage(Map<String, WaystoneRecord> waystones, Map<UUID, PlayerData> players) {
        this.waystones = new HashMap<>(waystones);
        this.players = new HashMap<>(players);
    }

    public static final Codec<WaystoneStorage> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.unboundedMap(Codec.STRING, WaystoneRecord.CODEC).fieldOf("waystones")
                    .forGetter(WaystoneStorage::getWaystones),
            Codec.unboundedMap(UUIDUtil.AUTHLIB_CODEC, PlayerData.CODEC).fieldOf("players")
                    .forGetter(WaystoneStorage::getPlayers))
            .apply(instance, WaystoneStorage::new));

    private static final SavedDataType<WaystoneStorage> TYPE = new SavedDataType<>(Waystones.id("waystones"),
            WaystoneStorage::new, CODEC, null);

    public Map<String, WaystoneRecord> getWaystones() {
        return waystones;
    }

    public Map<UUID, PlayerData> getPlayers() {
        return players;
    }

    // The store the setters report to through StorageChanges
    private static WaystoneStorage tracked;

    public static WaystoneStorage getServerState(MinecraftServer server) {
        SavedDataStorage persistentStateManager = server.getDataStorage();
        WaystoneStorage state = persistentStateManager.computeIfAbsent(TYPE);

        // This used to mark the store dirty on every read. An edit made after
        // an autosave was then lost unless something read the store again
        // before the server stopped, and the file was rewritten at every
        // autosave whether or not anything had changed. Now the setters mark it
        // (see StorageChanges)
        if (tracked != state) {
            tracked = state;
            StorageChanges.listen(state::setDirty);
        }

        return state;
    }

    public static Identifier id() {
        return TYPE.id();
    }

    public static PlayerData getPlayerState(ServerPlayer player) {
        WaystoneStorage serverState = getServerState(Objects.requireNonNull(player.level().getServer()));

        return serverState.players.computeIfAbsent(player.getUUID(), uuid -> new PlayerData());
    }

    // Utility functions
    public WaystoneRecord getWaystone(String hash) {
        return this.waystones.get(hash);
    }

    public List<WaystoneRecord> getAccessibleWaystones(ServerPlayer player, WaystoneRecord record) {
        // Get all waystones that the player can access
        // Sorted by name, though prioritize server owned waystones
        // This runs on every viewer open and walks every waystone on the
        // server, so what the player can reach is looked up once here, not once
        // per waystone
        boolean seesAll = WaystoneRecord.AccessSettings.seesAll(player);
        PlayerData data = getPlayerState(player);
        PlayerTeam team = player.getTeam();
        String teamName = team == null ? null : team.getName();

        return this.waystones.values().stream()
                .filter(waystone -> waystone != record && waystone.getAccessSettings().canAccess(seesAll,
                        data.hasDiscovered(waystone.getHash()), teamName))
                .sorted(Comparator.comparing((WaystoneRecord waystone) -> !waystone.getAccessSettings().isServerOwned())
                        .thenComparing(WaystoneRecord::getWaystoneName))
                .toList();
    }

    private static boolean hasCreatePermission(ServerPlayer player) {
        if (WaystonePermissions.checkOrLevel(player, WaystonePermissions.CREATE_PLACE, PermissionLevel.ALL))
            return true;
        player.sendSystemMessage(
                Component.translatable("error.sswaystones.no_create_permission").withStyle(ChatFormatting.RED));
        return false;
    }

    // Whether the player may place a waystone: the permission and the per-player
    // limit. Tells the player why not. WaystoneBlockItem asks before the block
    // is placed, so a refused placement leaves nothing behind
    public boolean mayCreate(ServerPlayer player) {
        if (!hasCreatePermission(player))
            return false;

        int waystoneLimit = Waystones.configuration.getInstance().waystoneLimit;
        int waystoneCount = (int) waystones.values().stream()
                .filter(w -> w.getOwnerUUID().equals(player.getUUID()) && !w.getAccessSettings().isServerOwned())
                .count();
        if (waystoneLimit != 0 && waystoneCount >= waystoneLimit && !WaystonePermissions.checkOrLevel(player,
                WaystonePermissions.MANAGER_NO_LIMIT, PermissionLevel.ADMINS)) {
            player.sendSystemMessage(
                    Component.translatable("error.sswaystones.reached_limit").withStyle(ChatFormatting.RED));
            return false;
        }
        return true;
    }

    // A waystone the player placed
    public WaystoneRecord createWaystone(BlockPos pos, Level world, ServerPlayer player) {
        return mayCreate(player) ? register(pos, world, player) : null;
    }

    // A waystone block nobody placed: a village shrine, or one set by command.
    // The first player to use it owns it. The limit is not applied here: it
    // caps what a player builds, and a player at the limit was locked out of
    // every unclaimed shrine until somebody else had clicked it
    public WaystoneRecord claimWaystone(BlockPos pos, Level world, ServerPlayer player) {
        return hasCreatePermission(player) ? register(pos, world, player) : null;
    }

    // A waystone that generated in a landmark (see Landmarks), found by this
    // player. It belongs to the server: everyone can travel to it from now
    // on, only someone with the server permission can break or edit it, and
    // it counts toward nobody's limit. Finding it needs no permission, the
    // player is not making a waystone
    public WaystoneRecord registerLandmark(BlockPos pos, Level world, ServerPlayer finder, String marker) {
        Landmarks.Kind kind = Landmarks.of(marker);
        Identifier iconId = Identifier.tryParse(kind.icon());
        Item icon = iconId == null
                ? Items.PLAYER_HEAD
                : BuiltInRegistries.ITEM.getOptional(iconId).orElse(Items.PLAYER_HEAD);
        return register(pos, world, finder, kind.nameFor(NameGenerator.generateName()),
                new WaystoneRecord.AccessSettings(false, true, ""), icon);
    }

    private WaystoneRecord register(BlockPos pos, Level world, ServerPlayer player) {
        return register(pos, world, player, NameGenerator.generateName(),
                new WaystoneRecord.AccessSettings(false, false, ""), Items.PLAYER_HEAD);
    }

    private WaystoneRecord register(BlockPos pos, Level world, ServerPlayer player, String name,
            WaystoneRecord.AccessSettings access, Item icon) {
        WaystoneRecord record = new WaystoneRecord(player.getUUID(), player.getName().getString(), name, pos,
                world.dimension(), access, icon);
        String hash = record.getHash();
        this.waystones.put(hash, record);
        this.setDirty();

        getPlayerState(player).discover(hash);

        return record;
    }

    // Make all players forget about waystone
    public void amnesiaWaystone(WaystoneRecord record) {
        String hash = record.getHash();

        for (PlayerData playerData : this.players.values()) {
            playerData.forget(hash);
        }
    }

    // Remove all traces of waystone
    public void destroyWaystone(WaystoneRecord record) {
        amnesiaWaystone(record);

        if (this.waystones.remove(record.getHash()) != null)
            this.setDirty();
    }
}
