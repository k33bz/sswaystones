/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.gui;

import eu.pb4.sgui.api.ClickType;
import eu.pb4.sgui.api.elements.GuiElementBuilder;
import eu.pb4.sgui.api.gui.*;
import java.util.ArrayList;
import java.util.List;
import lol.sylvie.sswaystones.Waystones;
import lol.sylvie.sswaystones.storage.PlayerData;
import lol.sylvie.sswaystones.storage.WaystoneRecord;
import lol.sylvie.sswaystones.storage.WaystoneStorage;
import lol.sylvie.sswaystones.util.WaystoneColors;
import lol.sylvie.sswaystones.util.WaystonePermissions;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.scores.PlayerTeam;
import org.jetbrains.annotations.Nullable;

public class JavaViewerGui extends SimpleGui {
    private static final int ITEMS_PER_PAGE = WaystoneViewerLogic.ITEMS_PER_PAGE;
    private final WaystoneRecord waystone;
    private int pageIndex = 0;

    private final List<WaystoneRecord> accessible;
    private final int maxPages;

    public JavaViewerGui(ServerPlayer player, @Nullable WaystoneRecord waystone) {
        super(MenuType.GENERIC_9x6, player, false);
        this.waystone = waystone;

        WaystoneStorage storage = WaystoneStorage.getServerState(player.level().getServer());
        this.accessible = storage.getAccessibleWaystones(player, waystone);
        this.maxPages = WaystoneViewerLogic.maxPages(this.accessible.size());

        this.updateMenu();
    }

    public void updateMenu() {
        // If there are no other waystones this will display as 0
        if (waystone != null) {
            this.setTitle(Component.literal(String.format("%s [%s] (%s/%s)", waystone.getWaystoneName(),
                    waystone.getOwnerName(), pageIndex + 1, maxPages)));
        } else {
            this.setTitle(Component.literal(String.format("Waystones (%s/%s)", pageIndex + 1, maxPages)));
        }

        int offset = ITEMS_PER_PAGE * pageIndex;

        for (int i = 0; i < ITEMS_PER_PAGE; i++) {
            this.clearSlot(i);
        }

        for (int i = offset; i < this.accessible.size(); i++) {
            WaystoneRecord record = this.accessible.get(i);
            int slot = i - offset;
            if (slot >= 45)
                break;

            TextColor nameColor = WaystoneColors.nameColor(record, player.level().getScoreboard());
            GuiElementBuilder element = new GuiElementBuilder(record.getIconOrHead(player.level().getServer()))
                    .setName(record.getWaystoneText().copy().withStyle(style -> style.withColor(nameColor)));

            List<Component> lore = new ArrayList<>();
            if (!record.getAccessSettings().isServerOwned())
                lore.add(Component.nullToEmpty(record.getOwnerName()));
            else
                element.glow(true);

            lore.add(Component.translatable("gui.sswaystones.entry_teleport").withStyle(ChatFormatting.GRAY));
            boolean ownedByViewer = record.getOwnerUUID().equals(player.getUUID());
            if (WaystoneViewerLogic.showForgetLore(record.getAccessSettings().isEffectivelyGlobal(), ownedByViewer))
                lore.add(Component.translatable("gui.sswaystones.entry_forget").withStyle(ChatFormatting.DARK_GRAY));
            element.setLore(lore);

            element.setCallback((index, type, action, gui) -> {
                if (type.isRight) {
                    WaystoneStorage storage = WaystoneStorage.getServerState(player.level().getServer());
                    if (WaystoneViewerLogic.canForget(record.getAccessSettings().isEffectivelyGlobal(),
                            record.getOwnerUUID().equals(player.getUUID()),
                            storage.waystones.containsKey(record.getHash())))
                        new ConfirmDeleteGui(waystone, record, player).open();
                } else {
                    // onTick closes a stale menu, but a click can arrive in the
                    // same tick as the move away
                    if (ViewerUtil.mayUseViewer(player, waystone))
                        record.handleTeleport(player);
                    gui.close();
                }
            });

            this.setSlot(slot, element);
        }

        for (int i = 45; i < 54; i++) {
            this.setSlot(i, new GuiElementBuilder(Items.STAINED_GLASS_PANE.gray()).setName(Component.empty()));
        }

        if (maxPages > 1) {
            this.setSlot(45,
                    new GuiElementBuilder(Items.PLAYER_HEAD).setProfileSkinTexture(IconConstants.ARROW_LEFT)
                            .setName(Component.translatable("gui.sswaystones.page_previous"))
                            .setCallback((index, type, action, gui) -> previousPage()));

            this.setSlot(47,
                    new GuiElementBuilder(Items.PLAYER_HEAD).setProfileSkinTexture(IconConstants.ARROW_RIGHT)
                            .setName(Component.translatable("gui.sswaystones.page_next"))
                            .setCallback((index, type, action, gui) -> nextPage()));
        }

        // Waystone settings
        if (waystone == null)
            return;

        if (waystone.canPlayerEdit(player)) {
            if (WaystonePermissions.checkOrLevel(player, WaystonePermissions.MANAGER, PermissionLevel.ADMINS)
                    && !waystone.getOwnerUUID().equals(player.getUUID())) {
                this.setSlot(50, new GuiElementBuilder(Items.PLAYER_HEAD).setProfileSkinTexture(IconConstants.CHEST)
                        .setName(Component.translatable("gui.sswaystones.steal_waystone").withStyle(ChatFormatting.RED))
                        .setCallback((index, type, action, gui) -> {
                            // Rights are checked again on click, the menu may be stale
                            if (!WaystonePermissions.checkOrLevel(player, WaystonePermissions.MANAGER,
                                    PermissionLevel.ADMINS))
                                return;
                            waystone.setOwner(player);
                            this.updateMenu();
                        }));
            }

            // Setting menus. A global waystone always shows the globe, so no icon change
            WaystoneRecord.AccessSettings acc = waystone.getAccessSettings();
            boolean iconOverridden = Waystones.configuration.getInstance().accessModeIcons
                    && AccessMode.fromSettings(acc.isServerOwned(), acc.isGlobal(), acc.hasTeam()) == AccessMode.GLOBAL;
            if (iconOverridden) {
                this.setSlot(51,
                        new GuiElementBuilder(waystone.getIconOrHead(player.level().getServer()))
                                .setName(Component.translatable("gui.sswaystones.change_icon")
                                        .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.STRIKETHROUGH))
                                .setLore(List.of(Component.translatable("gui.sswaystones.icon_overridden")
                                        .withStyle(ChatFormatting.GRAY)))
                                .setCallback((index, type, action, gui) -> {
                                }));
            } else {
                this.setSlot(51, new GuiElementBuilder(waystone.getIconOrHead(player.level().getServer()))
                        .setName(Component.translatable("gui.sswaystones.change_icon").withStyle(ChatFormatting.YELLOW))
                        .glow().setCallback((index, type, action, gui) -> new IconGui(waystone, player).open()));
            }

            this.setSlot(52, new GuiElementBuilder(Items.NAME_TAG)
                    .setName(Component.translatable("gui.sswaystones.change_name").withStyle(ChatFormatting.YELLOW))
                    .setCallback(
                            (index, type, action, gui) -> openSettings(() -> new NameGui(waystone, player).open())));

            this.setSlot(53,
                    new GuiElementBuilder(Items.CARTOGRAPHY_TABLE)
                            .setName(Component.translatable("gui.sswaystones.access_settings")
                                    .withStyle(ChatFormatting.LIGHT_PURPLE))
                            .setCallback((index, type, action,
                                    gui) -> openSettings(() -> new AccessSettingsGui(waystone, player).open())));
        }
    }

    // In dialog mode every settings button opens the one dialog
    private void openSettings(Runnable sgui) {
        if (Waystones.configuration.useDialogUi()) {
            this.close();
            SettingsDialog.open(player, waystone);
        } else {
            sgui.run();
        }
    }

    // Closes once the player has left the waystone or put the Portable Waystone
    // away (ViewerUtil.mayUseViewer)
    @Override
    public void onTick() {
        super.onTick();
        if (!ViewerUtil.mayUseViewer(player, waystone))
            this.close();
    }

    public void previousPage() {
        pageIndex = WaystoneViewerLogic.previousPage(pageIndex, maxPages);
        this.updateMenu();
    }

    public void nextPage() {
        pageIndex = WaystoneViewerLogic.nextPage(pageIndex, maxPages);
        this.updateMenu();
    }

    protected static class NameGui extends AnvilInputGui {
        private final WaystoneRecord waystone;

        public NameGui(WaystoneRecord waystone, ServerPlayer player) {
            super(player, false);
            this.waystone = waystone;

            this.setDefaultInputValue(waystone.getWaystoneName());
            this.setSlot(1,
                    new GuiElementBuilder(Items.PLAYER_HEAD).setProfileSkinTexture(IconConstants.CANCEL)
                            .setName(Component.translatable("gui.back"))
                            .setCallback((index, type, action, gui) -> gui.close()));

            this.setSlot(2, new GuiElementBuilder(Items.PLAYER_HEAD).setProfileSkinTexture(IconConstants.CHECKMARK)
                    .setName(CommonComponents.GUI_DONE).setCallback((index, type, action, gui) -> {
                        String input = this.getInput();
                        // Rights are checked again on submit, they may have changed while typing
                        if (waystone.canPlayerEdit(player))
                            waystone.setWaystoneName(input);
                        gui.close();
                    }));

            this.setTitle(Component.translatable("gui.sswaystones.change_name_title"));
        }

        @Override
        public void onTick() {
            super.onTick();
            if (!ViewerUtil.mayUseViewer(player, waystone))
                this.close();
        }

        @Override
        public void close() {
            super.close();
            ViewerUtil.openJavaGui(player, waystone);
        }
    }

    protected static class IconGui extends SimpleGui {
        private final WaystoneRecord waystone;

        public IconGui(WaystoneRecord waystone, ServerPlayer player) {
            super(MenuType.GENERIC_3x3, player, false);
            this.waystone = waystone;
            this.updateMenu();
            this.setTitle(Component.translatable("gui.sswaystones.change_icon_title"));
        }

        private void updateMenu() {
            for (int i = 0; i < 9; i++) {
                this.setSlot(i, new GuiElementBuilder(Items.STAINED_GLASS_PANE.gray()).setName(Component
                        .translatable("gui.sswaystones.change_icon_instruction").withStyle(ChatFormatting.GRAY)));
            }
            this.setSlot(4, waystone.getIconOrHead(player.level().getServer()));
        }

        @Override
        public boolean onAnyClick(int index, ClickType type, ContainerInput action) {
            if (index > 8 && action.equals(ContainerInput.PICKUP)) {
                if (index > 35)
                    index -= 36; // Get hotbar slot
                ItemStack stack = player.getInventory().getItem(index);

                if (!stack.is(Items.AIR)) {
                    if (waystone.canPlayerEdit(player))
                        waystone.setIcon(stack.getItem());
                    this.close();
                }
            }
            return super.onAnyClick(index, type, action);
        }

        @Override
        public void onTick() {
            super.onTick();
            if (!ViewerUtil.mayUseViewer(player, waystone))
                this.close();
        }

        @Override
        public void close() {
            super.close();
            ViewerUtil.openJavaGui(player, waystone);
        }
    }

    protected static class AccessSettingsGui extends SimpleGui {
        private final WaystoneRecord waystone;

        public AccessSettingsGui(WaystoneRecord waystone, ServerPlayer player) {
            super(MenuType.GENERIC_9x3, player, false);
            this.waystone = waystone;

            this.setTitle(Component.translatable("gui.sswaystones.access_settings"));
            this.updateMenu();
        }

        private void updateMenu() {
            // Framing
            for (int i = 0; i < (9 * 3); i++) {
                this.setSlot(i, new GuiElementBuilder(Items.STAINED_GLASS_PANE.gray()).setName(Component
                        .translatable("gui.sswaystones.access_settings_instruction").withStyle(ChatFormatting.GRAY)));
            }

            for (int i = 10; i < 17; i++) {
                this.clearSlot(i);
            }

            // Settings
            WaystoneRecord.AccessSettings accessSettings = waystone.getAccessSettings();
            int slot = 10;

            // Global
            if (WaystonePermissions.checkOrLevel(player, WaystonePermissions.CREATE_GLOBAL, PermissionLevel.ALL)) {
                GuiElementBuilder globalToggle = new GuiElementBuilder(Items.PLAYER_HEAD)
                        .setProfileSkinTexture(IconConstants.GLOBE)
                        .setName(Component.translatable("gui.sswaystones.toggle_global")
                                .withStyle(accessSettings.isGlobal() ? ChatFormatting.GREEN : ChatFormatting.RED));

                globalToggle.setCallback((index, type, action, gui) -> {
                    if (!mayToggle(WaystonePermissions.CREATE_GLOBAL, true))
                        return;
                    accessSettings.setGlobal(!accessSettings.isGlobal());
                    this.updateMenu();
                });
                this.setSlot(slot, globalToggle);
                slot += 1;
            }

            // Team
            // Shown while the waystone has a team even if the owner has since
            // left theirs or lost the permission: without it there was no way
            // to turn team access off again
            boolean maySetTeam = player.getTeam() != null
                    && WaystonePermissions.checkOrLevel(player, WaystonePermissions.CREATE_TEAM, PermissionLevel.ALL);
            if (maySetTeam || accessSettings.hasTeam()) {
                GuiElementBuilder teamToggle = new GuiElementBuilder(Items.PLAYER_HEAD)
                        .setProfileSkinTexture(IconConstants.SHIELD)
                        .setName(Component.translatable("gui.sswaystones.toggle_team")
                                .withStyle(accessSettings.hasTeam() ? ChatFormatting.GREEN : ChatFormatting.RED));

                teamToggle.setCallback((index, type, action, gui) -> {
                    if (accessSettings.hasTeam()) {
                        // Turning it off only needs the right to edit
                        if (!waystone.canPlayerEdit(player)) {
                            this.close();
                            return;
                        }
                        accessSettings.setTeam("");
                    } else {
                        // The team is read at the click, not when the menu was
                        // drawn
                        PlayerTeam team = player.getTeam();
                        if (team == null || !mayToggle(WaystonePermissions.CREATE_TEAM, true))
                            return;
                        accessSettings.setTeam(team.getName());
                    }
                    this.updateMenu();
                });
                this.setSlot(slot, teamToggle);
                slot += 1;
            }

            // Server-owned
            if (WaystonePermissions.checkOrLevel(player, WaystonePermissions.CREATE_SERVER, PermissionLevel.ADMINS)) {
                GuiElementBuilder serverToggle = new GuiElementBuilder(Items.PLAYER_HEAD)
                        .setProfileSkinTexture(IconConstants.OBSERVER)
                        .setName(Component.translatable("gui.sswaystones.toggle_server")
                                .withStyle(accessSettings.isServerOwned() ? ChatFormatting.GREEN : ChatFormatting.RED));

                serverToggle.setCallback((index, type, action, gui) -> {
                    if (!mayToggle(WaystonePermissions.CREATE_SERVER, false))
                        return;
                    accessSettings.setServerOwned(!accessSettings.isServerOwned());
                    this.updateMenu();
                });
                this.setSlot(slot, serverToggle);
                slot += 1;
            }

            // Hide Name
            GuiElementBuilder hideNameToggle = new GuiElementBuilder(Items.NAME_TAG)
                    .setName(Component.translatable("gui.sswaystones.toggle_hide_name")
                            .withStyle(accessSettings.isNameHidden() ? ChatFormatting.GREEN : ChatFormatting.RED));
            hideNameToggle.setCallback((index, type, action, gui) -> {
                if (!waystone.canPlayerEdit(player)) {
                    this.close();
                    return;
                }
                accessSettings.setNameHidden(!accessSettings.isNameHidden());
                this.updateMenu();
            });
            this.setSlot(16, hideNameToggle);

            // No access toggles available
            if (slot == 10) {
                this.setSlot(13,
                        new GuiElementBuilder(Items.BARRIER)
                                .setLore(List.of(Component.translatable("error.sswaystones.no_modification_permission")
                                        .withStyle(ChatFormatting.GRAY)))
                                .setName(CommonComponents.GUI_BACK.copy().withStyle(ChatFormatting.RED))
                                .setCallback((index, type, action, gui) -> {
                                    this.close();
                                    ViewerUtil.openJavaGui(player, waystone);
                                }));
            }
        }

        // The menu was built with the rights the player had when it opened. A click
        // re-checks them, so an admin
        // taking over the waystone or a revoked permission takes effect at once
        private boolean mayToggle(net.fabricmc.fabric.api.permission.v1.PermissionNode<Boolean> node,
                boolean defaultValue) {
            boolean allowed = waystone.canPlayerEdit(player) && WaystonePermissions.checkOrLevel(player, node,
                    defaultValue ? PermissionLevel.ALL : PermissionLevel.ADMINS);
            if (!allowed)
                this.close();
            return allowed;
        }

        @Override
        public void onTick() {
            super.onTick();
            if (!ViewerUtil.mayUseViewer(player, waystone))
                this.close();
        }

        @Override
        public void close() {
            super.close();
            ViewerUtil.openJavaGui(player, waystone);
        }
    }

    protected static class ConfirmDeleteGui extends SimpleGui {
        private final WaystoneRecord waystone;
        private final WaystoneRecord target;

        public ConfirmDeleteGui(WaystoneRecord waystone, WaystoneRecord target, ServerPlayer player) {
            super(MenuType.GENERIC_9x3, player, false);
            this.waystone = waystone;
            this.target = target;

            this.setTitle(Component.translatable("gui.sswaystones.forget_waystone", target.getWaystoneName()));
            this.updateMenu();
        }

        private void updateMenu() {
            for (int i = 0; i < (9 * 3); i++) {
                this.setSlot(i, new GuiElementBuilder(Items.STAINED_GLASS_PANE.gray()).setName(Component.empty()));
            }

            this.setSlot(10,
                    new GuiElementBuilder(Items.PLAYER_HEAD).setProfileSkinTexture(IconConstants.TRASH)
                            .setName(Component.translatable("selectWorld.deleteButton").withStyle(ChatFormatting.RED))
                            .setCallback((index, type, action, gui) -> {
                                PlayerData data = WaystoneStorage.getPlayerState(player);
                                data.forget(this.target.getHash());
                                gui.close();
                            }));

            this.setSlot(16,
                    new GuiElementBuilder(Items.PLAYER_HEAD).setProfileSkinTexture(IconConstants.ARROW_LEFT)
                            .setName(CommonComponents.GUI_CANCEL.copy().withStyle(ChatFormatting.GREEN))
                            .setCallback((index, type, action, gui) -> {
                                gui.close();
                            }));
        }

        @Override
        public void onTick() {
            super.onTick();
            if (!ViewerUtil.mayUseViewer(player, waystone))
                this.close();
        }

        @Override
        public void close() {
            super.close();
            ViewerUtil.openJavaGui(player, waystone);
        }
    }
}
