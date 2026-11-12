package dev.sinnercred;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

final class BalanceTransactionStore {
    private final Path file;
    private final Logger logger;

    BalanceTransactionStore(Path file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    boolean save(Map<UUID, Double> coins, Map<UUID, Double> credits) {
        FileConfiguration config = new YamlConfiguration();
        coins.forEach((id, balance) -> config.set("coins." + id, balance));
        credits.forEach((id, balance) -> config.set("credits." + id, balance));
        Path temporary = null;
        try {
            temporary = Files.createTempFile(file.getParent(), "balances-", ".tmp");
            config.save(temporary.toFile());
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                logger.severe("Balance transaction cancelled: atomic file replacement is not supported.");
                return false;
            }
        } catch (IOException exception) {
            logger.severe("Balance transaction cancelled: could not save balances: " + exception.getMessage());
            return false;
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException exception) {
                    logger.warning("Could not remove temporary balance file: " + exception.getMessage());
                }
            }
        }
        return true;
    }
}
