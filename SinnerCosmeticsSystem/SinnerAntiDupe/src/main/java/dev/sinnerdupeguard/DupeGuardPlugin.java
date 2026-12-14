package dev.sinnerdupeguard;

import dev.sinnermc.update.SinnerUpdateChecker;
import dev.sinnerdupeguard.api.DupeGuardService;
import dev.sinnerdupeguard.api.TokenInfo;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

public final class DupeGuardPlugin extends JavaPlugin implements DupeGuardService {
    private NamespacedKey tokenKey;
    private DupeStorage storage;
    private DupeScanner scanner;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        tokenKey = new NamespacedKey(this, "token");
        try {
            storage = new DupeStorage(getDataFolder(), getConfig());
        } catch (SQLException exception) {
            getLogger().severe("Could not initialize anti-dupe storage: " + exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getServer().getServicesManager().register(DupeGuardService.class, this, this, ServicePriority.Normal);
        DupeGuardCommand command = new DupeGuardCommand(this, storage);
        getCommand("sinnerdupeguard").setExecutor(command);
        getCommand("sinnerdupeguard").setTabCompleter(command);
        int interval = Math.max(10, getConfig().getInt("anti-dupe.scan-interval-seconds", 30));
        scanner = new DupeScanner(this, storage);
        scanner.runTaskTimer(this, interval * 20L, interval * 20L);
        SinnerUpdateChecker.check(this);
    }

    @Override
    public void onDisable() {
        getServer().getServicesManager().unregisterAll(this);
        if (storage != null) {
            try {
                storage.close();
            } catch (SQLException exception) {
                getLogger().severe("Could not close anti-dupe storage cleanly: " + exception.getMessage());
            }
        }
    }

    @Override
    public ItemStack issue(ItemStack item, String itemType, UUID ownerId) throws SQLException {
        if (item == null || item.getType().isAir() || item.getAmount() != 1) {
            throw new IllegalArgumentException("Only a single non-air item can receive a unique token");
        }
        if (itemType == null || !itemType.matches("[A-Za-z0-9_.:-]{1,128}")) {
            throw new IllegalArgumentException("Item type must be 1-128 letters, digits, or . _ : -");
        }
        ItemStack tagged = item.clone();
        ItemMeta meta = tagged.getItemMeta();
        String token = UUID.randomUUID().toString();
        meta.getPersistentDataContainer().set(tokenKey, PersistentDataType.STRING, token);
        tagged.setItemMeta(meta);
        storage.issue(token, itemType, ownerId);
        return tagged;
    }

    @Override
    public String tokenId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return null;
        }
        return item.getItemMeta().getPersistentDataContainer().get(tokenKey, PersistentDataType.STRING);
    }

    @Override
    public Optional<TokenInfo> inspect(ItemStack item) throws SQLException {
        String token = tokenId(item);
        return token == null ? Optional.empty() : Optional.ofNullable(storage.token(token));
    }

    @Override
    public boolean consume(ItemStack item, UUID redeemerId) throws SQLException {
        String token = tokenId(item);
        return token != null && storage.consume(token, redeemerId, UUID.randomUUID().toString());
    }

    @Override
    public boolean consume(ItemStack item, UUID redeemerId, String operationId) throws SQLException {
        String token = tokenId(item);
        return token != null && storage.consume(token, redeemerId, operationId);
    }

    NamespacedKey tokenKey() {
        return tokenKey;
    }

    void purgeVisible(String token) {
        if (scanner != null) {
            scanner.purgeVisible(token);
        }
    }
}
