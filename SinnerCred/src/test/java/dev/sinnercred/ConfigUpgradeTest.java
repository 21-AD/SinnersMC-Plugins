package dev.sinnercred;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class ConfigUpgradeTest {
    private YamlConfiguration oldConfig() {
        YamlConfiguration config = new YamlConfiguration();
        try (var source = getClass().getResourceAsStream("/config.yml")) {
            config.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(source, StandardCharsets.UTF_8)));
        } catch (java.io.IOException exception) {
            throw new IllegalStateException(exception);
        }
        config.set("currency.decimals", 3);
        return config;
    }

    @Test
    void addsNewSectionsWithoutOverwritingExistingSettings() {
        YamlConfiguration config = oldConfig();
        config.set("database.type", "mysql");
        config.set("anti-dupe.vote.enabled", true);
        assertTrue(SinnerCredPlugin.materializeDatabaseSettings(config));
        assertEquals(3, config.getInt("currency.decimals"));
        assertEquals("mysql", config.getString("database.type"));
        assertTrue(config.getBoolean("anti-dupe.vote.enabled"));
        assertTrue(config.isSet("database.mysql.host"));
        assertTrue(config.isSet("anti-dupe.vote.threshold"));
        assertTrue(config.getBoolean("anti-dupe.consumed-token-cleanup.enabled"));
        assertEquals("cleanup", config.getString("anti-dupe.consumed-token-cleanup.command"));
        assertFalse(SinnerCredPlugin.materializeDatabaseSettings(config));
    }

    @Test
    void preservesDisabledConsumedTokenCleanupAndCustomCommand() {
        YamlConfiguration config = oldConfig();
        config.set("anti-dupe.consumed-token-cleanup.enabled", false);
        config.set("anti-dupe.consumed-token-cleanup.command", "purge");

        assertTrue(SinnerCredPlugin.materializeDatabaseSettings(config));
        assertFalse(config.getBoolean("anti-dupe.consumed-token-cleanup.enabled"));
        assertEquals("purge", config.getString("anti-dupe.consumed-token-cleanup.command"));
    }

    @Test
    void refusesMalformedSectionsInsteadOfOverwritingThem() {
        YamlConfiguration config = oldConfig();
        config.set("anti-dupe.vote", "incorrect");
        assertThrows(IllegalStateException.class, () -> SinnerCredPlugin.materializeDatabaseSettings(config));
    }
}
