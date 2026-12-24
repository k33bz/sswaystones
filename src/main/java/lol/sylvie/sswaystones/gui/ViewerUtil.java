/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.gui;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import lol.sylvie.sswaystones.Waystones;
import lol.sylvie.sswaystones.gui.compat.FloodgateCompat;
import lol.sylvie.sswaystones.item.ModItems;
import lol.sylvie.sswaystones.storage.WaystoneRecord;
import lol.sylvie.sswaystones.util.WaystonePermissions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import org.jetbrains.annotations.Nullable;

public class ViewerUtil {
    public static HashSet<UUID> mayAccessAll = new HashSet<>();

    public static AccessMode.Permissions permissions(ServerPlayer player) {
        return new AccessMode.Permissions(
                player.getTeam() != null && WaystonePermissions.checkOrLevel(player, WaystonePermissions.CREATE_TEAM,
                        PermissionLevel.ALL),
                WaystonePermissions.checkOrLevel(player, WaystonePermissions.CREATE_GLOBAL, PermissionLevel.ALL),
                WaystonePermissions.checkOrLevel(player, WaystonePermissions.CREATE_SERVER, PermissionLevel.ADMINS));
    }

    // When each player last opened the viewer by clicking a waystone or using a
    // Portable Waystone
    private static final Map<UUID, Integer> lastInteractionOpen = new HashMap<>();

    // A viewer is opened at a waystone, or from a Portable Waystone in the
    // hand. It may be used only while that still holds. Without this a menu
    // left open kept working at any distance, so one click at a waystone was a
    // teleport to keep for later. Managers are exempt: testopen and apply open
    // and edit waystones from afar
    public static boolean mayUseViewer(ServerPlayer player, @Nullable WaystoneRecord origin) {
        if (WaystonePermissions.checkOrLevel(player, WaystonePermissions.MANAGER, PermissionLevel.ADMINS))
            return true;
        if (origin == null)
            return player.isHolding(ModItems.PORTABLE_WAYSTONE);
        return player.level().dimension().equals(origin.getWorldKey())
                && player.isWithinBlockInteractionRange(origin.getPos(), 4.0);
    }

    // Right-clicking a waystone or using a Portable Waystone. Building the
    // viewer walks every waystone on the server and nothing limits how fast a
    // client may send use-item packets, so these opens are rate limited
    public static void openFromInteraction(ServerPlayer player, @Nullable WaystoneRecord record) {
        int now = player.level().getServer().getTickCount();
        if (!WaystoneViewerLogic.openAllowed(lastInteractionOpen.get(player.getUUID()), now))
            return;
        lastInteractionOpen.put(player.getUUID(), now);
        openGui(player, record);
    }

    public static void forgetPlayer(UUID uuid) {
        lastInteractionOpen.remove(uuid);
    }

    public static void openGui(ServerPlayer player, @Nullable WaystoneRecord record) {
        if (!mayUseViewer(player, record))
            return;

        if (Waystones.isInCombat(player)) {
            player.sendOverlayMessage(
                    Component.translatable("error.sswaystones.combat_cooldown").withStyle(ChatFormatting.RED));
            return;
        }

        if (FabricLoader.getInstance().isModLoaded(FloodgateCompat.MOD_ID)
                && FloodgateCompat.openGuiOrFalse(player, record)) {
            return;
        }

        openJavaGui(player, record);
    }

    // Also how the settings menus return to the viewer when they close
    public static void openJavaGui(ServerPlayer player, @Nullable WaystoneRecord record) {
        if (!mayUseViewer(player, record))
            return;

        JavaViewerGui gui = new JavaViewerGui(player, record);
        gui.open();
    }
}
