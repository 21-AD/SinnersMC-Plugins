package dev.sinnercred;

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
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

    @Override
    public void onEnable() {
        saveDefaultConfig();
        balanceFile = new File(getDataFolder(), "balances.yml");
        loadBalances();
        creditRecordFile = new File(getDataFolder(), "credit-items.yml");
        if (!creditRecordFile.exists()) {
            creditRecordFile.getParentFile().mkdirs();
            saveResource("credit-items.yml", false);
        }
        loadCreditRecords();

        SinnerCredCommand commandExecutor = new SinnerCredCommand(this);
        Objects.requireNonNull(getCommand("sinnercred"), "sinnercred command missing from plugin.yml").setExecutor(commandExecutor);
        Objects.requireNonNull(getCommand("credits"), "credits command missing from plugin.yml").setExecutor(commandExecutor);

        Bukkit.getPluginManager().registerEvents(this, this);

        if (getServer().getPluginManager().isPluginEnabled("Vault")) {
            VaultEconomyHook vaultEconomyHook = new VaultEconomyHook(this);
            hookManager.register(vaultEconomyHook);
            getServer().getServicesManager().register(Economy.class, vaultEconomyHook, this, ServicePriority.High);
            getLogger().info("Vault economy integration registered.");
        }

        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            hookManager.register(new PlaceholderHook(this));
            getLogger().info("PlaceholderAPI hook enabled.");
        }

        Bukkit.getScheduler().runTaskTimer(this, this::scanDuplicateCreditItems, 20L * 60L, 20L * 60L);
        getLogger().info("SinnerCred enabled.");
    }

    @Override
    public void onDisable() {
        saveBalances();
        saveCreditRecords();
        hookManager.unregisterAll();
        getServer().getServicesManager().unregisterAll(this);
    }

    public double getCoinBalance(UUID playerId) {
        return coinBalances.getOrDefault(playerId, 0.0D);
    }

    public double getCreditBalance(UUID playerId) {
        return creditBalances.getOrDefault(playerId, 0.0D);
    }

    public void setCoinBalance(UUID playerId, double amount) {
        coinBalances.put(playerId, Math.max(0.0D, amount));
        saveBalances();
    }

    public void setCreditBalance(UUID playerId, double amount) {
        creditBalances.put(playerId, Math.max(0.0D, amount));
        saveBalances();
    }

    private void loadBalances() {
        if (!balanceFile.exists()) {
            return;
        }
        FileConfiguration config = YamlConfiguration.loadConfiguration(balanceFile);
        loadBalanceSection(config, "coins", coinBalances);
        loadBalanceSection(config, "credits", creditBalances);
    }

    private void loadBalanceSection(FileConfiguration config, String path, Map<UUID, Double> balances) {
        if (!config.isConfigurationSection(path)) {
            return;
        }
        for (String id : config.getConfigurationSection(path).getKeys(false)) {
            try {
                UUID playerId = UUID.fromString(id);
                double amount = config.getDouble(path + "." + id);
                if (Double.isFinite(amount) && amount >= 0.0D) {
                    balances.put(playerId, amount);
                }
            } catch (IllegalArgumentException ignored) {
                getLogger().warning("Ignoring invalid player UUID in " + path + " balances: " + id);
            }
        }
    }

    private void saveBalances() {
        FileConfiguration config = new YamlConfiguration();
        coinBalances.forEach((playerId, amount) -> config.set("coins." + playerId, amount));
        creditBalances.forEach((playerId, amount) -> config.set("credits." + playerId, amount));
        try {
            config.save(balanceFile);
        } catch (IOException exception) {
            getLogger().warning("Failed to save balances: " + exception.getMessage());
        }
    }

    public boolean depositCoins(UUID playerId, double amount) {
        if (amount <= 0.0D) {
            return false;
        }
        setCoinBalance(playerId, getCoinBalance(playerId) + amount);
        return true;
    }

    public boolean withdrawCoins(UUID playerId, double amount) {
        if (amount <= 0.0D) {
            return false;
        }
        if (getCoinBalance(playerId) < amount) {
            return false;
        }
        setCoinBalance(playerId, getCoinBalance(playerId) - amount);
        return true;
    }

    public boolean depositCredits(UUID playerId, double amount) {
        if (amount <= 0.0D) {
            return false;
        }
        setCreditBalance(playerId, getCreditBalance(playerId) + amount);
        return true;
    }

    public boolean withdrawCredits(UUID playerId, double amount) {
        if (amount <= 0.0D) {
            return false;
        }
        if (getCreditBalance(playerId) < amount) {
            return false;
        }
        setCreditBalance(playerId, getCreditBalance(playerId) - amount);
        return true;
    }

    public String currencyName() {
        return getConfig().getString("currency.singular", "Credit");
    }

    public String coinName() {
        return getConfig().getString("currency.coins-singular", "Coin");
    }

    public String formatAmount(double amount) {
        int decimals = getConfig().getInt("currency.decimals", 2);
        return String.format("%1$." + decimals + "f", amount);
    }

    public ItemStack createCreditItem(UUID ownerId, String ownerName, double amount) {
        long createdAt = System.currentTimeMillis();
        String token = UUID.randomUUID().toString();
        CreditTokenRecord record = new CreditTokenRecord(token, ownerId, ownerName, amount, "", createdAt, 0L, "ACTIVE", "withdraw", ownerName, "Not located yet", "Created", "", createdAt);
        creditRecords.put(token, record);
        saveCreditRecords();
        return createCreditItem(record);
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

        List<String> lore = new ArrayList<>();
        for (String line : getConfig().getStringList("credit-item.lore")) {
            lore.add(ChatColor.translateAlternateColorCodes('&', line
                .replace("{owner}", record.ownerName())
                .replace("{amount}", formatAmount(record.amount()))
                .replace("{token}", token)
                .replace("{status}", record.status())));
        }
        meta.setLore(lore);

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

    public boolean isCreditItem(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(new NamespacedKey(this, CREDIT_TOKEN_KEY), PersistentDataType.STRING);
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
        return creditRecords.get(token);
    }

    public CreditTokenRecord getCreditRecord(String token) {
        return creditRecords.get(token);
    }

    public void redeemCreditItem(Player player, ItemStack item) {
        if (!isCreditItem(item)) {
            return;
        }
        CreditTokenRecord record = getCreditRecord(item);
        if (record == null || !"ACTIVE".equalsIgnoreCase(record.status())) {
            return;
        }

        String token = record.token();
        if (record.amount() <= 0.0D) {
            return;
        }

        player.getInventory().setItemInMainHand(null);
        depositCredits(player.getUniqueId(), record.amount());
        CreditTokenRecord updated = new CreditTokenRecord(
            record.token(),
            record.ownerId(),
            record.ownerName(),
            record.amount(),
            player.getName(),
            record.createdAt(),
            System.currentTimeMillis(),
            "REDEEMED",
            record.source(),
            player.getName(),
            formatLocation(player.getLocation()),
            "Redeemed",
            "",
            System.currentTimeMillis()
        );
        creditRecords.put(token, updated);
        saveCreditRecords();

        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer data = meta.getPersistentDataContainer();
        data.set(new NamespacedKey(this, CREDIT_STATUS_KEY), PersistentDataType.STRING, "REDEEMED");
        data.set(new NamespacedKey(this, CREDIT_REDEEMER_KEY), PersistentDataType.STRING, player.getName());
        meta.setLore(List.of(ChatColor.GRAY + "Status: REDEEMED", ChatColor.GRAY + "Redeemed by: " + player.getName()));
        item.setItemMeta(meta);

        player.sendMessage(ChatColor.translateAlternateColorCodes('&', "&aRedeemed &6" + formatAmount(record.amount()) + " &acredits."));
    }

    public void loadCreditRecords() {
        if (!creditRecordFile.exists()) {
            return;
        }
        FileConfiguration config = YamlConfiguration.loadConfiguration(creditRecordFile);
        if (!config.isConfigurationSection("records")) {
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
                creditRecords.put(token, new CreditTokenRecord(token, UUID.fromString(owner), ownerName, amount, redeemer, createdAt, redeemedAt, status, source, lastKnownHolder, lastKnownLocation, lastEvent, destructionCause, lastSeenAt));
            } catch (IllegalArgumentException ignored) {
                creditRecords.put(token, new CreditTokenRecord(token, UUID.randomUUID(), ownerName, amount, redeemer, createdAt, redeemedAt, status, source, lastKnownHolder, lastKnownLocation, lastEvent, destructionCause, lastSeenAt));
            }
        }
    }

    public void saveCreditRecords() {
        FileConfiguration config = new YamlConfiguration();
        for (Map.Entry<String, CreditTokenRecord> entry : creditRecords.entrySet()) {
            CreditTokenRecord record = entry.getValue();
            config.set("records." + record.token() + ".owner", record.ownerId().toString());
            config.set("records." + record.token() + ".owner-name", record.ownerName());
            config.set("records." + record.token() + ".amount", record.amount());
            config.set("records." + record.token() + ".redeemer", record.redeemer());
            config.set("records." + record.token() + ".created-at", record.createdAt());
            config.set("records." + record.token() + ".redeemed-at", record.redeemedAt());
            config.set("records." + record.token() + ".status", record.status());
            config.set("records." + record.token() + ".source", record.source());
            config.set("records." + record.token() + ".last-known-holder", record.lastKnownHolder());
            config.set("records." + record.token() + ".last-known-location", record.lastKnownLocation());
            config.set("records." + record.token() + ".last-event", record.lastEvent());
            config.set("records." + record.token() + ".destruction-cause", record.destructionCause());
            config.set("records." + record.token() + ".last-seen-at", record.lastSeenAt());
        }
        try {
            config.save(creditRecordFile);
        } catch (IOException exception) {
            getLogger().warning("Failed to save credit records: " + exception.getMessage());
        }
    }

    private void scanDuplicateCreditItems() {
        Map<String, List<ItemEntry>> byToken = new HashMap<>();
        boolean recordsChanged = false;
        for (Player player : Bukkit.getOnlinePlayers()) {
            String playerLocation = formatLocation(player.getLocation());
            recordsChanged |= collectInventory(player.getInventory(), byToken, player.getName(), "Player inventory at " + playerLocation);
            recordsChanged |= collectInventory(player.getEnderChest(), byToken, player.getName(), "Ender chest (player last seen at " + playerLocation + ")");
        }

        for (org.bukkit.World world : Bukkit.getWorlds()) {
            for (org.bukkit.Chunk chunk : world.getLoadedChunks()) {
                for (org.bukkit.block.BlockState state : chunk.getTileEntities()) {
                    if (state instanceof InventoryHolder holder) {
                        Inventory inventory = state instanceof org.bukkit.block.Chest chest
                            ? chest.getBlockInventory()
                            : holder.getInventory();
                        String container = state.getType().name() + " at " + formatLocation(state.getLocation());
                        recordsChanged |= collectInventory(inventory, byToken, state.getType().name(), container);
                    }
                }
            }
            for (Item item : world.getEntitiesByClass(Item.class)) {
                ItemStack stack = item.getItemStack();
                if (isCreditItem(stack)) {
                    recordsChanged |= updateTrackedLocation(
                        stack,
                        "Dropped item",
                        formatLocation(item.getLocation()),
                        "Last seen on the ground",
                        ""
                    );
                    CreditTokenRecord record = getCreditRecord(stack);
                    if (record != null && "ACTIVE".equalsIgnoreCase(record.status())) {
                        byToken.computeIfAbsent(record.token(), ignored -> new ArrayList<>())
                            .add(new ItemEntry(item::remove, record.createdAt(), record.ownerName()));
                    }
                }
            }
            for (ItemFrame frame : world.getEntitiesByClass(ItemFrame.class)) {
                ItemStack stack = frame.getItem();
                if (!isCreditItem(stack)) {
                    continue;
                }
                String frameLocation = formatLocation(frame.getLocation());
                recordsChanged |= updateTrackedLocation(stack, "Item frame", frameLocation, "Displayed in item frame", "");
                CreditTokenRecord record = getCreditRecord(stack);
                if (record != null && "ACTIVE".equalsIgnoreCase(record.status())) {
                    byToken.computeIfAbsent(record.token(), ignored -> new ArrayList<>())
                        .add(new ItemEntry(() -> frame.setItem(null), record.createdAt(), record.ownerName()));
                }
            }
        }
        if (recordsChanged) {
            saveCreditRecords();
        }

        for (Map.Entry<String, List<ItemEntry>> entry : byToken.entrySet()) {
            List<ItemEntry> items = entry.getValue();
            if (items.size() <= 1) {
                continue;
            }
            CreditTokenRecord record = creditRecords.get(entry.getKey());
            if (record == null || !"ACTIVE".equalsIgnoreCase(record.status())) {
                continue;
            }

            items.sort(Comparator.comparingLong(itemEntry -> itemEntry.recordCreatedAt()));
            ItemEntry keep = items.getFirst();
            for (int i = 1; i < items.size(); i++) {
                ItemEntry extra = items.get(i);
                extra.remove().run();
                getLogger().info("Removed duplicate credit token " + entry.getKey() + " keeping oldest token from " + keep.ownerName());
            }
        }
    }

    private boolean collectInventory(Inventory inventory, Map<String, List<ItemEntry>> byToken, String holder, String location) {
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
            recordsChanged |= updateTrackedLocation(item, holder, location, "Last seen in inventory", "");
            CreditTokenRecord record = getCreditRecord(item);
            if (record == null || !"ACTIVE".equalsIgnoreCase(record.status())) {
                continue;
            }
            int itemSlot = slot;
            byToken.computeIfAbsent(record.token(), ignored -> new ArrayList<>())
                .add(new ItemEntry(() -> inventory.clear(itemSlot), record.createdAt(), record.ownerName()));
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
            && record.destructionCause().equals(destructionCause)) {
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
                if (updateTrackedLocation(trackedStack, "Dropped item", formatLocation(damageLocation), "Destroyed by " + cause, cause)) {
                    saveCreditRecords();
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
        if (updateTrackedLocation(item.getItemStack(), "Dropped item", formatLocation(item.getLocation()), "Item despawned", "DESPAWNED")) {
            saveCreditRecords();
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

    private record ItemEntry(Runnable remove, long recordCreatedAt, String ownerName) {}

    public static final class VaultEconomyHook implements Hook, Economy {
        private final SinnerCredPlugin plugin;

        public VaultEconomyHook(SinnerCredPlugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public String name() {
            return "vault-economy";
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
            return "SinnerCred";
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
            return plugin.getConfig().getString("currency.plural", "Credits");
        }

        @Override
        public String currencyNameSingular() {
            return plugin.getConfig().getString("currency.singular", "Credit");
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
            return plugin.getCreditBalance(player.getUniqueId());
        }

        @Override
        public double getBalance(OfflinePlayer player) {
            return player == null ? 0.0D : plugin.getCreditBalance(player.getUniqueId());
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
            OfflinePlayer player = Bukkit.getOfflinePlayer(playerName);
            if (amount < 0) {
                return new EconomyResponse(0, getBalance(player), EconomyResponse.ResponseType.FAILURE, "Amount must be positive.");
            }
            if (!plugin.withdrawCredits(player.getUniqueId(), amount)) {
                return new EconomyResponse(0, getBalance(player), EconomyResponse.ResponseType.FAILURE, "Insufficient funds.");
            }
            return new EconomyResponse(amount, getBalance(player), EconomyResponse.ResponseType.SUCCESS, "");
        }

        @Override
        public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
            if (player == null) {
                return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Player not found.");
            }
            return withdrawPlayer(player.getName(), amount);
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
            OfflinePlayer player = Bukkit.getOfflinePlayer(playerName);
            if (amount < 0) {
                return new EconomyResponse(0, getBalance(player), EconomyResponse.ResponseType.FAILURE, "Amount must be positive.");
            }
            plugin.depositCredits(player.getUniqueId(), amount);
            return new EconomyResponse(amount, getBalance(player), EconomyResponse.ResponseType.SUCCESS, "");
        }

        @Override
        public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
            if (player == null) {
                return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Player not found.");
            }
            return depositPlayer(player.getName(), amount);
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
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Banking is not supported.");
        }

        @Override
        public EconomyResponse createBank(String name, OfflinePlayer player) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Banking is not supported.");
        }

        @Override
        public EconomyResponse deleteBank(String name) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Banking is not supported.");
        }

        @Override
        public EconomyResponse bankBalance(String name) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Banking is not supported.");
        }

        @Override
        public EconomyResponse bankHas(String name, double amount) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Banking is not supported.");
        }

        @Override
        public EconomyResponse bankWithdraw(String name, double amount) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Banking is not supported.");
        }

        @Override
        public EconomyResponse bankDeposit(String name, double amount) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Banking is not supported.");
        }

        @Override
        public EconomyResponse isBankOwner(String name, String playerName) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Banking is not supported.");
        }

        @Override
        public EconomyResponse isBankOwner(String name, OfflinePlayer player) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Banking is not supported.");
        }

        @Override
        public EconomyResponse isBankMember(String name, String playerName) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Banking is not supported.");
        }

        @Override
        public EconomyResponse isBankMember(String name, OfflinePlayer player) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Banking is not supported.");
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

        public SinnerCredCommand(SinnerCredPlugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            if (command.getName().equalsIgnoreCase("credits")) {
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

            switch (args[0].toLowerCase()) {
                case "balance", "bal", "check" -> showBalance(sender);
                case "coins" -> handleCoins(sender, args);
                case "credits" -> handleCredits(sender, args);
                case "credit" -> handleCredits(sender, args);
                case "addcoins", "givecoins" -> handleCoinMutation(sender, args, "add");
                case "setcoins" -> handleCoinMutation(sender, args, "set");
                case "takecoins", "removecoins" -> handleCoinMutation(sender, args, "take");
                case "addcredits", "givecredits" -> handleCreditMutation(sender, args, "add");
                case "setcredits" -> handleCreditMutation(sender, args, "set");
                case "takecredits", "removecredits" -> handleCreditMutation(sender, args, "take");
                case "withdraw" -> handleWithdraw(sender, args);
                case "inspect" -> handleInspect(sender, args);
                case "lookup", "info" -> handleLookup(sender, args);
                case "restore" -> handleRestore(sender, args);
                case "reload" -> handleReload(sender);
                default -> sendUsage(sender);
            }
            return true;
        }

        private void showBalance(CommandSender sender) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(ChatColor.RED + "This command can only be used by a player.");
                return;
            }
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8[&6SinnerCred&8]&r " + plugin.coinName() + ": " + plugin.formatAmount(plugin.getCoinBalance(player.getUniqueId())) + " | " + plugin.currencyName() + ": " + plugin.formatAmount(plugin.getCreditBalance(player.getUniqueId()))));
        }

        private void handleCoins(CommandSender sender, String[] args) {
            if (args.length < 2) {
                sender.sendMessage(ChatColor.RED + "Usage: /sinnercred coins <add|set|take> <player> <amount>");
                return;
            }
            if (!sender.hasPermission("sinnercred.admin")) {
                sender.sendMessage(ChatColor.RED + "You do not have permission to do that.");
                return;
            }
            handleCoinMutation(sender, args, args[1]);
        }

        private void handleCredits(CommandSender sender, String[] args) {
            if (args.length == 1 || args[1].equalsIgnoreCase("balance")) {
                showBalance(sender);
                return;
            }
            if (args.length >= 2 && (args[1].equalsIgnoreCase("withdraw") || args[1].equalsIgnoreCase("take-item"))) {
                handleWithdraw(sender, args);
                return;
            }
            if (args.length >= 2 && args[1].equalsIgnoreCase("inspect")) {
                handleInspect(sender, args);
                return;
            }
            if (args.length >= 2 && (args[1].equalsIgnoreCase("lookup") || args[1].equalsIgnoreCase("info"))) {
                handleLookup(sender, args);
                return;
            }
            if (args.length >= 2 && args[1].equalsIgnoreCase("restore")) {
                handleRestore(sender, args);
                return;
            }
            if (args.length >= 2 && (args[1].equalsIgnoreCase("add") || args[1].equalsIgnoreCase("give") || args[1].equalsIgnoreCase("set") || args[1].equalsIgnoreCase("take"))) {
                handleCreditMutation(sender, args, args[1]);
                return;
            }
            sender.sendMessage(ChatColor.RED + "Usage: /credits <balance|withdraw|inspect|restore|add|set|take> ...");
        }

        private void handleCoinMutation(CommandSender sender, String[] args, String mode) {
            if (!sender.hasPermission("sinnercred.admin")) {
                sender.sendMessage(ChatColor.RED + "You do not have permission to do that.");
                return;
            }
            int playerIndex = args[0].equalsIgnoreCase("coins") ? 2 : 1;
            int amountIndex = playerIndex + 1;
            if (args.length <= amountIndex) {
                sender.sendMessage(ChatColor.RED + "Usage: /sinnercred coins <add|set|take> <player> <amount>");
                return;
            }
            Player target = Bukkit.getPlayerExact(args[playerIndex]);
            if (target == null) {
                sender.sendMessage(ChatColor.RED + "Player not found: " + args[playerIndex]);
                return;
            }
            try {
                double amount = Double.parseDouble(args[amountIndex]);
                if (!Double.isFinite(amount) || amount < 0.0D) {
                    sender.sendMessage(ChatColor.RED + "Please enter a finite, non-negative amount.");
                    return;
                }
                switch (mode.toLowerCase()) {
                    case "add", "give" -> plugin.depositCoins(target.getUniqueId(), amount);
                    case "set" -> plugin.setCoinBalance(target.getUniqueId(), amount);
                    case "take", "remove" -> plugin.withdrawCoins(target.getUniqueId(), amount);
                    default -> {
                        sender.sendMessage(ChatColor.RED + "Unknown action: " + mode);
                        return;
                    }
                }
                sender.sendMessage(ChatColor.GREEN + "Updated " + target.getName() + "'s " + plugin.coinName() + " balance to " + plugin.formatAmount(plugin.getCoinBalance(target.getUniqueId())) + ".");
            } catch (NumberFormatException exception) {
                sender.sendMessage(ChatColor.RED + "Please enter a valid amount.");
            }
        }

        private void handleCreditMutation(CommandSender sender, String[] args, String mode) {
            if (!sender.hasPermission("sinnercred.admin")) {
                sender.sendMessage(ChatColor.RED + "You do not have permission to do that.");
                return;
            }
            int playerIndex = args[0].equalsIgnoreCase("credits") ? 2 : 1;
            int amountIndex = playerIndex + 1;
            if (args.length <= amountIndex) {
                sender.sendMessage(ChatColor.RED + "Usage: /sinnercred credits <add|set|take> <player> <amount>");
                return;
            }
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[playerIndex]);
            if (target.getName() == null) {
                sender.sendMessage(ChatColor.RED + "Player not found: " + args[playerIndex]);
                return;
            }
            try {
                double amount = Double.parseDouble(args[amountIndex]);
                if (!Double.isFinite(amount) || amount < 0.0D) {
                    sender.sendMessage(ChatColor.RED + "Please enter a finite, non-negative amount.");
                    return;
                }
                switch (mode.toLowerCase()) {
                    case "add", "give" -> {
                        if (!plugin.depositCredits(target.getUniqueId(), amount)) {
                            sender.sendMessage(ChatColor.RED + "Please enter an amount greater than zero.");
                            return;
                        }
                        Bukkit.getPluginManager().callEvent(new CreditPurchaseEvent(target, amount));
                    }
                    case "set" -> plugin.setCreditBalance(target.getUniqueId(), amount);
                    case "take", "remove" -> {
                        if (!plugin.withdrawCredits(target.getUniqueId(), amount)) {
                            sender.sendMessage(ChatColor.RED + "The player does not have enough credits.");
                            return;
                        }
                    }
                    default -> {
                        sender.sendMessage(ChatColor.RED + "Unknown action: " + mode);
                        return;
                    }
                }
                String targetName = target.getName() == null ? args[playerIndex] : target.getName();
                sender.sendMessage(ChatColor.GREEN + "Updated " + targetName + "'s " + plugin.currencyName() + " balance to " + plugin.formatAmount(plugin.getCreditBalance(target.getUniqueId())) + ".");
            } catch (NumberFormatException exception) {
                sender.sendMessage(ChatColor.RED + "Please enter a valid amount.");
            }
        }

        private void handleWithdraw(CommandSender sender, String[] args) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(ChatColor.RED + "This command can only be used by a player.");
                return;
            }
            int amountIndex = args[0].equalsIgnoreCase("credits") ? 2 : 1;
            if (args.length <= amountIndex) {
                sender.sendMessage(ChatColor.RED + "Usage: /credits withdraw <amount>");
                return;
            }
            double amount;
            try {
                amount = Double.parseDouble(args[amountIndex]);
            } catch (NumberFormatException exception) {
                sender.sendMessage(ChatColor.RED + "Please enter a valid amount.");
                return;
            }
            if (!Double.isFinite(amount) || amount <= 0.0D) {
                sender.sendMessage(ChatColor.RED + "Please enter an amount greater than zero.");
                return;
            }
            if (!plugin.withdrawCredits(player.getUniqueId(), amount)) {
                sender.sendMessage(ChatColor.RED + "You do not have enough credits to withdraw that amount.");
                return;
            }
            ItemStack item = plugin.createCreditItem(player.getUniqueId(), player.getName(), amount);
            if (player.getInventory().firstEmpty() == -1) {
                player.getWorld().dropItemNaturally(player.getLocation(), item);
            } else {
                player.getInventory().addItem(item);
            }
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&aWithdrawn &6" + plugin.formatAmount(amount) + " &acredits as a token."));
        }

        private void handleInspect(CommandSender sender, String[] args) {
            boolean creditsCommand = args[0].equalsIgnoreCase("credits");
            if (sender instanceof Player player && (args.length == 1 || creditsCommand && args.length == 2)) {
                ItemStack item = player.getInventory().getItemInMainHand();
                if (plugin.isCreditItem(item)) {
                    CreditTokenRecord record = plugin.getCreditRecord(item);
                    if (record != null) {
                        sender.sendMessage(ChatColor.YELLOW + "Token: " + record.token());
                        sender.sendMessage(ChatColor.YELLOW + "Owner: " + record.ownerName());
                        sender.sendMessage(ChatColor.YELLOW + "Amount: " + plugin.formatAmount(record.amount()));
                        sender.sendMessage(ChatColor.YELLOW + "Status: " + record.status());
                        sender.sendMessage(ChatColor.YELLOW + "Redeemer: " + (record.redeemer().isEmpty() ? "None" : record.redeemer()));
                        sender.sendMessage(ChatColor.YELLOW + "Created: " + record.createdDate());
                        return;
                    }
                }
            }
            String token = creditsCommand ? (args.length >= 3 ? args[2] : null) : (args.length >= 2 ? args[1] : null);
            if (token == null) {
                sender.sendMessage(ChatColor.RED + "Usage: /sinnercred inspect <token>");
                return;
            }
            CreditTokenRecord record = plugin.getCreditRecord(token);
            if (record == null) {
                sender.sendMessage(ChatColor.RED + "No credit record found for token: " + token);
                return;
            }
            sender.sendMessage(ChatColor.YELLOW + "Token: " + record.token());
            sender.sendMessage(ChatColor.YELLOW + "Owner: " + record.ownerName());
            sender.sendMessage(ChatColor.YELLOW + "Amount: " + plugin.formatAmount(record.amount()));
            sender.sendMessage(ChatColor.YELLOW + "Status: " + record.status());
            sender.sendMessage(ChatColor.YELLOW + "Redeemer: " + (record.redeemer().isEmpty() ? "None" : record.redeemer()));
            sender.sendMessage(ChatColor.YELLOW + "Created: " + record.createdDate());
        }

        private void handleLookup(CommandSender sender, String[] args) {
            if (!sender.hasPermission("sinnercred.lookup")) {
                sender.sendMessage(ChatColor.RED + "You do not have permission to look up credit token history.");
                return;
            }
            boolean creditsCommand = args[0].equalsIgnoreCase("credits");
            String token = creditsCommand ? (args.length >= 3 ? args[2] : null) : (args.length >= 2 ? args[1] : null);
            if (token == null) {
                sender.sendMessage(ChatColor.RED + "Usage: /sinnercred lookup <token>");
                return;
            }
            CreditTokenRecord record = plugin.getCreditRecord(token);
            if (record == null) {
                sender.sendMessage(ChatColor.RED + "No credit record found for token: " + token);
                return;
            }
            sender.sendMessage(ChatColor.YELLOW + "Token: " + record.token());
            sender.sendMessage(ChatColor.YELLOW + "Owner: " + record.ownerName());
            sender.sendMessage(ChatColor.YELLOW + "Amount: " + plugin.formatAmount(record.amount()));
            sender.sendMessage(ChatColor.YELLOW + "Status: " + record.status());
            sender.sendMessage(ChatColor.YELLOW + "Redeemer: " + (record.redeemer().isEmpty() ? "None" : record.redeemer()));
            sender.sendMessage(ChatColor.YELLOW + "Created: " + record.createdDate());
            sender.sendMessage(ChatColor.YELLOW + "Last holder: " + record.lastKnownHolder());
            sender.sendMessage(ChatColor.YELLOW + "Last location: " + record.lastKnownLocation());
            sender.sendMessage(ChatColor.YELLOW + "Last event: " + record.lastEvent());
            sender.sendMessage(ChatColor.YELLOW + "Last seen: " + record.lastSeenDate());
            sender.sendMessage(ChatColor.YELLOW + "Destroyed by: " + (record.destructionCause().isEmpty() ? "Not recorded" : record.destructionCause()));
        }

        private void handleRestore(CommandSender sender, String[] args) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(ChatColor.RED + "This command can only be used by a player.");
                return;
            }
            if (!sender.hasPermission("sinnercred.admin")) {
                sender.sendMessage(ChatColor.RED + "You do not have permission to do that.");
                return;
            }
            boolean creditsCommand = args[0].equalsIgnoreCase("credits");
            String token = creditsCommand ? (args.length >= 3 ? args[2] : null) : (args.length >= 2 ? args[1] : null);
            if (token == null) {
                sender.sendMessage(ChatColor.RED + "Usage: /sinnercred restore <token>");
                return;
            }
            CreditTokenRecord record = plugin.getCreditRecord(token);
            if (record == null) {
                sender.sendMessage(ChatColor.RED + "No record found for token: " + token);
                return;
            }
            if (!"ACTIVE".equalsIgnoreCase(record.status())) {
                sender.sendMessage(ChatColor.RED + "Redeemed credit tokens cannot be restored.");
                return;
            }
            ItemStack tokenItem = plugin.createCreditItem(record);
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(tokenItem);
            overflow.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
            sender.sendMessage(ChatColor.GREEN + "Restored credit token " + token + " to your inventory.");
        }

        private void handleReload(CommandSender sender) {
            if (!sender.hasPermission("sinnercred.admin")) {
                sender.sendMessage(ChatColor.RED + "You do not have permission to do that.");
                return;
            }
            plugin.reloadConfig();
            sender.sendMessage(ChatColor.GREEN + "SinnerCred configuration reloaded.");
        }

        private void sendUsage(CommandSender sender) {
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8[&6SinnerCred&8]&r &7Usage: /sinnercred <balance|withdraw|inspect|restore|addcredits|setcredits|takecredits|addcoins|setcoins|takecoins>"));
        }
    }
}