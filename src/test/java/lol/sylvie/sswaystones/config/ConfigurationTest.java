/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import lol.sylvie.sswaystones.Waystones;
import lol.sylvie.sswaystones.util.NameGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// A config file the mod cannot read must never be replaced with the defaults
class ConfigurationTest {
    @TempDir
    Path dir;

    private Configuration config(String content) throws IOException {
        Path file = dir.resolve("sswaystones.json");
        if (content != null)
            Files.writeString(file, content);
        Configuration configuration = new Configuration(file.toFile());
        Waystones.configuration = configuration; // NameGenerator reads the language from here
        return configuration;
    }

    @Test
    void aBrokenFileIsLeftAloneOnShutdown() throws IOException {
        String broken = "{ \"waystone_limit\": 3, }}";
        Configuration configuration = config(broken);
        configuration.load();

        assertTrue(configuration.loadFailed());
        assertEquals(0, configuration.getInstance().waystoneLimit); // defaults in force
        configuration.saveOnShutdown();
        assertEquals(broken, Files.readString(dir.resolve("sswaystones.json")));
    }

    @Test
    void aMissingFileIsWrittenWithTheDefaults() throws IOException {
        Configuration configuration = config(null);
        configuration.load();

        assertFalse(configuration.loadFailed());
        configuration.saveOnShutdown();
        assertTrue(Files.readString(dir.resolve("sswaystones.json")).contains("waystone_limit"));
    }

    @Test
    void namesAreLoadedEvenWithNoFile() throws IOException {
        // the name lists were only read after a successful load, so a fresh
        // install named every waystone MISSINGNOMISSINGNO
        config(null).load();
        assertFalse(NameGenerator.generateName().contains("MISSINGNO"));
    }

    @Test
    void anUnknownNameLanguageFallsBackToEnglish() throws IOException {
        config("{ \"random_name_language\": \"xx_xx\" }").load();
        assertFalse(NameGenerator.generateName().contains("MISSINGNO"));
    }

    @Test
    void nullsAndNegativesBecomeDefaults() throws IOException {
        Configuration configuration = config(
                "{ \"random_name_language\": null, \"settings_ui\": null, \"waystone_limit\": -5, \"xp_cost\": -1 }");
        configuration.load();

        Configuration.Instance instance = configuration.getInstance();
        assertFalse(configuration.loadFailed());
        assertEquals("en_us", instance.randomGeneratedNameLanguage);
        assertEquals("sgui", instance.settingsUi);
        assertEquals(0, instance.waystoneLimit);
        assertEquals(0, instance.xpCost);
        assertNotEquals("", NameGenerator.generateName());
    }

    @Test
    void aGoodFileStillLoads() throws IOException {
        Configuration configuration = config("{ \"waystone_limit\": 3, \"settings_ui\": \"dialog\" }");
        configuration.load();

        assertFalse(configuration.loadFailed());
        assertEquals(3, configuration.getInstance().waystoneLimit);
        assertTrue(configuration.useDialogUi());
    }
}
