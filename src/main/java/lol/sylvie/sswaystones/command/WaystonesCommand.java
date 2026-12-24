/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.command;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.util.*;
import lol.sylvie.sswaystones.Waystones;
import lol.sylvie.sswaystones.block.ModBlocks;
import lol.sylvie.sswaystones.block.WaystoneBlock;
import lol.sylvie.sswaystones.config.Configuration;
import lol.sylvie.sswaystones.config.Description;
import lol.sylvie.sswaystones.gui.AccessMode;
import lol.sylvie.sswaystones.gui.ViewerUtil;
import lol.sylvie.sswaystones.storage.WaystoneRecord;
import lol.sylvie.sswaystones.storage.WaystoneStorage;
import lol.sylvie.sswaystones.util.HashUtil;
import lol.sylvie.sswaystones.util.NameGenerator;
import lol.sylvie.sswaystones.util.WaystonePermissions;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.IdentifierException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

public class WaystonesCommand {
    protected static LiteralArgumentBuilder<CommandSourceStack> listCommand() {
        return literal("list").executes(context -> {
            context.getSource().sendSuccess(() -> Component.translatable("command.sswaystones.list_header"), false);

            WaystoneStorage storage = WaystoneStorage.getServerState(context.getSource().getServer());
            for (Map.Entry<String, WaystoneRecord> waystone : storage.waystones.entrySet()) {
                WaystoneRecord record = waystone.getValue();
                context.getSource()
                        .sendSuccess(
                                () -> Component.literal(
                                        String.format("(%s) [%s >" + " %s] %s", waystone.getKey().substring(0, 7),
                                                record.getOwnerName(), record.getWaystoneName(), record.asString())),
                                false);
            }

            return 1;
        });
    }

    protected static LiteralArgumentBuilder<CommandSourceStack> removeCommand() {
        return literal("remove").then(argument("hash", StringArgument.word()).executes(context -> {
            WaystoneStorage storage = WaystoneStorage.getServerState(context.getSource().getServer());
            String search = StringArgument.getString(context, "hash").toLowerCase(Locale.ROOT);
            Optional<Map.Entry<String, WaystoneRecord>> entry = storage.waystones.entrySet().stream()
                    .filter(w -> w.getKey().toLowerCase(Locale.ROOT).startsWith(search)).findFirst();
            if (entry.isEmpty()) {
                throw new CommandSyntaxException(CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument(),
                        Component.translatable("command.sswaystones.waystone_not_found"));
            }

            MinecraftServer server = context.getSource().getServer();
            WaystoneRecord record = entry.get().getValue();
            storage.destroyWaystone(record);

            // Remove it in the world
            ServerLevel world = record.getWorld(server);
            if (world != null && world.getBlockState(record.getPos()).getBlock() instanceof WaystoneBlock) {
                world.destroyBlock(record.getPos(), true);
            }

            context.getSource().sendSuccess(
                    () -> Component.translatable("command.sswaystones.waystone_removed_successfully"), true);

            return 1;
        }));
    }

    protected static LiteralArgumentBuilder<CommandSourceStack> showAllCommand() {
        return literal("showall")
                .requires(PermissionPredicates.require(WaystonePermissions.SHOW_ALL, PermissionLevel.ADMINS))
                .executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    UUID uuid = player.getUUID();
                    if (ViewerUtil.mayAccessAll.contains(uuid)) {
                        ViewerUtil.mayAccessAll.remove(uuid);
                        context.getSource().sendSuccess(() -> Component.translatable("command.sswaystones.showall_off")
                                .withStyle(ChatFormatting.RED), true);
                    } else {
                        ViewerUtil.mayAccessAll.add(uuid);
                        context.getSource().sendSuccess(() -> Component.translatable("command.sswaystones.showall_on")
                                .withStyle(ChatFormatting.GREEN), true);
                    }

                    return 1;
                });
    }

    // Returns Map of String -> Description
    private static Map<String, Component> getConfigOptions() {
        // I'm not proud of this. I'm so, so sorry.
        Field[] fields = Configuration.Instance.class.getDeclaredFields();
        Map<String, Component> descriptionMap = new HashMap<>();
        for (Field field : fields) {
            SerializedName name = field.getAnnotation(SerializedName.class);
            Description description = field.getAnnotation(Description.class);
            descriptionMap.put(name.value(), Component.translatable(description.translation()));
        }
        return descriptionMap;
    }

    private static Field getConfigByName(String key) {
        Field[] fields = Configuration.Instance.class.getDeclaredFields();
        for (Field field : fields) {
            SerializedName name = field.getAnnotation(SerializedName.class);
            if (name.value().equals(key))
                return field;
        }
        return null;
    }

    private static Component formatKey(String key) {
        return Component.literal(key.toLowerCase()).withStyle(ChatFormatting.ITALIC, ChatFormatting.WHITE);
    }

    private static Component formatValue(Object value) {
        return Component.literal(String.valueOf(value)).withStyle(ChatFormatting.YELLOW);
    }

    protected static LiteralArgumentBuilder<CommandSourceStack> configCommand() {
        return literal("config").then(literal("help").executes(context -> {
            context.getSource().sendSuccess(() -> Component.translatable("command.sswaystones.config_help_header"),
                    false);
            for (Map.Entry<String, Component> option : getConfigOptions().entrySet()) {
                context.getSource().sendSuccess(() -> Component.translatable("command.sswaystones.config_format",
                        formatKey(option.getKey()), option.getValue()), false);
            }
            return 1;
        })).then(literal("reload").executes(context -> {
            Waystones.configuration.load();
            context.getSource().sendSuccess(() -> Component.translatable("command.sswaystones.config_reload_success"),
                    true);
            return 1;
        })).then(literal("save").executes(context -> {
            Waystones.configuration.save();
            context.getSource().sendSuccess(() -> Component.translatable("command.sswaystones.config_save_success"),
                    false);
            return 1;
        })).then(literal("set").then(argument("key", StringArgument.word())
                .then(argument("value", StringArgument.greedyString()).executes(context -> {
                    String key = StringArgument.getString(context, "key");
                    Field field = getConfigByName(key);
                    if (field == null)
                        throw new CommandSyntaxException(
                                CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument(),
                                Component.translatable("command.sswaystones.config_not_found"));
                    Configuration.Instance instance = Waystones.configuration.getInstance();
                    field.setAccessible(true);

                    Class<?> type = field.getType();
                    String value = StringArgument.getString(context, "value");
                    Object newValue;
                    try {
                        if (type == int.class) {
                            field.set(instance, Integer.parseInt(value));
                        } else if (type == float.class) {
                            field.set(instance, Float.parseFloat(value));
                        } else if (type == double.class) {
                            field.set(instance, Double.parseDouble(value));
                        } else if (type == boolean.class) {
                            field.set(instance, Boolean.parseBoolean(value));
                        } else if (type == String.class) {
                            field.set(instance, value);
                        } else if (type == List.class) {
                            field.set(instance, List.of(value.replaceAll("^\\[\\s*|\\s*]$|\"", "").split(",\\s")));
                        }
                        newValue = field.get(instance);
                    } catch (IllegalAccessException e) {
                        throw new RuntimeException(e);
                    } catch (NumberFormatException e) {
                        throw new CommandSyntaxException(CommandSyntaxException.BUILT_IN_EXCEPTIONS.readerExpectedInt(),
                                Component.translatable("command.sswaystones.config_set_invalid_type"));
                    }

                    NameGenerator.reloadFiles();

                    context.getSource()
                            .sendSuccess(() -> Component.translatable("command.sswaystones.config_set_success",
                                    formatKey(key), formatValue(newValue)), true);
                    return 1;
                })))).then(literal("get").then(argument("key", StringArgument.string()).executes(context -> {
                    String key = StringArgument.getString(context, "key");
                    Field field = getConfigByName(key);
                    if (field == null)
                        throw new CommandSyntaxException(
                                CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument(),
                                Component.translatable("command.sswaystones.config_not_found"));
                    Configuration.Instance instance = Waystones.configuration.getInstance();

                    context.getSource().sendSuccess(() -> {
                        try {
                            return Component.translatable("command.sswaystones.config_format", formatKey(key),
                                    formatValue(field.get(instance)));
                        } catch (IllegalAccessException e) {
                            throw new RuntimeException(e);
                        }
                    }, false);

                    return 1;
                })));
    }

    protected static LiteralArgumentBuilder<CommandSourceStack> debugCommand() {
        Waystones.LOGGER.info("Fetching debug profiles");
        List<GameProfile> profiles = new ArrayList<>();
        try {
            String mhfEndpoint = "https://mc-heads.net/minecraft/mhf";
            URL url = URI.create(mhfEndpoint).toURL();
            HttpURLConnection http = (HttpURLConnection) url.openConnection();
            http.setRequestProperty("Accept", "application/json");

            JsonObject json = new Gson().fromJson(new InputStreamReader(http.getInputStream()), JsonObject.class);
            json.asMap().forEach((uuid, nameE) -> {
                profiles.add(new GameProfile(
                        UUID.fromString(
                                uuid.replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5")),
                        nameE.getAsString()));
            });

            http.disconnect();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        return literal("debug").then(literal("generate_random_waystones").executes((ctx) -> {
            ServerLevel level = ctx.getSource().getLevel();
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            BlockPos.MutableBlockPos pos = player.blockPosition().mutable();
            pos.move(0, 0, 2);

            for (GameProfile profile : profiles) {
                WaystoneRecord record = new WaystoneRecord(profile.id(), profile.name(), NameGenerator.generateName(),
                        pos.immutable(), level.dimension(), new WaystoneRecord.AccessSettings(true, false, ""),
                        Items.PLAYER_HEAD);
                String hash = record.getHash();
                WaystoneStorage.getServerState(ctx.getSource().getServer()).waystones.put(hash, record);

                level.setBlock(pos, ModBlocks.WAYSTONE.defaultBlockState(), Block.UPDATE_ALL);

                pos.move(1, 0, 0);
            }

            return 1;
        }));
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = literal(Waystones.MOD_ID)
                .requires(PermissionPredicates.require(WaystonePermissions.COMMAND, PermissionLevel.ADMINS))
                .executes(context -> {
                    String version = FabricLoader.getInstance().getModContainer(Waystones.MOD_ID).orElseThrow()
                            .getMetadata().getVersion().getFriendlyString();
                    context.getSource().sendSuccess(
                            () -> Component.literal("sswaystones " + version + ", made with <3 by sylvie"), false);
                    return 1;
                });

        root.then(listCommand());
        root.then(removeCommand());
        root.then(showAllCommand());
        root.then(configCommand());
        if (FabricLoader.getInstance().isDevelopmentEnvironment())
            root.then(debugCommand());

        dispatcher.register(root);

        dispatcher.register(literal("waystonesettings")
                .then(literal("apply").then(
                        argument("args", StringArgument.greedyString()).executes(WaystonesCommand::applySettings)))
                // Hooks for the test harness
                .then(literal("testcreate")
                        .requires(PermissionPredicates.require(WaystonePermissions.MANAGER, PermissionLevel.ADMINS))
                        .executes(WaystonesCommand::testCreate))
                .then(literal("testuse")
                        .requires(PermissionPredicates.require(WaystonePermissions.MANAGER, PermissionLevel.ADMINS))
                        .executes(WaystonesCommand::testUse))
                .then(literal("testopen")
                        .requires(PermissionPredicates.require(WaystonePermissions.MANAGER, PermissionLevel.ADMINS))
                        .then(argument("hash", StringArgument.word()).executes(WaystonesCommand::testOpen)))
                .then(literal("get")
                        .requires(PermissionPredicates.require(WaystonePermissions.MANAGER, PermissionLevel.ADMINS))
                        .then(argument("hash", StringArgument.word()).executes(WaystonesCommand::testGet)))
                .then(literal("icon")
                        .requires(PermissionPredicates.require(WaystonePermissions.MANAGER, PermissionLevel.ADMINS))
                        .then(argument("hash", StringArgument.word()).then(
                                argument("item", StringArgument.greedyString()).executes(WaystonesCommand::setIcon)))));
    }

    private static int setIcon(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        WaystoneStorage storage = WaystoneStorage.getServerState(context.getSource().getServer());
        WaystoneRecord record = storage.getWaystone(StringArgument.getString(context, "hash"));
        if (record == null) {
            throw new CommandSyntaxException(CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument(),
                    Component.translatable("command.sswaystones.waystone_not_found"));
        }
        String itemId = StringArgument.getString(context, "item");
        Identifier id;
        try {
            id = Identifier.parse(itemId);
        } catch (IdentifierException e) {
            context.getSource().sendFailure(Component.translatable("command.sswaystones.icon_invalid_id", itemId));
            return 0;
        }
        Item item = BuiltInRegistries.ITEM.getValue(id);
        if (item == Items.AIR) {
            context.getSource().sendFailure(Component.translatable("command.sswaystones.icon_no_such_item", itemId));
            return 0;
        }
        record.setIcon(item);
        storage.setDirty();
        context.getSource().sendSuccess(
                () -> Component.translatable("command.sswaystones.icon_set", record.getWaystoneName(), itemId), true);
        return 1;
    }

    // One parseable line of settings, since /data can't see the SavedData store
    private static int testGet(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        WaystoneStorage storage = WaystoneStorage.getServerState(context.getSource().getServer());
        WaystoneRecord record = storage.getWaystone(StringArgument.getString(context, "hash"));
        if (record == null) {
            throw new CommandSyntaxException(CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument(),
                    Component.translatable("command.sswaystones.waystone_not_found"));
        }
        WaystoneRecord.AccessSettings a = record.getAccessSettings();
        String line = String.format("waystone_settings %s name=%s global=%s server=%s team=%s hidename=%s",
                record.getHash(), record.getWaystoneName(), a.isGlobal(), a.isServerOwned(),
                a.hasTeam() ? a.getTeam() : "-", a.isNameHidden());
        context.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    // A waystone at the caller's feet, printing its hash
    private static int testCreate(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        WaystoneStorage storage = WaystoneStorage.getServerState(context.getSource().getServer());
        WaystoneRecord record = storage.createWaystone(player.blockPosition(), player.level(), player);
        if (record == null)
            return 0; // createWaystone already told the player why
        String hash = record.getHash();
        context.getSource().sendSuccess(() -> Component.literal("waystone_created " + hash), false);
        return 1;
    }

    // Same as right-clicking the waystone block the caller stands in or on,
    // printing its hash: how the harness finds a generated waystone
    private static int testUse(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        BlockPos pos = player.blockPosition();
        if (!(player.level().getBlockState(pos).getBlock() instanceof WaystoneBlock))
            pos = pos.below();
        if (!(player.level().getBlockState(pos).getBlock() instanceof WaystoneBlock)) {
            throw new CommandSyntaxException(CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument(),
                    Component.translatable("command.sswaystones.waystone_not_found"));
        }
        if (WaystoneBlock.use(player, player.level(), pos) != InteractionResult.SUCCESS)
            return 0; // the player was told why
        String hash = HashUtil.getHash(pos, player.level().dimension());
        context.getSource().sendSuccess(() -> Component.literal("waystone_used " + hash), false);
        return 1;
    }

    // Same as right-clicking the waystone
    private static int testOpen(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        WaystoneStorage storage = WaystoneStorage.getServerState(context.getSource().getServer());
        WaystoneRecord record = storage.getWaystone(StringArgument.getString(context, "hash"));
        if (record == null) {
            throw new CommandSyntaxException(CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument(),
                    Component.translatable("command.sswaystones.waystone_not_found"));
        }
        ViewerUtil.openGui(player, record);
        return 1;
    }

    private static int applySettings(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        ApplyArgs args = ApplyArgs.parse(StringArgument.getString(context, "args"));

        WaystoneStorage storage = WaystoneStorage.getServerState(context.getSource().getServer());
        WaystoneRecord waystone = storage.getWaystone(args.hash());
        // A hash is just the SHA-256 of a position, so anyone can compute one. Unknown
        // and not-yours get the same
        // answer, or this command would tell a player whether a hidden waystone stands
        // at any coordinates they try
        if (waystone == null || !waystone.canPlayerEdit(player)) {
            player.sendSystemMessage(Component.translatable("error.sswaystones.no_modification_permission")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }

        // The settings dialog is only ever opened at the waystone. apply used to reopen
        // the viewer wherever the
        // player stood, so anyone who knew one of their waystone hashes had a free
        // portable waystone. Away from the
        // waystone, only managers may apply, and the viewer is never opened remotely
        boolean atWaystone = isAtWaystone(player, waystone);
        if (!atWaystone
                && !WaystonePermissions.checkOrLevel(player, WaystonePermissions.MANAGER, PermissionLevel.ADMINS)) {
            player.sendSystemMessage(Component.translatable("error.sswaystones.too_far").withStyle(ChatFormatting.RED));
            return 0;
        }

        WaystoneRecord.AccessSettings access = waystone.getAccessSettings();

        // Old values, to skip no-op saves and to log access changes
        boolean beforeGlobal = access.isGlobal();
        boolean beforeServer = access.isServerOwned();
        String beforeTeam = access.getTeam();
        boolean beforeHidden = access.isNameHidden();
        String beforeName = waystone.getWaystoneName();

        String newName = args.newName().orElse(beforeName);

        boolean newGlobal = beforeGlobal;
        boolean newServer = beforeServer;
        String newTeam = beforeTeam;

        AccessMode.Permissions perms = ViewerUtil.permissions(player);

        if (args.accessMode().isPresent()) {
            AccessMode.Change change = AccessMode.resolve(args.accessMode().get(),
                    AccessMode.fromSettings(beforeServer, beforeGlobal, access.hasTeam()), perms,
                    player.getTeam() != null ? player.getTeam().getName() : "");
            if (change != null) {
                newGlobal = change.global();
                newServer = change.serverOwned();
                newTeam = change.team();
            }
        } else {
            if (args.global().isPresent() && perms.global())
                newGlobal = args.global().get();
            // Turning team access off needs no team of one's own
            if (args.team().isPresent()) {
                if (!args.team().get())
                    newTeam = "";
                else if (perms.team())
                    newTeam = player.getTeam().getName();
            }
            if (args.server().isPresent() && perms.server())
                newServer = args.server().get();
        }

        boolean newHidden = args.hideName().orElse(beforeHidden);

        boolean unchanged = newGlobal == beforeGlobal && newServer == beforeServer && newTeam.equals(beforeTeam)
                && newHidden == beforeHidden && newName.equals(beforeName);
        if (unchanged) {
            if (atWaystone)
                ViewerUtil.openGui(player, waystone);
            return 1;
        }

        // Log access changes so they can be undone by hand
        boolean accessChanging = newGlobal != beforeGlobal || newServer != beforeServer || !newTeam.equals(beforeTeam);
        if (accessChanging) {
            Waystones.LOGGER.info(
                    "Waystone {} ({}) access changing by {}: was [global={}, server={}, team='{}', hideName={}] -> "
                            + "[global={}, server={}, team='{}', hideName={}]",
                    waystone.getHash(), beforeName, player.getGameProfile().name(), beforeGlobal, beforeServer,
                    beforeTeam, beforeHidden, newGlobal, newServer, newTeam, newHidden);
        }

        if (!newName.equals(beforeName))
            waystone.setWaystoneName(newName);
        access.setGlobal(newGlobal);
        access.setServerOwned(newServer);
        access.setTeam(newTeam);
        access.setNameHidden(newHidden);

        if (atWaystone)
            ViewerUtil.openGui(player, waystone);
        return 1;
    }

    // Same dimension and within reach, plus a few blocks of slack for walking while
    // the dialog was open
    private static boolean isAtWaystone(ServerPlayer player, WaystoneRecord waystone) {
        return player.level().dimension().equals(waystone.getWorldKey())
                && player.isWithinBlockInteractionRange(waystone.getPos(), 4.0);
    }

    // Returns Map of String -> Description
}
