package dev.sinnercosmetics;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CosmeticsStorageTest {
    @TempDir
    Path tempDir;

    @Test
    void tradeRemovesOwnershipSoTheSkinIsLockedAgain() throws Exception {
        try (CosmeticsStorage storage = openStorage()) {
            UUID player = UUID.randomUUID();
            storage.redeem(player, "wing-aether", "ticket-token");
            assertTrue(storage.isOwned(player, "wing-aether"));

            assertTrue(storage.trade(player, "wing-aether"));
            assertFalse(storage.isOwned(player, "wing-aether"));
            assertFalse(storage.trade(player, "wing-aether"));
        }
    }

    @Test
    void inventoryUnlockIsPersistedAcrossStorageRestart() throws Exception {
        UUID player = UUID.randomUUID();
        try (CosmeticsStorage storage = openStorage()) {
            storage.redeem(player, "helmet-infernal", "ticket-token-2");
        }
        try (CosmeticsStorage storage = openStorage()) {
            assertTrue(storage.isOwned(player, "helmet-infernal"));
        }
    }

    private CosmeticsStorage openStorage() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.set("database.type", "sqlite");
        config.set("database.sqlite-file", "test.db");
        return new CosmeticsStorage(tempDir.toFile(), config);
    }
}
