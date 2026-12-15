package dev.sinnercosmetics;

import dev.sinnermc.update.SinnerUpdateChecker;
import dev.sinnerdupeguard.api.DupeGuardService;
import dev.sinnerdupeguard.api.TokenInfo;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public final class SinnerCosmeticsPlugin extends JavaPlugin {
    private DupeGuardService dupeGuard;
    private CosmeticsStorage storage;
    private CosmeticCatalog catalog;
    private EcoItemsHook ecoItems;
    private CosmeticAppearance appearance;
    private WingManager wings;
    private CosmeticEquipment equipment;
    private CosmeticMenu menu;
    private NamespacedKey ticketKey;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        boolean configUpdated = false;
        if (getConfig().getDouble("wing-display.behind", 0.45) == 0.45) {
            getConfig().set("wing-display.behind", 0.3);
            configUpdated = true;
        }
        if (!getConfig().contains("wing-display.mode", true)) {
            getConfig().set("wing-display.mode", "DISPLAYED");
            configUpdated = true;
        }
        if (!getConfig().contains("wing-display.follow-mode", true)) {
            getConfig().set("wing-display.follow-mode", "TELEPORT");
            configUpdated = true;
        }
        if (!getConfig().contains("wing-display.layered.behind", true)) {
            getConfig().set("wing-display.layered.behind", 0.22);
            configUpdated = true;
        }
        if (configUpdated) {
            saveConfig();
        }
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            getLogger().severe("Could not create the plugin data folder.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (!Files.exists(getDataFolder().toPath().resolve("cosmetics.yml"))) {
            saveResource("cosmetics.yml", false);
        }
        try {
            catalog = new CosmeticCatalog(getDataFolder().toPath().resolve("cosmetics.yml").toFile());
            storage = new CosmeticsStorage(getDataFolder(), getConfig());
        } catch (IllegalArgumentException | IOException | InvalidConfigurationException | SQLException exception) {
            getLogger().severe("Could not initialize cosmetics data: " + exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        dupeGuard = getServer().getServicesManager().load(DupeGuardService.class);
        if (dupeGuard == null) {
            getLogger().severe("SinnerAntiDupe is installed but its DupeGuardService is unavailable.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        ecoItems = new EcoItemsHook(this);
        if (!ecoItems.isAvailable()) {
            getLogger().warning("EcoItems is not enabled. Cosmetics stay locked until EcoItems is installed.");
        }
        appearance = new CosmeticAppearance(this);
        wings = new WingManager(this);
        equipment = new CosmeticEquipment(this, appearance, wings);
        menu = new CosmeticMenu(this);
        ticketKey = new NamespacedKey(this, "ticket-skin");
        getServer().getPluginManager().registerEvents(menu, this);
        getServer().getPluginManager().registerEvents(new CosmeticListener(this), this);
        CosmeticsCommand command = new CosmeticsCommand(this, new PackImporter(this));
        getCommand("sinnercosmetics").setExecutor(command);
        getCommand("sinnercosmetics").setTabCompleter(command);
        Bukkit.getOnlinePlayers().forEach(equipment::applySaved);
        SinnerUpdateChecker.check(this);
    }

    @Override
    public void onDisable() {
        if (equipment != null) {
            Bukkit.getOnlinePlayers().forEach(player -> {
                equipment.restoreAll(player);
                equipment.restoreWearables(player);
            });
        }
        if (wings != null) {
            wings.close();
        }
        if (storage != null) {
            try {
                storage.close();
            } catch (SQLException exception) {
                getLogger().severe("Could not close cosmetics storage cleanly: " + exception.getMessage());
            }
        }
    }

    void reloadSettings() throws IOException, InvalidConfigurationException, SQLException {
        String previousConfig = getConfig().saveToString();
        reloadConfig();

        CosmeticCatalog nextCatalog;
        CosmeticsStorage nextStorage;
        try {
            nextCatalog = new CosmeticCatalog(getDataFolder().toPath().resolve("cosmetics.yml").toFile());
            nextStorage = new CosmeticsStorage(getDataFolder(), getConfig());
        } catch (IOException | InvalidConfigurationException | SQLException | RuntimeException exception) {
            try {
                getConfig().loadFromString(previousConfig);
            } catch (InvalidConfigurationException restoreFailure) {
                exception.addSuppressed(restoreFailure);
            }
            throw exception;
        }

        CosmeticsStorage previousStorage = storage;
        storage = nextStorage;
        catalog = nextCatalog;
        if (previousStorage != null) {
            try {
                previousStorage.close();
            } catch (SQLException exception) {
                getLogger().severe("Could not close the previous cosmetics storage cleanly: " + exception.getMessage());
            }
        }

        if (wings != null) {
            wings.close();
        }
        wings = new WingManager(this);
        equipment = new CosmeticEquipment(this, appearance, wings);
        Bukkit.getOnlinePlayers().forEach(equipment::applySaved);
    }

    ItemStack createTicket(CosmeticDefinition definition, Player owner) throws SQLException {
        Material material = Material.matchMaterial(getConfig().getString("ticket.material", "PAPER"));
        if (material == null || material.isAir()) {
            throw new IllegalArgumentException("ticket.material must be a non-air material");
        }
        ecoItems.item(definition.ecoItemId());
        ItemStack ticket = new ItemStack(material);
        ItemMeta meta = ticket.getItemMeta();
        MiniMessage miniMessage = MiniMessage.miniMessage();
        meta.displayName(miniMessage.deserialize(getConfig().getString("ticket.name", "<light_purple><bold>Cosmetic Ticket")));
        List<Component> lore = getConfig().getStringList("ticket.lore").stream()
            .map(line -> miniMessage.deserialize(line.replace("{name}", definition.name()).replace("{id}", definition.id())))
            .toList();
        meta.lore(lore);
        meta.getPersistentDataContainer().set(ticketKey, PersistentDataType.STRING, definition.id());
        ticket.setItemMeta(meta);
        return dupeGuard.issue(ticket, "cosmetic:" + definition.id(), owner.getUniqueId());
    }

    boolean redeem(Player player, ItemStack item) throws SQLException {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        String id = item.getItemMeta().getPersistentDataContainer().get(ticketKey, PersistentDataType.STRING);
        CosmeticDefinition definition = id == null ? null : catalog.get(id);
        if (definition == null || definition.category() == CosmeticDefinition.Category.FUTURE_ITEMS) {
            player.sendMessage(Component.text("This is not a valid cosmetic ticket."));
            return false;
        }
        if (!ecoItems.isAvailable()) {
            player.sendMessage(Component.text("EcoItems must be enabled to redeem cosmetic tickets."));
            return false;
        }
        if (storage.isOwned(player.getUniqueId(), definition.id())) {
            player.sendMessage(Component.text("You already own this cosmetic. Trade it before redeeming another ticket."));
            return false;
        }
        Optional<TokenInfo> token = dupeGuard.inspect(item);
        if (token.isEmpty() || !token.get().itemType().equals("cosmetic:" + definition.id())) {
            player.sendMessage(Component.text("The ticket has no valid anti-dupe record."));
            return false;
        }
        String operationId = "cosmetic:" + player.getUniqueId() + ":" + definition.id();
        if (!dupeGuard.consume(item, player.getUniqueId(), operationId)) {
            player.sendMessage(Component.text("This ticket has already been consumed or revoked."));
            return false;
        }
        String tokenId = token.get().tokenId();
        storage.redeem(player.getUniqueId(), definition.id(), tokenId);
        if (item.getAmount() <= 1) {
            player.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
        } else {
            item.setAmount(item.getAmount() - 1);
        }
        player.sendMessage(Component.text("Unlocked " + definition.name() + ". It is now available in your cosmetics menu."));
        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
        return true;
    }

    DupeGuardService dupeGuard() {
        return dupeGuard;
    }

    CosmeticsStorage storage() {
        return storage;
    }

    CosmeticCatalog catalog() {
        return catalog;
    }

    EcoItemsHook ecoItems() {
        return ecoItems;
    }

    CosmeticEquipment equipment() {
        return equipment;
    }

    CosmeticMenu menu() {
        return menu;
    }

    WingManager wingsManager() {
        return wings;
    }

    NamespacedKey getTicketKey() {
        return ticketKey;
    }
}
