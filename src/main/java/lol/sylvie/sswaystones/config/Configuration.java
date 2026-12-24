/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import java.io.*;
import java.util.List;
import lol.sylvie.sswaystones.Waystones;
import lol.sylvie.sswaystones.util.NameGenerator;
import net.fabricmc.loader.api.FabricLoader;

public class Configuration {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final File configFile;
    private Instance instance = new Instance();
    // The file exists but could not be read as a configuration
    private boolean loadFailed = false;

    public Configuration(String name) {
        this(FabricLoader.getInstance().getConfigDir().resolve(name).toFile());
    }

    Configuration(File configFile) {
        this.configFile = configFile;
    }

    public boolean loadFailed() {
        return loadFailed;
    }

    public Instance getInstance() {
        return instance;
    }

    // Saving/loading to/from disk.
    public void save() {
        try (FileWriter writer = new FileWriter(configFile)) {
            GSON.toJson(instance, writer);
        } catch (IOException exception) {
            Waystones.LOGGER.error("Could not save configuration to disk!", exception);
        }
    }

    // Run when the server stops. A file that could not be read is left as it
    // is: writing the defaults over it threw away what the operator had typed
    public void saveOnShutdown() {
        if (loadFailed) {
            Waystones.LOGGER.warn("Not saving the configuration: {} could not be read and has been left as it is",
                    configFile);
            return;
        }
        save();
    }

    public void load() {
        try (FileReader reader = new FileReader(configFile)) {
            Instance loaded = GSON.fromJson(reader, Instance.class);
            if (loaded != null)
                instance = withDefaults(loaded);
            loadFailed = false;
        } catch (FileNotFoundException ignored) {
            loadFailed = false; // first run: the defaults are written when the server stops
        } catch (IOException | JsonParseException exception) {
            loadFailed = true;
            Waystones.LOGGER.error(
                    "Could not read the configuration file {}. The settings from before stay in force (the defaults "
                            + "if the server has just started, which means no waystone limit) and the file will not "
                            + "be overwritten. Fix it and run /sswaystones config reload.",
                    configFile, exception);
        }

        // Outside the try: with no file yet, or a broken one, the name lists
        // were never read and every new waystone was called MISSINGNOMISSINGNO
        NameGenerator.reloadFiles(instance.randomGeneratedNameLanguage);
    }

    // An explicit null in the file, or a negative number, would otherwise
    // surface later as a crash or as a limit nobody can get under
    static Instance withDefaults(Instance loaded) {
        Instance defaults = new Instance();
        if (loaded.randomGeneratedNameLanguage == null)
            loaded.randomGeneratedNameLanguage = defaults.randomGeneratedNameLanguage;
        if (loaded.settingsUi == null)
            loaded.settingsUi = defaults.settingsUi;
        if (loaded.safeTeleportUnremovableBlocks == null)
            loaded.safeTeleportUnremovableBlocks = defaults.safeTeleportUnremovableBlocks;
        loaded.xpCost = Math.max(loaded.xpCost, 0);
        loaded.crossDimensionXpCost = Math.max(loaded.crossDimensionXpCost, 0);
        loaded.combatCooldown = Math.max(loaded.combatCooldown, 0);
        loaded.waystoneLimit = Math.max(loaded.waystoneLimit, 0);
        return loaded;
    }

    // Configuration instance
    public static class Instance {
        @SerializedName("xp_cost")
        @Description(translation = "config.sswaystones.xp_cost")
        public int xpCost = 0;

        @SerializedName("cross_dimension_xp_cost")
        @Description(translation = "config.sswaystones.cross_dimension_xp_cost")
        public int crossDimensionXpCost = 1;

        @SerializedName("combat_cooldown")
        @Description(translation = "config.sswaystones.combat_cooldown")
        public int combatCooldown = 0;

        @SerializedName("pve_combat")
        @Description(translation = "config.sswaystones.pve_combat")
        public boolean pveCombat = false;

        @SerializedName("waystone_limit")
        @Description(translation = "config.sswaystones.waystone_limit")
        public int waystoneLimit = 0;

        @SerializedName("paranoid_teleport")
        @Description(translation = "config.sswaystones.paranoid_teleport")
        public boolean safeTeleport = true;

        @SerializedName("paranoid_teleport_unremovable_blocks")
        @Description(translation = "config.sswaystones.paranoid_teleport_unremovable_blocks")
        public List<String> safeTeleportUnremovableBlocks = List.of();

        @SerializedName("remove_invalid_waystones")
        @Description(translation = "config.sswaystones.remove_invalid_waystones")
        public boolean removeInvalidWaystones = true;

        @SerializedName("physical_icon_display")
        @Description(translation = "config.sswaystones.physical_icon_display")
        public boolean physicalIconDisplay = false;

        @SerializedName("random_name_language")
        @Description(translation = "config.sswaystones.random_name_language")
        public String randomGeneratedNameLanguage = "en_us";

        @SerializedName("village_structures")
        @Description(translation = "config.sswaystones.village_structures")
        public boolean injectVillageStructures = true;

        @SerializedName("public_landmarks")
        @Description(translation = "config.sswaystones.public_landmarks")
        public boolean publicLandmarks = true;

        @SerializedName("settings_ui")
        @Description(translation = "config.sswaystones.settings_ui")
        public String settingsUi = "sgui";

        @SerializedName("access_mode_icons")
        @Description(translation = "config.sswaystones.access_mode_icons")
        public boolean accessModeIcons = true;
    }

    // Anything but "dialog" means the sgui menus
    public static boolean isDialogUi(String value) {
        return value != null && value.trim().equalsIgnoreCase("dialog");
    }

    public boolean useDialogUi() {
        return isDialogUi(instance.settingsUi);
    }
}
