package dev.sinnerdupeguard.api;

import org.bukkit.inventory.ItemStack;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

public interface DupeGuardService {
    ItemStack issue(ItemStack item, String itemType, UUID ownerId) throws SQLException;

    String tokenId(ItemStack item);

    Optional<TokenInfo> inspect(ItemStack item) throws SQLException;

    boolean consume(ItemStack item, UUID redeemerId) throws SQLException;

    boolean consume(ItemStack item, UUID redeemerId, String operationId) throws SQLException;
}
