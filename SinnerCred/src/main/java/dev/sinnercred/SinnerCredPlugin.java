package dev.sinnercred;

import dev.sinnermc.update.SinnerUpdateChecker;
import dev.sinnercred.hook.Hook;
import dev.sinnercred.hook.HookManager;
import dev.sinnercred.event.CreditPurchaseEvent;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class SinnerCredPlugin extends JavaPlugin implements Listener {
    private static final String CREDIT_TOKEN_KEY = "sinnercred_credit_token";
    private static final String CREDIT_OWNER_KEY = "sinnercred_credit_owner";
    private static final String CREDIT_STATUS_KEY = "sinnercred_credit_status";
    private static final String CREDIT_AMOUNT_KEY = "sinnercred_credit_amount";
    private static final String CREDIT_CREATED_KEY = "sinnercred_credit_created";
    private static final String CREDIT_REDEEMER_KEY = "sinnercred_credit_redeemer";
    private static final String CREDIT_SOURCE_KEY = "sinnercred_credit_source";

    private final HookManager hookManager = new HookManager();
    private final Map<UUID, Double> coinBalances = new HashMap<>();
    private final Map<UUID, Double> creditBalances = new HashMap<>();
    private final Map<String, CreditTokenRecord> creditRecords = new HashMap<>();
    private File creditRecordFile;
    private File balanceFile;
    private TokenDatabase database;
    private boolean databaseRequired;
    private ChatMessages messages;
    private CommandRegistry commands;
    private BetterGuiHook betterGuiHook;
    private DuplicateMonitor duplicateMonitor;
    private final SinnerChatColors chatColors = new SinnerChatColors(this);

    @Override
    public void onEnable() {
        databaseRequired = true;
        saveDefaultConfig();
        try {
            if (materializeDatabaseSettings(getConfig())) {
                getConfig().save(new File(getDataFolder(), "config.yml"));
            }
        } catch (IOException | IllegalStateException exception) {
            getLogger().severe("Unable to update SinnerCred configuration: " + exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        messages = new ChatMessages(this);
        try {
            messages.reload();
        } catch (IOException | InvalidConfigurationException exception) {
            getLogger().severe("Unable to load ChatMessages.yml: " + exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        balanceFile = new File(getDataFolder(), "balances.yml");
        creditRecordFile = new File(getDataFolder(), "credit-items.yml");
        if (!creditRecordFile.exists()) {
            creditRecordFile.getParentFile().mkdirs();
            saveResource("credit-items.yml", false);
        }
        try {
            checkDatabaseIdentity();
            database = TokenDatabase.open(getDataFolder(), getConfig());
            database.withExclusiveState(() -> {
                if (database.initialized()) {
                    database.load(coinBalances, creditBalances, creditRecords);
                } else {
                    loadBalances();
                    loadCreditRecords();
                    database.save(coinBalances, creditBalances, creditRecords);
                    getLogger().info("Imported existing balances and token records into the database.");
                }
                return null;
            });
            saveDatabaseIdentity();
        } catch (SQLException | IOException | InvalidConfigurationException | IllegalStateException exception) {
            getLogger().severe("Unable to initialize SinnerCred database: " + exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        commands = new CommandRegistry(this);
        try {
            commands.register();
        } catch (IOException | InvalidConfigurationException exception) {
            getLogger().severe("Unable to load Commands.yml: " + exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        duplicateMonitor = new DuplicateMonitor(this, commands, database);
        Bukkit.getPluginManager().registerEvents(this, this);
        hookManager.register(chatColors);

        if (getServer().getPluginManager().isPluginEnabled("BetterGUI")) {
            betterGuiHook = new BetterGuiHook(this, commands);
            hookManager.register(betterGuiHook);
        }

        if (getServer().getPluginManager().isPluginEnabled("Vault")) {
            VaultEconomyHook vaultEconomyHook = new VaultEconomyHook(this);
            hookManager.register(vaultEconomyHook);
            getServer().getServicesManager().register(Economy.class, vaultEconomyHook, this, ServicePriority.High);
            VaultEconomyHook coinsHook = new VaultEconomyHook(this, true);
            hookManager.register(coinsHook);
            getServer().getServicesManager().register(Economy.class, coinsHook, this, ServicePriority.Low);
            getLogger().info("Vault economy integration registered.");
        }

        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            hookManager.register(new PlaceholderHook(this));
            getLogger().info("PlaceholderAPI hook enabled.");
        }

        Bukkit.getScheduler().runTaskTimer(this, this::scanDuplicateCreditItems, 20L * 30L, 20L * 30L);
        getLogger().info("SinnerCred enabled.");
        SinnerUpdateChecker.check(this);
    }

    static boolean materializeDatabaseSettings(FileConfiguration config) {
        Configuration defaults = config.getDefaults();
        if (defaults == null) {
            return false;
        }
        boolean changed = false;
        for (String root : List.of("database", "anti-dupe")) {
            ConfigurationSection section = defaults.getConfigurationSection(root);
            if (section == null) {
                throw new IllegalStateException("Missing default section: " + root);
            }
            if (config.isSet(root) && !config.isConfigurationSection(root)) {
                throw new IllegalStateException("Invalid configuration section: " + root);
            }
            for (var entry : section.getValues(true).entrySet()) {
                String path = root + "." + entry.getKey();
                if (entry.getValue() instanceof ConfigurationSection) {
                    if (config.isSet(path) && !config.isConfigurationSection(path)) {
                        throw new IllegalStateException("Invalid configuration section: " + path);
                    }
                } else if (!config.isSet(path)) {
                    config.set(path, entry.getValue());
                    changed = true;
                }
            }
        }
        return changed;
    }

    @Override
    public void onDisable() {
        if (database != null) {
            try {
                database.close();
            } catch (SQLException exception) {
                getLogger().severe("Unable to close SinnerCred database: " + exception.getMessage());
            }
        }
        hookManager.unregisterAll();
        if (commands != null) {
            commands.unregister();
        }
        getServer().getServicesManager().unregisterAll(this);
    }

    public double getCoinBalance(UUID playerId) {
        if (database == null) {
            return coinBalances.getOrDefault(playerId, 0.0D);
        }
        try {
            return database.balance(playerId, false);
        } catch (SQLException exception) {
            throw databaseFailure("Could not read coin balance for " + playerId, exception);
        }
    }

    ChatMessages messages() {
        return messages;
    }

    CommandRegistry commands() {
        return commands;
    }

    SinnerChatColors chatColors() {
        return chatColors;
    }

    public double getCreditBalance(UUID playerId) {
        if (database == null) {
            return creditBalances.getOrDefault(playerId, 0.0D);
        }
        try {
            return database.balance(playerId, true);
        } catch (SQLException exception) {
            throw databaseFailure("Could not read credit balance for " + playerId, exception);
        }
    }

    public void setCoinBalance(UUID playerId, double amount) {
        if (!trySetCoinBalance(playerId, amount)) {
            throw new IllegalStateException("Could not save coin balance");
        }
    }

    private boolean trySetCoinBalance(UUID playerId, double amount) {
        if (!Double.isFinite(amount) || amount < 0.0D) {
            return false;
        }
        try {
            return withFreshDatabaseState(() -> trySetCoinBalanceLocked(playerId, amount));
        } catch (SQLException exception) {
            throw databaseFailure("Could not update coin balance for " + playerId, exception);
        }
    }

    private boolean trySetCoinBalanceLocked(UUID playerId, double amount) {
        Map<UUID, Double> next = new HashMap<>(coinBalances);
        next.put(playerId, Math.max(0.0D, amount));
        if (!saveTransaction(next, creditBalances)) {
            return false;
        }
        coinBalances.put(playerId, next.get(playerId));
        return true;
    }

    public void setCreditBalance(UUID playerId, double amount) {
        if (!trySetCreditBalance(playerId, amount)) {
            throw new IllegalStateException("Could not save credit balance");
        }
    }

    private boolean trySetCreditBalance(UUID playerId, double amount) {
        if (!Double.isFinite(amount) || amount < 0.0D) {
            return false;
        }
        try {
            return withFreshDatabaseState(() -> trySetCreditBalanceLocked(playerId, amount));
        } catch (SQLException exception) {
            throw databaseFailure("Could not update credit balance for " + playerId, exception);
        }
    }

    private boolean trySetCreditBalanceLocked(UUID playerId, double amount) {
        Map<UUID, Double> next = new HashMap<>(creditBalances);
        next.put(playerId, Math.max(0.0D, amount));
        if (!saveTransaction(coinBalances, next)) {
            return false;
        }
        creditBalances.put(playerId, next.get(playerId));
        return true;
    }

    private void loadBalances() {
        if (!balanceFile.exists()) {
            return;
        }
        FileConfiguration config = loadLegacyFile(balanceFile);
        loadBalanceSection(config, "coins", coinBalances);
        loadBalanceSection(config, "credits", creditBalances);
    }

    private void loadBalanceSection(FileConfiguration config, String path, Map<UUID, Double> balances) {
        if (!config.isConfigurationSection(path)) {
            if (config.isSet(path)) {
                throw new IllegalStateException("Invalid legacy " + path + " balances section");
            }
            return;
        }
        for (String id : config.getConfigurationSection(path).getKeys(false)) {
            try {
                UUID playerId = UUID.fromString(id);
                if (!(config.get(path + "." + id) instanceof Number)) {
                    throw new IllegalStateException("Invalid balance in " + path + " for " + id);
                }
                double amount = config.getDouble(path + "." + id);
                if (!Double.isFinite(amount) || amount < 0.0D) {
                    throw new IllegalStateException("Invalid balance in " + path + " for " + id);
                }
                balances.put(playerId, amount);
            } catch (IllegalArgumentException exception) {
                throw new IllegalStateException("Invalid player UUID in " + path + " balances: " + id, exception);
            }
        }
    }

    private boolean transfer(UUID sender, UUID recipient, boolean coins, double amount) {
        try {
            return withFreshDatabaseState(() -> transferLocked(sender, recipient, coins, amount));
        } catch (SQLException exception) {
            throw databaseFailure("Could not transfer balance between " + sender + " and " + recipient, exception);
        }
    }

    private boolean transferLocked(UUID sender, UUID recipient, boolean coins, double amount) {
        Map<UUID, Double> balances = coins ? coinBalances : creditBalances;
        double[] updated;
        try {
            updated = Payment.balances(balances.getOrDefault(sender, 0.0D),
                balances.getOrDefault(recipient, 0.0D), amount);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        Map<UUID, Double> nextCoins = new HashMap<>(coinBalances);
        Map<UUID, Double> nextCredits = new HashMap<>(creditBalances);
        Map<UUID, Double> next = coins ? nextCoins : nextCredits;
        next.put(sender, updated[0]);
        next.put(recipient, updated[1]);
        if (!saveTransaction(nextCoins, nextCredits)) {
            return false;
        }
        balances.put(sender, updated[0]);
        balances.put(recipient, updated[1]);
        return true;
    }

    private boolean saveTransaction(Map<UUID, Double> nextCoins, Map<UUID, Double> nextCredits) {
        if (database != null) {
            try {
                database.save(nextCoins, nextCredits, creditRecords);
                return true;
            } catch (SQLException exception) {
                getLogger().severe("Balance transaction failed: " + exception.getMessage());
                getServer().getPluginManager().disablePlugin(this);
                return false;
            }
        }
        if (databaseRequired) {
            getLogger().severe("Balance transaction refused because the database is unavailable.");
            return false;
        }
        return new BalanceTransactionStore(balanceFile.toPath(), getLogger()).save(nextCoins, nextCredits);
    }

    private boolean adjustEconomyBalance(UUID playerId, double amount, boolean withdrawal, boolean coins) {
        try {
            return withFreshDatabaseState(() -> adjustEconomyBalanceLocked(playerId, amount, withdrawal, coins));
        } catch (SQLException exception) {
            throw databaseFailure("Could not adjust balance for " + playerId, exception);
        }
    }

    private boolean adjustEconomyBalanceLocked(UUID playerId, double amount, boolean withdrawal, boolean coins) {
        Map<UUID, Double> balances = coins ? coinBalances : creditBalances;
        double updated;
        try {
            updated = Payment.adjust(balances.getOrDefault(playerId, 0.0D), amount, withdrawal);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        Map<UUID, Double> nextCoins = new HashMap<>(coinBalances);
        Map<UUID, Double> nextCredits = new HashMap<>(creditBalances);
        (coins ? nextCoins : nextCredits).put(playerId, updated);
        if (!saveTransaction(nextCoins, nextCredits)) {
            return false;
        }
        balances.put(playerId, updated);
        return true;
    }

    public boolean depositCoins(UUID playerId, double amount) {
        return adjustEconomyBalance(playerId, amount, false, true);
    }

    public boolean withdrawCoins(UUID playerId, double amount) {
        return adjustEconomyBalance(playerId, amount, true, true);
    }

    public boolean depositCredits(UUID playerId, double amount) {
        return adjustEconomyBalance(playerId, amount, false, false);
    }

    public boolean withdrawCredits(UUID playerId, double amount) {
        return adjustEconomyBalance(playerId, amount, true, false);
    }

    public String currencyName() {
        return getConfig().getString("currency.singular", "Credit");
    }

    <T> T withFreshDatabaseState(TokenDatabase.SqlOperation<T> operation) throws SQLException {
        if (database == null) {
            if (databaseRequired) {
                throw new SQLException("SinnerCred database is unavailable");
            }
            return operation.run();
        }
        return database.withExclusiveState(() -> {
            database.load(coinBalances, creditBalances, creditRecords);
            return operation.run();
        });
    }

    private IllegalStateException databaseFailure(String message, SQLException exception) {
        getLogger().severe(message + ": " + exception.getMessage());
        getServer().getPluginManager().disablePlugin(this);
        return new IllegalStateException(message, exception);
    }

    public String coinName() {
        return getConfig().getString("currency.coins-singular", "Coin");
    }

    public String formatAmount(double amount) {
        int decimals = getConfig().getInt("currency.decimals", 2);
        return String.format("%1$." + decimals + "f", amount);
    }

    public ItemStack createCreditItem(UUID ownerId, String ownerName, double amount) {
        try {
            return withFreshDatabaseState(() -> createCreditItemLocked(ownerId, ownerName, amount));
        } catch (SQLException exception) {
            throw databaseFailure("Could not create credit token for " + ownerId, exception);
        }
    }

    private ItemStack createCreditItemLocked(UUID ownerId, String ownerName, double amount) {
        long createdAt = System.currentTimeMillis();
        String token = UUID.randomUUID().toString();
        CreditTokenRecord record = new CreditTokenRecord(token, ownerId, ownerName, amount, "", createdAt, 0L, "ACTIVE", "withdraw", ownerName, "Not located yet", "Created", "", createdAt);
        creditRecords.put(token, record);
        try {
            saveCreditRecords();
        } catch (IllegalStateException exception) {
            creditRecords.remove(token);
            throw exception;
        }
        return createCreditItem(record);
    }

    private ItemStack withdrawCreditItem(Player player, double amount) {
        try {
            return withFreshDatabaseState(() -> withdrawCreditItemLocked(player, amount));
        } catch (SQLException exception) {
            throw databaseFailure("Could not withdraw credit token for " + player.getUniqueId(), exception);
        }
    }

    private ItemStack withdrawCreditItemLocked(Player player, double amount) {
        double nextBalance;
        try {
            nextBalance = Payment.adjust(getCreditBalance(player.getUniqueId()), amount, true);
        } catch (IllegalArgumentException exception) {
            return null;
        }
        long now = System.currentTimeMillis();
        String id = UUID.randomUUID().toString();
        CreditTokenRecord record = new CreditTokenRecord(id, player.getUniqueId(), player.getName(), amount,
            "", now, 0L, "ACTIVE", "withdraw", player.getName(), "Not located yet", "Created", "", now);
        ItemStack item = createCreditItem(record);
        Map<UUID, Double> nextCredits = new HashMap<>(creditBalances);
        nextCredits.put(player.getUniqueId(), nextBalance);
        Map<String, CreditTokenRecord> nextRecords = new HashMap<>(creditRecords);
        nextRecords.put(id, record);
        if (!saveTokenTransaction(nextCredits, nextRecords)) {
            return null;
        }
        creditBalances.put(player.getUniqueId(), nextBalance);
        creditRecords.put(id, record);
        return item;
    }

    private boolean saveTokenTransaction(Map<UUID, Double> nextCredits, Map<String, CreditTokenRecord> nextRecords) {
        if (database == null) {
            getLogger().severe("Token transaction refused because the database is unavailable.");
            return false;
        }
        try {
            database.save(coinBalances, nextCredits, nextRecords);
            return true;
        } catch (SQLException exception) {
            getLogger().severe("Token transaction failed: " + exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return false;
        }
    }

    private ItemStack createCreditItem(CreditTokenRecord record) {
        Material material = Material.matchMaterial(getConfig().getString("credit-item.material", "PAPER"));
        if (material == null) {
            material = Material.PAPER;
        }
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        String token = record.token();
        String displayName = ChatColor.translateAlternateColorCodes('&', getConfig().getString("credit-item.custom-name", "&6&lCredit Token"));
        meta.setDisplayName(displayName);

        meta.setLore(creditLore(record));

        PersistentDataContainer data = meta.getPersistentDataContainer();
        data.set(new NamespacedKey(this, CREDIT_TOKEN_KEY), PersistentDataType.STRING, token);
        data.set(new NamespacedKey(this, CREDIT_OWNER_KEY), PersistentDataType.STRING, record.ownerId().toString());
        data.set(new NamespacedKey(this, CREDIT_STATUS_KEY), PersistentDataType.STRING, record.status());
        data.set(new NamespacedKey(this, CREDIT_AMOUNT_KEY), PersistentDataType.DOUBLE, record.amount());
        data.set(new NamespacedKey(this, CREDIT_CREATED_KEY), PersistentDataType.LONG, record.createdAt());
        data.set(new NamespacedKey(this, CREDIT_REDEEMER_KEY), PersistentDataType.STRING, record.redeemer());
        data.set(new NamespacedKey(this, CREDIT_SOURCE_KEY), PersistentDataType.STRING, record.source());
        item.setItemMeta(meta);
        return item;
    }

    List<String> creditLore(CreditTokenRecord record) {
        List<String> lore = new ArrayList<>();
        for (String line : getConfig().getStringList("credit-item.lore")) {
            if (line.contains("{token}") || line.contains(record.token())) {
                continue;
            }
            lore.add(ChatColor.translateAlternateColorCodes('&', line
                .replace("{owner}", record.ownerName())
                .replace("{amount}", formatAmount(record.amount()))
                .replace("{status}", record.status())));
        }
        return lore;
    }

    public boolean isCreditItem(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(new NamespacedKey(this, CREDIT_TOKEN_KEY), PersistentDataType.STRING);
    }

    private boolean stripTokenLore(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        String id = meta.getPersistentDataContainer().get(new NamespacedKey(this, CREDIT_TOKEN_KEY), PersistentDataType.STRING);
        List<String> lore = meta.getLore();
        if (id == null || lore == null || !lore.removeIf(line -> line.contains(id))) {
            return false;
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return true;
    }

    public CreditTokenRecord getCreditRecord(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return null;
        }
        PersistentDataContainer data = item.getItemMeta().getPersistentDataContainer();
        if (!data.has(new NamespacedKey(this, CREDIT_TOKEN_KEY), PersistentDataType.STRING)) {
            return null;
        }
        String token = data.get(new NamespacedKey(this, CREDIT_TOKEN_KEY), PersistentDataType.STRING);
        return getCreditRecord(token);
    }

    public CreditTokenRecord getCreditRecord(String token) {
        if (database == null || database.isExclusiveStateHeldByCurrentThread()) {
            return creditRecords.get(token);
        }
        try {
            CreditTokenRecord record = database.token(token);
            if (record == null) {
                creditRecords.remove(token);
            } else {
                creditRecords.put(token, record);
            }
            return record;
        } catch (SQLException exception) {
            throw databaseFailure("Could not read token " + token, exception);
        }
    }

    static boolean isConsumedStatus(String status) {
        return "CONSUMED".equalsIgnoreCase(status) || "REDEEMED".equalsIgnoreCase(status);
    }

    int resolveConsumedTokenItems(String token, boolean remove, String actor) {
        CreditTokenRecord record = creditRecords.get(token);
        if (record == null || !isConsumedStatus(record.status())) {
            return -1;
        }
        String event = remove ? "Consumed token copies removed by " + actor : "Consumed token copies kept by " + actor;
        CreditTokenRecord updated = new CreditTokenRecord(record.token(), record.ownerId(), record.ownerName(),
            record.amount(), record.redeemer(), record.createdAt(), record.redeemedAt(), "CONSUMED",
            record.source(), record.lastKnownHolder(), record.lastKnownLocation(), event,
            record.destructionCause(), System.currentTimeMillis());
        Map<String, CreditTokenRecord> nextRecords = new HashMap<>(creditRecords);
        nextRecords.put(token, updated);
        if (!saveTokenTransaction(creditBalances, nextRecords)) {
            return -1;
        }
        creditRecords.put(token, updated);

        int affected = 0;
        for (Player player : Bukkit.getOnlinePlayers()) {
            affected += resolveTokenInventory(player.getInventory(), token, updated, remove);
            affected += resolveTokenInventory(player.getEnderChest(), token, updated, remove);
        }
        for (org.bukkit.World world : Bukkit.getWorlds()) {
            for (org.bukkit.Chunk chunk : world.getLoadedChunks()) {
                for (org.bukkit.block.BlockState state : chunk.getTileEntities()) {
                    if (state instanceof InventoryHolder holder) {
                        Inventory inventory = state instanceof org.bukkit.block.Chest chest
                            ? chest.getBlockInventory() : holder.getInventory();
                        affected += resolveTokenInventory(inventory, token, updated, remove);
                    }
                }
            }
            for (Item item : world.getEntitiesByClass(Item.class)) {
                ItemStack stack = item.getItemStack();
                if (!hasToken(stack, token)) {
                    continue;
                }
                affected += stack.getAmount();
                if (remove) {
                    item.remove();
                } else {
                    updateCreditItemMetadata(stack, updated);
                    item.setItemStack(stack);
                }
            }
            for (ItemFrame frame : world.getEntitiesByClass(ItemFrame.class)) {
                ItemStack stack = frame.getItem();
                if (!hasToken(stack, token)) {
                    continue;
                }
                affected += stack.getAmount();
                if (remove) {
                    frame.setItem(null);
                } else {
                    updateCreditItemMetadata(stack, updated);
                    frame.setItem(stack);
                }
            }
        }
        return affected;
    }

    private int resolveTokenInventory(Inventory inventory, String token, CreditTokenRecord record, boolean remove) {
        int affected = 0;
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (!hasToken(item, token)) {
                continue;
            }
            affected += item.getAmount();
            if (remove) {
                inventory.clear(slot);
            } else {
                updateCreditItemMetadata(item, record);
                inventory.setItem(slot, item);
            }
        }
        return affected;
    }

    private boolean hasToken(ItemStack item, String token) {
        if (!isCreditItem(item)) {
            return false;
        }
        return token.equals(item.getItemMeta().getPersistentDataContainer()
            .get(new NamespacedKey(this, CREDIT_TOKEN_KEY), PersistentDataType.STRING));
    }

    boolean hasTokenInInventory(Player player, String token) {
        return hasTokenInInventory(player.getInventory(), token) || hasTokenInInventory(player.getEnderChest(), token);
    }

    private boolean hasTokenInInventory(Inventory inventory, String token) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (hasToken(inventory.getItem(slot), token)) {
                return true;
            }
        }
        return false;
    }

    private void updateCreditItemMetadata(ItemStack item, CreditTokenRecord record) {
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer data = meta.getPersistentDataContainer();
        data.set(new NamespacedKey(this, CREDIT_OWNER_KEY), PersistentDataType.STRING, record.ownerId().toString());
        data.set(new NamespacedKey(this, CREDIT_STATUS_KEY), PersistentDataType.STRING, record.status());
        data.set(new NamespacedKey(this, CREDIT_AMOUNT_KEY), PersistentDataType.DOUBLE, record.amount());
        data.set(new NamespacedKey(this, CREDIT_CREATED_KEY), PersistentDataType.LONG, record.createdAt());
        data.set(new NamespacedKey(this, CREDIT_REDEEMER_KEY), PersistentDataType.STRING, record.redeemer());
        data.set(new NamespacedKey(this, CREDIT_SOURCE_KEY), PersistentDataType.STRING, record.source());
        meta.setLore(creditLore(record));
        item.setItemMeta(meta);
    }

    void applyKeptDuplicateVote(DuplicateCaseStore.Vote vote) throws SQLException {
        CreditTokenRecord record = creditRecords.get(vote.token());
        if (record == null || !"ACTIVE".equalsIgnoreCase(record.status()) || vote.copies() < 2) {
            throw new SQLException("Active duplicate token data is missing for keep vote " + vote.id());
        }
        double newAmount = record.amount() * vote.copies();
        if (!Double.isFinite(newAmount) || newAmount <= 0.0D) {
            throw new SQLException("Kept duplicate amount is out of range for token " + vote.token());
        }
        long now = System.currentTimeMillis();
        CreditTokenRecord updated = new CreditTokenRecord(record.token(), record.ownerId(), record.ownerName(),
            newAmount, record.redeemer(), record.createdAt(), record.redeemedAt(), record.status(),
            record.source(), record.lastKnownHolder(), record.lastKnownLocation(),
            "Community vote kept " + vote.copies() + " copies; amount is now " + formatAmount(newAmount),
            record.destructionCause(), now);
        database.settleKeepVote(vote.id(), updated);
        creditRecords.put(vote.token(), updated);
        rewriteLoadedTokenItems(vote.token(), updated);
    }

    private void rewriteLoadedTokenItems(String token, CreditTokenRecord record) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            rewriteTokenInventory(player.getInventory(), token, record);
            rewriteTokenInventory(player.getEnderChest(), token, record);
        }
        for (org.bukkit.World world : Bukkit.getWorlds()) {
            for (org.bukkit.Chunk chunk : world.getLoadedChunks()) {
                for (org.bukkit.block.BlockState state : chunk.getTileEntities()) {
                    if (state instanceof InventoryHolder holder) {
                        Inventory inventory = state instanceof org.bukkit.block.Chest chest
                            ? chest.getBlockInventory() : holder.getInventory();
                        rewriteTokenInventory(inventory, token, record);
                    }
                }
            }
            for (Item item : world.getEntitiesByClass(Item.class)) {
                ItemStack stack = item.getItemStack();
                if (hasToken(stack, token)) {
                    updateCreditItemMetadata(stack, record);
                    item.setItemStack(stack);
                }
            }
            for (ItemFrame frame : world.getEntitiesByClass(ItemFrame.class)) {
                ItemStack stack = frame.getItem();
                if (hasToken(stack, token)) {
                    updateCreditItemMetadata(stack, record);
                    frame.setItem(stack);
                }
            }
        }
    }

    private void rewriteTokenInventory(Inventory inventory, String token, CreditTokenRecord record) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (hasToken(item, token)) {
                updateCreditItemMetadata(item, record);
                inventory.setItem(slot, item);
            }
        }
    }

    public void redeemCreditItem(Player player, ItemStack item) {
        if (!isCreditItem(item)) {
            return;
        }
        try {
            withFreshDatabaseState(() -> {
                redeemCreditItemLocked(player, item);
                return null;
            });
        } catch (SQLException exception) {
            messages.send(player, "transaction-failed");
            throw databaseFailure("Could not redeem token for " + player.getUniqueId(), exception);
        }
    }

    private void redeemCreditItemLocked(Player player, ItemStack item) {
        CreditTokenRecord record = getCreditRecord(item);
        if (record != null && isConsumedStatus(record.status())) {
            try {
                duplicateMonitor.observe(record.token(), "Previously redeemed token held by " + player.getName()
                    + " at " + formatLocation(player.getLocation()), Set.of(player.getUniqueId()), item.getAmount());
            } catch (SQLException exception) {
                getLogger().severe("Could not save attempted duplicate redemption: " + exception.getMessage());
                getServer().getPluginManager().disablePlugin(this);
            }
            if (getConfig().getBoolean("anti-dupe.consumed-token-cleanup.enabled", true)) {
                messages.send(player, "consumed-token-player", "command",
                    "/" + commands.mainLabel() + " "
                        + getConfig().getString("anti-dupe.consumed-token-cleanup.command", "cleanup")
                        + " " + record.token() + " keep");
            } else {
                messages.send(player, "consumed-token-blocked");
            }
            return;
        }
        if (record == null || !"ACTIVE".equalsIgnoreCase(record.status())) {
            return;
        }

        String token = record.token();
        if (record.amount() <= 0.0D) {
            return;
        }

        CreditTokenRecord updated = new CreditTokenRecord(
            record.token(),
            record.ownerId(),
            record.ownerName(),
            record.amount(),
            player.getName(),
            record.createdAt(),
            System.currentTimeMillis(),
            "CONSUMED",
            record.source(),
            player.getName(),
            formatLocation(player.getLocation()),
            "Redeemed",
            "",
            System.currentTimeMillis()
        );
        double nextBalance;
        try {
            nextBalance = Payment.adjust(getCreditBalance(player.getUniqueId()), record.amount(), false);
        } catch (IllegalArgumentException exception) {
            messages.send(player, "transaction-failed");
            return;
        }
        Map<UUID, Double> nextCredits = new HashMap<>(creditBalances);
        nextCredits.put(player.getUniqueId(), nextBalance);
        Map<String, CreditTokenRecord> nextRecords = new HashMap<>(creditRecords);
        nextRecords.put(token, updated);
        if (!saveTokenTransaction(nextCredits, nextRecords)) {
            messages.send(player, "transaction-failed");
            return;
        }
        creditBalances.put(player.getUniqueId(), nextBalance);
        creditRecords.put(token, updated);
        player.getInventory().setItemInMainHand(null);

        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer data = meta.getPersistentDataContainer();
        data.set(new NamespacedKey(this, CREDIT_STATUS_KEY), PersistentDataType.STRING, "CONSUMED");
        data.set(new NamespacedKey(this, CREDIT_REDEEMER_KEY), PersistentDataType.STRING, player.getName());
        meta.setLore(List.of(ChatColor.GRAY + "Status: CONSUMED", ChatColor.GRAY + "Redeemed by: " + player.getName()));
        item.setItemMeta(meta);

        messages.send(player, "redeemed", "amount", formatAmount(record.amount()));
    }

    public void loadCreditRecords() {
        if (!creditRecordFile.exists()) {
            return;
        }
        FileConfiguration config = loadLegacyFile(creditRecordFile);
        if (!config.isConfigurationSection("records")) {
            if (config.isSet("records")) {
                throw new IllegalStateException("Invalid legacy token records section");
            }
            return;
        }

        for (String token : config.getConfigurationSection("records").getKeys(false)) {
            String owner = config.getString("records." + token + ".owner", "");
            String ownerName = config.getString("records." + token + ".owner-name", "Unknown");
            double amount = config.getDouble("records." + token + ".amount", 0.0D);
            String redeemer = config.getString("records." + token + ".redeemer", "");
            long createdAt = config.getLong("records." + token + ".created-at", System.currentTimeMillis());
            long redeemedAt = config.getLong("records." + token + ".redeemed-at", 0L);
            String status = config.getString("records." + token + ".status", "ACTIVE");
            String source = config.getString("records." + token + ".source", "withdraw");
            String lastKnownHolder = config.getString("records." + token + ".last-known-holder", ownerName);
            String lastKnownLocation = config.getString("records." + token + ".last-known-location", "Not located yet");
            String lastEvent = config.getString("records." + token + ".last-event", "Created");
            String destructionCause = config.getString("records." + token + ".destruction-cause", "");
            long lastSeenAt = config.getLong("records." + token + ".last-seen-at", createdAt);
            try {
                UUID.fromString(token);
                if (!Double.isFinite(amount) || amount <= 0.0D) {
                    throw new IllegalStateException("Invalid amount for token " + token);
                }
                creditRecords.put(token, new CreditTokenRecord(token, UUID.fromString(owner), ownerName, amount, redeemer, createdAt, redeemedAt, status, source, lastKnownHolder, lastKnownLocation, lastEvent, destructionCause, lastSeenAt));
            } catch (IllegalArgumentException exception) {
                throw new IllegalStateException("Invalid owner UUID for token " + token, exception);
            }
        }
    }

    public void saveCreditRecords() {
        if (database != null) {
            try {
                database.save(coinBalances, creditBalances, creditRecords);
            } catch (SQLException exception) {
                getLogger().severe("Unable to save token records: " + exception.getMessage());
                getServer().getPluginManager().disablePlugin(this);
                throw new IllegalStateException("Token database write failed", exception);
            }

            return;
        }
        getLogger().severe("Token records could not be saved because the database is unavailable.");
        throw new IllegalStateException("Token database is unavailable");
    }

    private FileConfiguration loadLegacyFile(File file) {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.load(file);
            return config;
        } catch (IOException | InvalidConfigurationException exception) {
            throw new IllegalStateException("Cannot import " + file.getName(), exception);
        }
    }

    private String databaseIdentity() {
        String type = getConfig().getString("database.type", "sqlite").toLowerCase(java.util.Locale.ROOT);
        if (type.equals("mysql")) {
            return "mysql:" + getConfig().getString("database.mysql.host", "localhost") + ":"
                + getConfig().getInt("database.mysql.port", 3306) + "/"
                + getConfig().getString("database.mysql.database", "sinnercred");
        }
        return type + ":" + getConfig().getString("database.sqlite-file", "sinnercred.db");
    }

    private void checkDatabaseIdentity() throws IOException, InvalidConfigurationException {
        File file = new File(getDataFolder(), "database-identity.yml");
        if (!file.isFile()) {
            return;
        }
        YamlConfiguration identity = new YamlConfiguration();
        identity.load(file);
        if (!databaseIdentity().equals(identity.getString("database"))) {
            throw new IllegalStateException("Database selection changed. Migrate the database before changing database-identity.yml.");
        }
    }

    private void saveDatabaseIdentity() throws IOException {
        File file = new File(getDataFolder(), "database-identity.yml");
        if (file.isFile()) {
            return;
        }
        YamlConfiguration identity = new YamlConfiguration();
        identity.set("database", databaseIdentity());
        var temporary = Files.createTempFile(getDataFolder().toPath(), "database-identity-", ".tmp");
        try {
            identity.save(temporary.toFile());
            try {
                Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                throw new IOException("Atomic database identity save is unavailable", exception);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void scanDuplicateCreditItems() {
        try {
            withFreshDatabaseState(() -> {
                scanDuplicateCreditItemsLocked();
                return null;
            });
        } catch (SQLException exception) {
            throw databaseFailure("Could not refresh shared token state during scan", exception);
        }
    }

    private void scanDuplicateCreditItemsLocked() {
        Map<String, List<ItemEntry>> byToken = new HashMap<>();
        boolean recordsChanged = false;
        for (Player player : Bukkit.getOnlinePlayers()) {
            String playerLocation = formatLocation(player.getLocation());
            recordsChanged |= collectInventory(player.getInventory(), byToken, player.getName(), "Player inventory at " + playerLocation, player.getUniqueId());
            recordsChanged |= collectInventory(player.getEnderChest(), byToken, player.getName(), "Ender chest (player last seen at " + playerLocation + ")", player.getUniqueId());
        }

        for (org.bukkit.World world : Bukkit.getWorlds()) {
            for (org.bukkit.Chunk chunk : world.getLoadedChunks()) {
                for (org.bukkit.block.BlockState state : chunk.getTileEntities()) {
                    if (state instanceof InventoryHolder holder) {
                        Inventory inventory = state instanceof org.bukkit.block.Chest chest
                            ? chest.getBlockInventory()
                            : holder.getInventory();
                        String container = state.getType().name() + " at " + formatLocation(state.getLocation());
                        recordsChanged |= collectInventory(inventory, byToken, state.getType().name(), container, null);
                    }
                }
            }
            for (Item item : world.getEntitiesByClass(Item.class)) {
                ItemStack stack = item.getItemStack();
                if (isCreditItem(stack)) {
                    if (stripTokenLore(stack)) {
                        item.setItemStack(stack);
                    }
                    recordsChanged |= updateTrackedLocation(
                        stack,
                        "Dropped item",
                        formatLocation(item.getLocation()),
                        "Last seen on the ground",
                        ""
                    );
                    CreditTokenRecord record = getCreditRecord(stack);
                    if (record != null && ("ACTIVE".equalsIgnoreCase(record.status()) || isConsumedStatus(record.status()))) {
                        byToken.computeIfAbsent(record.token(), ignored -> new ArrayList<>())
                            .add(new ItemEntry(item::remove, () -> {
                                ItemStack single = item.getItemStack().clone();
                                single.setAmount(1);
                                item.setItemStack(single);
                            }, stack.getAmount(), "Dropped item at " + formatLocation(item.getLocation()), null));
                    }
                }
            }
            for (ItemFrame frame : world.getEntitiesByClass(ItemFrame.class)) {
                ItemStack stack = frame.getItem();
                if (!isCreditItem(stack)) {
                    continue;
                }
                if (stripTokenLore(stack)) {
                    frame.setItem(stack);
                }
                String frameLocation = formatLocation(frame.getLocation());
                recordsChanged |= updateTrackedLocation(stack, "Item frame", frameLocation, "Displayed in item frame", "");
                CreditTokenRecord record = getCreditRecord(stack);
                if (record != null && ("ACTIVE".equalsIgnoreCase(record.status()) || isConsumedStatus(record.status()))) {
                    byToken.computeIfAbsent(record.token(), ignored -> new ArrayList<>())
                        .add(new ItemEntry(() -> frame.setItem(null), () -> {
                            ItemStack single = frame.getItem().clone();
                            single.setAmount(1);
                            frame.setItem(single);
                        }, stack.getAmount(), "Item frame at " + frameLocation, null));
                }
            }
        }
        if (recordsChanged) {
            saveCreditRecords();
        }

        Set<String> duplicateTokens = new HashSet<>();
        for (Map.Entry<String, List<ItemEntry>> entry : byToken.entrySet()) {
            List<ItemEntry> items = entry.getValue();
            CreditTokenRecord record = creditRecords.get(entry.getKey());
            if (record == null) {
                continue;
            }
            Set<UUID> holders = new HashSet<>();
            for (ItemEntry item : items) {
                if (item.playerId() != null) {
                    holders.add(item.playerId());
                }
            }
            String details = items.stream().map(item -> item.amount() + " at " + item.location())
                .collect(java.util.stream.Collectors.joining("; "));
            int totalCopies = items.stream().mapToInt(ItemEntry::amount).sum();
            if (isConsumedStatus(record.status())) {
                if (getConfig().getBoolean("anti-dupe.consumed-token-cleanup.enabled", true)) {
                    duplicateTokens.add(entry.getKey());
                    try {
                        duplicateMonitor.observe(entry.getKey(), details, holders, totalCopies);
                    } catch (SQLException exception) {
                        getLogger().severe("Consumed token copy could not be tracked: " + exception.getMessage());
                        getServer().getPluginManager().disablePlugin(this);
                        return;
                    }
                }
                continue;
            }
            if (!"ACTIVE".equalsIgnoreCase(record.status()) || totalCopies <= 1) {
                continue;
            }
            duplicateTokens.add(entry.getKey());
            try {
                duplicateMonitor.observe(entry.getKey(), details, holders, totalCopies);
            } catch (SQLException exception) {
                getLogger().severe("Duplicate case could not be saved: " + exception.getMessage());
                getServer().getPluginManager().disablePlugin(this);
                return;
            }
            items.getFirst().keepOne().run();
            for (int i = 1; i < items.size(); i++) {
                ItemEntry extra = items.get(i);
                extra.remove().run();
            }
            getLogger().info("Removed extra copies of credit token " + entry.getKey());
        }
        try {
            duplicateMonitor.finishScan(duplicateTokens);
        } catch (SQLException exception) {
            getLogger().severe("Duplicate tracking failed: " + exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    private boolean collectInventory(Inventory inventory, Map<String, List<ItemEntry>> byToken, String holder, String location, UUID playerId) {
        if (inventory == null) {
            return false;
        }
        boolean recordsChanged = false;
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item == null || item.getType().isAir()) {
                continue;
            }
            if (!isCreditItem(item)) {
                continue;
            }
            if (stripTokenLore(item)) {
                inventory.setItem(slot, item);
            }
            recordsChanged |= updateTrackedLocation(item, holder, location, "Last seen in inventory", "");
            CreditTokenRecord record = getCreditRecord(item);
            if (record == null || !("ACTIVE".equalsIgnoreCase(record.status()) || isConsumedStatus(record.status()))) {
                continue;
            }
            int itemSlot = slot;
            byToken.computeIfAbsent(record.token(), ignored -> new ArrayList<>())
                .add(new ItemEntry(() -> inventory.clear(itemSlot), () -> {
                    ItemStack single = inventory.getItem(itemSlot).clone();
                    single.setAmount(1);
                    inventory.setItem(itemSlot, single);
                }, item.getAmount(), holder + ": " + location, playerId));
        }
        return recordsChanged;
    }

    private boolean updateTrackedLocation(ItemStack item, String holder, String location, String event, String destructionCause) {
        CreditTokenRecord record = getCreditRecord(item);
        if (record == null || !"ACTIVE".equalsIgnoreCase(record.status())) {
            return false;
        }
        return updateTrackedLocation(record.token(), holder, location, event, destructionCause);
    }

    private boolean updateTrackedLocation(String token, String holder, String location, String event, String destructionCause) {
        CreditTokenRecord record = creditRecords.get(token);
        if (record == null || !"ACTIVE".equalsIgnoreCase(record.status())) {
            return false;
        }
        if (record.lastKnownHolder().equals(holder)
            && record.lastKnownLocation().equals(location)
            && record.lastEvent().equals(event)
            && record.destructionCause().equals(destructionCause)
            && System.currentTimeMillis() - record.lastSeenAt() < 30_000L) {
            return false;
        }
        creditRecords.put(token, new CreditTokenRecord(
            record.token(), record.ownerId(), record.ownerName(), record.amount(), record.redeemer(),
            record.createdAt(), record.redeemedAt(), record.status(), record.source(),
            holder, location, event, destructionCause, System.currentTimeMillis()
        ));
        return true;
    }

    private String formatLocation(Location location) {
        if (location.getWorld() == null) {
            return "Unknown world";
        }
        return location.getWorld().getName() + " (" + location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ() + ")";
    }

    private boolean trackPlayerInventories(Player player, String holder, String event) {
        try {
            return withFreshDatabaseState(() -> trackPlayerInventoriesLocked(player, holder, event));
        } catch (SQLException exception) {
            throw databaseFailure("Could not track tokens for " + player.getUniqueId(), exception);
        }
    }

    private boolean trackPlayerInventoriesLocked(Player player, String holder, String event) {
        String playerLocation = formatLocation(player.getLocation());
        boolean recordsChanged = trackInventoryLocation(player.getInventory(), holder, "Player inventory at " + playerLocation, event);
        recordsChanged |= trackInventoryLocation(player.getEnderChest(), holder, "Ender chest (player last seen at " + playerLocation + ")", event);
        if (recordsChanged) {
            saveCreditRecords();
        }
        return recordsChanged;
    }

    private boolean trackInventoryLocation(Inventory inventory, String holder, String location, String event) {
        boolean recordsChanged = false;
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (isCreditItem(item)) {
                if (stripTokenLore(item)) {
                    inventory.setItem(slot, item);
                }
                recordsChanged |= updateTrackedLocation(item, holder, location, event, "");
            }
        }
        return recordsChanged;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        trackPlayerInventories(player, player.getName() + " (offline)", "Player disconnected");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        trackPlayerInventories(player, player.getName(), "Player joined");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCreditItemDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Item item) || !isCreditItem(item.getItemStack())) {
            return;
        }
        try {
            withFreshDatabaseState(() -> {
                trackCreditItemDamage(event, item);
                return null;
            });
        } catch (SQLException exception) {
            throw databaseFailure("Could not track damaged credit token", exception);
        }
    }

    private void trackCreditItemDamage(EntityDamageEvent event, Item item) {
        String cause = event.getCause().name();
        boolean burnsItem = event.getCause() == EntityDamageEvent.DamageCause.LAVA
            || event.getCause() == EntityDamageEvent.DamageCause.FIRE
            || event.getCause() == EntityDamageEvent.DamageCause.FIRE_TICK;
        ItemStack trackedStack = item.getItemStack().clone();
        Location damageLocation = item.getLocation().clone();
        if (burnsItem) {
            if (updateTrackedLocation(trackedStack, "Dropped item", formatLocation(damageLocation), "Last damage: " + cause, "")) {
                saveCreditRecords();
            }
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (item.isValid() && !item.isDead()) {
                    return;
                }
                try {
                    withFreshDatabaseState(() -> {
                        if (updateTrackedLocation(trackedStack, "Dropped item", formatLocation(damageLocation),
                            "Destroyed by " + cause, cause)) {
                            saveCreditRecords();
                        }
                        return null;
                    });
                } catch (SQLException exception) {
                    throw databaseFailure("Could not track destroyed credit token", exception);
                }
            }, 1L);
            return;
        }
        if (updateTrackedLocation(trackedStack, "Dropped item", formatLocation(damageLocation), "Damaged by " + cause, "")) {
            saveCreditRecords();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCreditItemDespawn(ItemDespawnEvent event) {
        Item item = event.getEntity();
        if (!isCreditItem(item.getItemStack())) {
            return;
        }
        try {
            withFreshDatabaseState(() -> {
                if (updateTrackedLocation(item.getItemStack(), "Dropped item", formatLocation(item.getLocation()),
                    "Item despawned", "DESPAWNED")) {
                    saveCreditRecords();
                }
                return null;
            });
        } catch (SQLException exception) {
            throw databaseFailure("Could not track despawned credit token", exception);
        }
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack item = event.getItem();
        if (!isCreditItem(item)) {
            return;
        }
        event.setCancelled(true);
        redeemCreditItem(event.getPlayer(), item);
    }

    public static final class CreditTokenRecord {
        private final String token;
        private final UUID ownerId;
        private final String ownerName;
        private final double amount;
        private final String redeemer;
        private final long createdAt;
        private final long redeemedAt;
        private final String status;
        private final String source;
        private final String lastKnownHolder;
        private final String lastKnownLocation;
        private final String lastEvent;
        private final String destructionCause;
        private final long lastSeenAt;

        public CreditTokenRecord(String token, UUID ownerId, String ownerName, double amount, String redeemer, long createdAt, long redeemedAt, String status, String source, String lastKnownHolder, String lastKnownLocation, String lastEvent, String destructionCause, long lastSeenAt) {
            this.token = token;
            this.ownerId = ownerId;
            this.ownerName = ownerName;
            this.amount = amount;
            this.redeemer = redeemer;
            this.createdAt = createdAt;
            this.redeemedAt = redeemedAt;
            this.status = status;
            this.source = source;
            this.lastKnownHolder = lastKnownHolder;
            this.lastKnownLocation = lastKnownLocation;
            this.lastEvent = lastEvent;
            this.destructionCause = destructionCause;
            this.lastSeenAt = lastSeenAt;
        }

        public String token() { return token; }
        public UUID ownerId() { return ownerId; }
        public String ownerName() { return ownerName; }
        public double amount() { return amount; }
        public String redeemer() { return redeemer; }
        public long createdAt() { return createdAt; }
        public long redeemedAt() { return redeemedAt; }
        public String status() { return status; }
        public String source() { return source; }
        public String lastKnownHolder() { return lastKnownHolder; }
        public String lastKnownLocation() { return lastKnownLocation; }
        public String lastEvent() { return lastEvent; }
        public String destructionCause() { return destructionCause; }
        public long lastSeenAt() { return lastSeenAt; }
        public String createdDate() {
            return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(createdAt));
        }
        public String lastSeenDate() {
            return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(lastSeenAt));
        }
    }

    private record ItemEntry(Runnable remove, Runnable keepOne, int amount, String location, UUID playerId) {}

    public static final class VaultEconomyHook implements Hook, Economy {
        private final SinnerCredPlugin plugin;
        private final boolean coins;

        public VaultEconomyHook(SinnerCredPlugin plugin) {
            this(plugin, false);
        }

        public VaultEconomyHook(SinnerCredPlugin plugin, boolean coins) {
            this.plugin = plugin;
            this.coins = coins;
        }

        @Override
        public String name() {
            return coins ? "vault-coins-economy" : "vault-economy";
        }

        @Override
        public void onEnable() {
        }

        @Override
        public void onDisable() {
        }

        @Override
        public boolean isEnabled() {
            return plugin.isEnabled();
        }

        @Override
        public String getName() {
            return coins ? "SinnerCred-Coins" : "SinnerCred";
        }

        @Override
        public boolean hasBankSupport() {
            return false;
        }

        @Override
        public List<String> getBanks() {
            return Collections.emptyList();
        }

        @Override
        public int fractionalDigits() {
            return plugin.getConfig().getInt("currency.decimals", 2);
        }

        @Override
        public String format(double amount) {
            return plugin.formatAmount(amount);
        }

        @Override
        public String currencyNamePlural() {
            return coins ? plugin.getConfig().getString("currency.coins-plural", "Coins")
                : plugin.getConfig().getString("currency.plural", "Credits");
        }

        @Override
        public String currencyNameSingular() {
            return coins ? plugin.coinName() : plugin.currencyName();
        }

        @Override
        public boolean hasAccount(String playerName) {
            return Bukkit.getOfflinePlayerIfCached(playerName) != null || Bukkit.getOfflinePlayer(playerName).hasPlayedBefore();
        }

        @Override
        public boolean hasAccount(OfflinePlayer player) {
            return player != null;
        }

        @Override
        public boolean hasAccount(String playerName, String worldName) {
            return hasAccount(playerName);
        }

        @Override
        public boolean hasAccount(OfflinePlayer player, String worldName) {
            return hasAccount(player);
        }

        @Override
        public double getBalance(String playerName) {
            OfflinePlayer player = Bukkit.getOfflinePlayer(playerName);
            return getBalance(player);
        }

        @Override
        public double getBalance(OfflinePlayer player) {
            return player == null ? 0.0D : coins
                ? plugin.getCoinBalance(player.getUniqueId()) : plugin.getCreditBalance(player.getUniqueId());
        }

        @Override
        public double getBalance(String playerName, String world) {
            return getBalance(playerName);
        }

        @Override
        public double getBalance(OfflinePlayer player, String world) {
            return getBalance(player);
        }

        @Override
        public boolean has(String playerName, double amount) {
            return getBalance(playerName) >= amount;
        }

        @Override
        public boolean has(OfflinePlayer player, double amount) {
            return getBalance(player) >= amount;
        }

        @Override
        public boolean has(String playerName, String world, double amount) {
            return has(playerName, amount);
        }

        @Override
        public boolean has(OfflinePlayer player, String world, double amount) {
            return has(player, amount);
        }

        @Override
        public EconomyResponse withdrawPlayer(String playerName, double amount) {
            return withdrawPlayer(Bukkit.getOfflinePlayer(playerName), amount);
        }

        @Override
        public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
            if (player == null) {
                return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, plugin.messages.vaultText("vault-player-not-found"));
            }
            if (!Double.isFinite(amount) || amount <= 0) {
                return new EconomyResponse(0, getBalance(player), EconomyResponse.ResponseType.FAILURE, plugin.messages.vaultText("vault-invalid-amount"));
            }
            if (getBalance(player) < amount) {
                return new EconomyResponse(0, getBalance(player), EconomyResponse.ResponseType.FAILURE, plugin.messages.vaultText("vault-insufficient"));
            }
            boolean success = plugin.adjustEconomyBalance(player.getUniqueId(), amount, true, coins);
            if (!success) {
                return new EconomyResponse(0, getBalance(player), EconomyResponse.ResponseType.FAILURE, plugin.messages.vaultText("vault-transaction-failed"));
            }
            return new EconomyResponse(amount, getBalance(player), EconomyResponse.ResponseType.SUCCESS, "");
        }

        @Override
        public EconomyResponse withdrawPlayer(String playerName, String world, double amount) {
            return withdrawPlayer(playerName, amount);
        }

        @Override
        public EconomyResponse withdrawPlayer(OfflinePlayer player, String world, double amount) {
            return withdrawPlayer(player, amount);
        }

        @Override
        public EconomyResponse depositPlayer(String playerName, double amount) {
            return depositPlayer(Bukkit.getOfflinePlayer(playerName), amount);
        }

        @Override
        public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
            if (player == null) {
                return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, plugin.messages.vaultText("vault-player-not-found"));
            }
            if (!Double.isFinite(amount) || amount < 0) {
                return new EconomyResponse(0, getBalance(player), EconomyResponse.ResponseType.FAILURE, plugin.messages.vaultText("vault-invalid-amount"));
            }
            if (amount == 0) {
                return new EconomyResponse(0, getBalance(player), EconomyResponse.ResponseType.SUCCESS, "");
            }
            boolean success = plugin.adjustEconomyBalance(player.getUniqueId(), amount, false, coins);
            if (!success) {
                return new EconomyResponse(0, getBalance(player), EconomyResponse.ResponseType.FAILURE, plugin.messages.vaultText("vault-transaction-failed"));
            }
            return new EconomyResponse(amount, getBalance(player), EconomyResponse.ResponseType.SUCCESS, "");
        }

        @Override
        public EconomyResponse depositPlayer(String playerName, String world, double amount) {
            return depositPlayer(playerName, amount);
        }

        @Override
        public EconomyResponse depositPlayer(OfflinePlayer player, String world, double amount) {
            return depositPlayer(player, amount);
        }

        @Override
        public EconomyResponse createBank(String name, String player) {
            return bankingUnsupported();
        }

        @Override
        public EconomyResponse createBank(String name, OfflinePlayer player) {
            return bankingUnsupported();
        }

        @Override
        public EconomyResponse deleteBank(String name) {
            return bankingUnsupported();
        }

        @Override
        public EconomyResponse bankBalance(String name) {
            return bankingUnsupported();
        }

        @Override
        public EconomyResponse bankHas(String name, double amount) {
            return bankingUnsupported();
        }

        @Override
        public EconomyResponse bankWithdraw(String name, double amount) {
            return bankingUnsupported();
        }

        @Override
        public EconomyResponse bankDeposit(String name, double amount) {
            return bankingUnsupported();
        }

        @Override
        public EconomyResponse isBankOwner(String name, String playerName) {
            return bankingUnsupported();
        }

        @Override
        public EconomyResponse isBankOwner(String name, OfflinePlayer player) {
            return bankingUnsupported();
        }

        @Override
        public EconomyResponse isBankMember(String name, String playerName) {
            return bankingUnsupported();
        }

        @Override
        public EconomyResponse isBankMember(String name, OfflinePlayer player) {
            return bankingUnsupported();
        }

        private EconomyResponse bankingUnsupported() {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED,
                plugin.messages.vaultText("vault-banking-not-supported"));
        }

        @Override
        public boolean createPlayerAccount(String playerName) {
            return true;
        }

        @Override
        public boolean createPlayerAccount(OfflinePlayer player) {
            return true;
        }

        @Override
        public boolean createPlayerAccount(String playerName, String worldName) {
            return true;
        }

        @Override
        public boolean createPlayerAccount(OfflinePlayer player, String worldName) {
            return true;
        }
    }

    public static final class PlaceholderHook implements Hook {
        private final SinnerCredPlugin plugin;

        public PlaceholderHook(SinnerCredPlugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public String name() {
            return "placeholderapi";
        }

        @Override
        public void onEnable() {
        }

        @Override
        public void onDisable() {
        }
    }

    public static final class SinnerCredCommand implements CommandExecutor {
        private final SinnerCredPlugin plugin;
        private final boolean creditsRoot;

        public SinnerCredCommand(SinnerCredPlugin plugin, boolean creditsRoot) {
            this.plugin = plugin;
            this.creditsRoot = creditsRoot;
        }

        @Override
        public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            if (!sender.hasPermission("sinnercred.use")) {
                plugin.messages.send(sender, "no-permission");
                return true;
            }
            if (creditsRoot) {
                String[] normalizedArgs = new String[args.length + 1];
                normalizedArgs[0] = "credits";
                System.arraycopy(args, 0, normalizedArgs, 1, args.length);
                handleCredits(sender, normalizedArgs);
                return true;
            }
            if (args.length == 0) {
                sendUsage(sender);
                return true;
            }

            String action = plugin.commands.mainAction(args[0]);
            if (action == null) {
                sendUsage(sender);
                return true;
            }
            args = args.clone();
            args[0] = action;
            switch (action) {
                case "balance" -> showBalance(sender);
                case "pay" -> handlePayment(sender, args);
                case "gui" -> handleGui(sender, args);
                case "coins" -> handleCoins(sender, args);
                case "credits" -> handleCredits(sender, args);
                case "addcoins" -> handleCoinMutation(sender, args, "add");
                case "setcoins" -> handleCoinMutation(sender, args, "set");
                case "takecoins" -> handleCoinMutation(sender, args, "take");
                case "addcredits" -> handleCreditMutation(sender, args, "add");
                case "setcredits" -> handleCreditMutation(sender, args, "set");
                case "takecredits" -> handleCreditMutation(sender, args, "take");
                case "withdraw" -> handleWithdraw(sender, args);
                case "inspect" -> handleInspect(sender, args);
                case "lookup" -> handleLookup(sender, args);
                case "restore" -> handleRestore(sender, args);
                case "reload" -> handleReload(sender);
                case "cases", "confirm", "dismiss", "infractions", "votes", "vote", "cleanup" ->
                    plugin.duplicateMonitor.command(sender, action, args);
                default -> sendUsage(sender);
            }
            return true;
        }

        private void handleGui(CommandSender sender, String[] args) {
            if (!(sender instanceof Player player)) {
                plugin.messages.send(sender, "player-only");
                return;
            }
            if (args.length == 1) {
                if (plugin.betterGuiHook == null || !plugin.betterGuiHook.open(player)) {
                    plugin.messages.send(sender, "gui-unavailable");
                }
                return;
            }
            if (args.length != 2 || plugin.betterGuiHook == null) {
                plugin.messages.send(sender, "gui-unavailable");
                return;
            }
            plugin.betterGuiHook.action(player, args[1].toLowerCase(java.util.Locale.ROOT));
        }

        private void handlePayment(CommandSender sender, String[] args) {
            if (!(sender instanceof Player player)) {
                plugin.messages.send(sender, "player-only");
                return;
            }
            if (args.length != 4 || !(args[1].equalsIgnoreCase("coins") || args[1].equalsIgnoreCase("credits"))) {
                plugin.messages.send(sender, "usage-pay", "command", plugin.commands.mainLabel());
                return;
            }
            Player target = Bukkit.getPlayerExact(args[2]);
            if (target == null) {
                plugin.messages.send(sender, "player-not-found", "player", args[2]);
                return;
            }
            if (target.getUniqueId().equals(player.getUniqueId())) {
                plugin.messages.send(sender, "cannot-pay-self");
                return;
            }
            double amount;
            try {
                amount = Payment.parseAmount(args[3], plugin.getConfig().getInt("currency.decimals", 2));
            } catch (IllegalArgumentException exception) {
                plugin.messages.send(sender, "invalid-amount", "decimals",
                    Integer.toString(plugin.getConfig().getInt("currency.decimals", 2)));
                return;
            }
            boolean coins = args[1].equalsIgnoreCase("coins");
            double balance = coins ? plugin.getCoinBalance(player.getUniqueId()) : plugin.getCreditBalance(player.getUniqueId());
            if (balance < amount) {
                plugin.messages.send(sender, "insufficient-funds", "currency", coins ? plugin.coinName() : plugin.currencyName());
                return;
            }
            if (!plugin.transfer(player.getUniqueId(), target.getUniqueId(), coins, amount)) {
                plugin.messages.send(sender, "transaction-failed");
                return;
            }
            String formatted = plugin.formatAmount(amount) + " " + (coins ? plugin.coinName() : plugin.currencyName());
            double senderBalance = coins ? plugin.getCoinBalance(player.getUniqueId()) : plugin.getCreditBalance(player.getUniqueId());
            double targetBalance = coins ? plugin.getCoinBalance(target.getUniqueId()) : plugin.getCreditBalance(target.getUniqueId());
            plugin.messages.send(sender, "payment-sent", "player", target.getName(), "amount", formatted, "balance", plugin.formatAmount(senderBalance));
            plugin.messages.send(target, "payment-received", "player", player.getName(), "amount", formatted, "balance", plugin.formatAmount(targetBalance));
        }

        private void showBalance(CommandSender sender) {
            if (!(sender instanceof Player player)) {
                plugin.messages.send(sender, "player-only");
                return;
            }
            plugin.messages.send(sender, "balance", "coins-name", plugin.coinName(),
                "coins", plugin.formatAmount(plugin.getCoinBalance(player.getUniqueId())),
                "credits-name", plugin.currencyName(), "credits", plugin.formatAmount(plugin.getCreditBalance(player.getUniqueId())));
        }

        private void handleCoins(CommandSender sender, String[] args) {
            if (args.length < 2) {
                plugin.messages.send(sender, "usage-coins", "command", plugin.commands.mainLabel());
                return;
            }
            if (!sender.hasPermission("sinnercred.admin")) {
                plugin.messages.send(sender, "no-permission");
                return;
            }
            String action = plugin.commands.coinAction(args[1]);
            if (action == null) {
                plugin.messages.send(sender, "unknown-action", "action", args[1]);
                return;
            }
            handleCoinMutation(sender, args, action);
        }

        private void handleCredits(CommandSender sender, String[] args) {
            if (args.length == 1) {
                showBalance(sender);
                return;
            }
            String action = plugin.commands.creditAction(args[1]);
            if (action == null) {
                plugin.messages.send(sender, "usage-credits", "command", plugin.commands.creditLabel());
                return;
            }
            args = args.clone();
            args[1] = action;
            if (action.equals("balance")) {
                showBalance(sender);
                return;
            }
            if (action.equals("withdraw")) {
                handleWithdraw(sender, args);
                return;
            }
            if (action.equals("inspect")) {
                handleInspect(sender, args);
                return;
            }
            if (action.equals("lookup")) {
                handleLookup(sender, args);
                return;
            }
            if (action.equals("restore")) {
                handleRestore(sender, args);
                return;
            }
            if (action.equals("add") || action.equals("set") || action.equals("take")) {
                handleCreditMutation(sender, args, action);
                return;
            }
            plugin.messages.send(sender, "usage-credits", "command", plugin.commands.creditLabel());
        }

        private void handleCoinMutation(CommandSender sender, String[] args, String mode) {
            if (!sender.hasPermission("sinnercred.admin")) {
                plugin.messages.send(sender, "no-permission");
                return;
            }
            int playerIndex = args[0].equalsIgnoreCase("coins") ? 2 : 1;
            int amountIndex = playerIndex + 1;
            if (args.length <= amountIndex) {
                plugin.messages.send(sender, "usage-coins", "command", plugin.commands.mainLabel());
                return;
            }
            Player target = Bukkit.getPlayerExact(args[playerIndex]);
            if (target == null) {
                plugin.messages.send(sender, "player-not-found", "player", args[playerIndex]);
                return;
            }
            try {
                double amount = Double.parseDouble(args[amountIndex]);
                if (!Double.isFinite(amount) || amount < 0.0D) {
                    plugin.messages.send(sender, "invalid-nonnegative");
                    return;
                }
                switch (mode.toLowerCase()) {
                    case "add", "give" -> {
                        if (!plugin.depositCoins(target.getUniqueId(), amount)) {
                            plugin.messages.send(sender, amount == 0.0D ? "invalid-positive" : "transaction-failed");
                            return;
                        }
                    }
                    case "set" -> {
                        if (!plugin.trySetCoinBalance(target.getUniqueId(), amount)) {
                            plugin.messages.send(sender, "transaction-failed");
                            return;
                        }
                    }
                    case "take", "remove" -> {
                        if (!plugin.withdrawCoins(target.getUniqueId(), amount)) {
                            if (plugin.getCoinBalance(target.getUniqueId()) < amount) {
                                plugin.messages.send(sender, "target-insufficient", "currency", plugin.coinName());
                            } else {
                                plugin.messages.send(sender, "transaction-failed");
                            }
                            return;
                        }
                    }
                    default -> {
                        plugin.messages.send(sender, "unknown-action", "action", mode);
                        return;
                    }
                }
                plugin.messages.send(sender, "economy-updated", "player", target.getName(), "currency", plugin.coinName(),
                    "balance", plugin.formatAmount(plugin.getCoinBalance(target.getUniqueId())));
            } catch (NumberFormatException exception) {
                plugin.messages.send(sender, "invalid-number");
            }
        }

        private void handleCreditMutation(CommandSender sender, String[] args, String mode) {
            if (!sender.hasPermission("sinnercred.admin")) {
                plugin.messages.send(sender, "no-permission");
                return;
            }
            int playerIndex = args[0].equalsIgnoreCase("credits") ? 2 : 1;
            int amountIndex = playerIndex + 1;
            if (args.length <= amountIndex) {
                plugin.messages.send(sender, "usage-credit-mutation", "command", plugin.commands.mainLabel());
                return;
            }
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[playerIndex]);
            if (target.getName() == null) {
                plugin.messages.send(sender, "player-not-found", "player", args[playerIndex]);
                return;
            }
            try {
                double amount = Double.parseDouble(args[amountIndex]);
                if (!Double.isFinite(amount) || amount < 0.0D) {
                    plugin.messages.send(sender, "invalid-nonnegative");
                    return;
                }
                switch (mode.toLowerCase()) {
                    case "add", "give" -> {
                        if (!plugin.depositCredits(target.getUniqueId(), amount)) {
                            plugin.messages.send(sender, amount == 0.0D ? "invalid-positive" : "transaction-failed");
                            return;
                        }
                        Bukkit.getPluginManager().callEvent(new CreditPurchaseEvent(target, amount));
                    }
                    case "set" -> {
                        if (!plugin.trySetCreditBalance(target.getUniqueId(), amount)) {
                            plugin.messages.send(sender, "transaction-failed");
                            return;
                        }
                    }
                    case "take", "remove" -> {
                        if (!plugin.withdrawCredits(target.getUniqueId(), amount)) {
                            if (plugin.getCreditBalance(target.getUniqueId()) < amount) {
                                plugin.messages.send(sender, "target-insufficient", "currency", plugin.currencyName());
                            } else {
                                plugin.messages.send(sender, "transaction-failed");
                            }
                            return;
                        }
                    }
                    default -> {
                        plugin.messages.send(sender, "unknown-action", "action", mode);
                        return;
                    }
                }
                String targetName = target.getName() == null ? args[playerIndex] : target.getName();
                plugin.messages.send(sender, "economy-updated", "player", targetName, "currency", plugin.currencyName(),
                    "balance", plugin.formatAmount(plugin.getCreditBalance(target.getUniqueId())));
            } catch (NumberFormatException exception) {
                plugin.messages.send(sender, "invalid-number");
            }
        }

        private void handleWithdraw(CommandSender sender, String[] args) {
            if (!(sender instanceof Player player)) {
                plugin.messages.send(sender, "player-only");
                return;
            }
            int amountIndex = args[0].equalsIgnoreCase("credits") ? 2 : 1;
            if (args.length <= amountIndex) {
                plugin.messages.send(sender, "usage-withdraw", "command", plugin.commands.creditLabel());
                return;
            }
            double amount;
            try {
                amount = Double.parseDouble(args[amountIndex]);
            } catch (NumberFormatException exception) {
                plugin.messages.send(sender, "invalid-number");
                return;
            }
            if (!Double.isFinite(amount) || amount <= 0.0D) {
                plugin.messages.send(sender, "invalid-positive");
                return;
            }
            if (plugin.getCreditBalance(player.getUniqueId()) < amount) {
                plugin.messages.send(sender, "insufficient-funds", "currency", plugin.currencyName());
                return;
            }
            ItemStack item = plugin.withdrawCreditItem(player, amount);
            if (item == null) {
                plugin.messages.send(sender, "transaction-failed");
                return;
            }
            if (player.getInventory().firstEmpty() == -1) {
                player.getWorld().dropItemNaturally(player.getLocation(), item);
            } else {
                player.getInventory().addItem(item);
            }
            plugin.messages.send(sender, "withdrawn", "amount", plugin.formatAmount(amount));
        }

        private void handleInspect(CommandSender sender, String[] args) {
            boolean creditsCommand = args[0].equalsIgnoreCase("credits");
            if (sender instanceof Player player && (args.length == 1 || creditsCommand && args.length == 2)) {
                ItemStack item = player.getInventory().getItemInMainHand();
                if (plugin.isCreditItem(item)) {
                    CreditTokenRecord record = plugin.getCreditRecord(item);
                    if (record != null) {
                        sendRecord(sender, record);
                        return;
                    }
                }
            }
            String token = creditsCommand ? (args.length >= 3 ? args[2] : null) : (args.length >= 2 ? args[1] : null);
            if (token == null) {
                plugin.messages.send(sender, "usage-inspect", "command", plugin.commands.mainLabel());
                return;
            }
            CreditTokenRecord record = plugin.getCreditRecord(token);
            if (record == null) {
                plugin.messages.send(sender, "record-not-found", "token", token);
                return;
            }
            sendRecord(sender, record);
        }

        private void handleLookup(CommandSender sender, String[] args) {
            if (!sender.hasPermission("sinnercred.lookup") && !sender.hasPermission("sinnercred.admin")) {
                plugin.messages.send(sender, "no-permission");
                return;
            }
            boolean creditsCommand = args[0].equalsIgnoreCase("credits");
            String token = creditsCommand ? (args.length >= 3 ? args[2] : null) : (args.length >= 2 ? args[1] : null);
            if (token == null) {
                plugin.messages.send(sender, "usage-lookup", "command", plugin.commands.mainLabel());
                return;
            }
            CreditTokenRecord record = plugin.getCreditRecord(token);
            if (record == null) {
                plugin.messages.send(sender, "record-not-found", "token", token);
                return;
            }
            sendRecord(sender, record);
            plugin.messages.send(sender, "last-holder", "holder", record.lastKnownHolder());
            plugin.messages.send(sender, "last-location", "location", record.lastKnownLocation());
            plugin.messages.send(sender, "last-event", "event", record.lastEvent());
            plugin.messages.send(sender, "last-seen", "seen", record.lastSeenDate());
            plugin.messages.send(sender, "destroyed-by", "cause", record.destructionCause().isEmpty()
                ? plugin.messages.text("not-recorded") : record.destructionCause());
            try {
                for (TokenDatabase.History history : plugin.database.history(token)) {
                    plugin.messages.send(sender, "token-history-entry", "seen", Instant.ofEpochMilli(history.seenAt()).toString(),
                        "holder", history.holder(), "location", history.location(), "event", history.event());
                }
            } catch (SQLException exception) {
                plugin.getLogger().severe("Unable to load token history: " + exception.getMessage());
                plugin.messages.send(sender, "transaction-failed");
            }
        }

        private void sendRecord(CommandSender sender, CreditTokenRecord record) {
            plugin.messages.send(sender, "token", "token", record.token());
            plugin.messages.send(sender, "owner", "owner", record.ownerName());
            plugin.messages.send(sender, "amount", "amount", plugin.formatAmount(record.amount()));
            plugin.messages.send(sender, "status", "status", record.status());
            plugin.messages.send(sender, "redeemer", "redeemer", record.redeemer().isEmpty()
                ? plugin.messages.text("none") : record.redeemer());
            plugin.messages.send(sender, "created", "created", record.createdDate());
        }

        private void handleRestore(CommandSender sender, String[] args) {
            if (!(sender instanceof Player player)) {
                plugin.messages.send(sender, "player-only");
                return;
            }
            if (!sender.hasPermission("sinnercred.admin")) {
                plugin.messages.send(sender, "no-permission");
                return;
            }
            boolean creditsCommand = args[0].equalsIgnoreCase("credits");
            String token = creditsCommand ? (args.length >= 3 ? args[2] : null) : (args.length >= 2 ? args[1] : null);
            if (token == null) {
                plugin.messages.send(sender, "usage-restore", "command", plugin.commands.mainLabel());
                return;
            }
            CreditTokenRecord record = plugin.getCreditRecord(token);
            if (record == null) {
                plugin.messages.send(sender, "record-not-found", "token", token);
                return;
            }
            if (!"ACTIVE".equalsIgnoreCase(record.status())) {
                plugin.messages.send(sender, "restore-redeemed");
                return;
            }
            ItemStack tokenItem = plugin.createCreditItem(record);
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(tokenItem);
            overflow.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
            plugin.messages.send(sender, "restored", "token", token);
        }

        private void handleReload(CommandSender sender) {
            if (!sender.hasPermission("sinnercred.admin")) {
                plugin.messages.send(sender, "no-permission");
                return;
            }
            plugin.reloadConfig();
            try {
                plugin.messages.reload();
            } catch (IOException | InvalidConfigurationException exception) {
                plugin.getLogger().severe("Unable to reload ChatMessages.yml: " + exception.getMessage());
                plugin.messages.send(sender, "reload-failed");
                return;
            }
            plugin.messages.send(sender, "reloaded");
        }

        private void sendUsage(CommandSender sender) {
            plugin.messages.send(sender, "usage", "command", plugin.commands.mainLabel());
        }
    }
}
