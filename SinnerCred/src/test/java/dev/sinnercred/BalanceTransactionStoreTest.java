package dev.sinnercred;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BalanceTransactionStoreTest {
    @TempDir Path directory;

    @Test
    void replacesBothCurrenciesTogether() {
        Path file = directory.resolve("balances.yml");
        BalanceTransactionStore store = new BalanceTransactionStore(file, Logger.getAnonymousLogger());
        UUID payer = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        assertTrue(store.save(Map.of(payer, 5.0), Map.of(payer, 8.0)));
        assertTrue(store.save(Map.of(payer, 3.0, recipient, 2.0), Map.of(payer, 8.0)));
        YamlConfiguration saved = YamlConfiguration.loadConfiguration(file.toFile());
        assertEquals(3.0, saved.getDouble("coins." + payer));
        assertEquals(2.0, saved.getDouble("coins." + recipient));
        assertEquals(8.0, saved.getDouble("credits." + payer));
    }

    @Test
    void reportsFailureAndCleansUpTemporaryFile() throws Exception {
        Path target = directory.resolve("occupied");
        Files.createDirectory(target);
        assertFalse(new BalanceTransactionStore(target, Logger.getAnonymousLogger()).save(Map.of(), Map.of()));
        try (var files = Files.list(directory)) {
            assertEquals(1, files.count());
        }
    }
}
