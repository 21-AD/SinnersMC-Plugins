package dev.sinnerchat.integration;

import dev.sinnerchat.SinnerChatPlugin;
import dev.sinnerchat.api.SinnerChatHook;
import dev.sinnerchat.chat.ColorPrice;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class BetterGuiHook implements SinnerChatHook {
    public static final String MENU_FILE = "sinnerchat-chatcolor.yml";
    private static final Pattern SAFE_ID = Pattern.compile("[a-z0-9_-]{1,32}");
    private SinnerChatPlugin plugin;
    private Path menuPath;

    @Override
    public String name() {
        return "bettergui";
    }

    @Override
    public void onEnable(SinnerChatPlugin plugin) {
        this.plugin = plugin;
        this.menuPath = plugin.getDataFolder().toPath().getParent()
            .resolve("BetterGUI")
            .resolve("menu")
            .resolve(MENU_FILE);
        refreshMenu();
    }

    public boolean openFor(Player player) {
        if (plugin == null || !Bukkit.getPluginManager().isPluginEnabled("BetterGUI")) {
            return false;
        }
        if (!Files.isRegularFile(menuPath)) {
            refreshMenu();
        }
        Plugin betterGui = Bukkit.getPluginManager().getPlugin("BetterGUI");
        if (betterGui == null) {
            return false;
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(
            betterGui.getDataFolder().toPath().resolve("config.yml").toFile());
        String name = config.getBoolean("trim-menu-file-extension", false) ? "sinnerchat-chatcolor" : MENU_FILE;
        return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "openmenu " + name + " " + player.getName());
    }

    public void refreshMenu() {
        if (plugin == null || !Bukkit.getPluginManager().isPluginEnabled("BetterGUI")) {
            return;
        }
        try {
            Files.createDirectories(menuPath.getParent());
            Files.writeString(menuPath, buildMenu(), StandardCharsets.UTF_8);
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "reloadmenu");
            plugin.getLogger().info("Generated BetterGUI chat-color menu at " + menuPath);
        } catch (IOException exception) {
            plugin.getLogger().severe("Unable to write BetterGUI chat-color menu: " + exception.getMessage());
        }
    }

    @Override
    public void onDisable() {
        plugin = null;
    }

    String buildMenu() {
        ConfigurationSection colors = plugin.getConfig().getConfigurationSection("chat-colors");
        List<String> lines = new ArrayList<>();
        lines.add("menu-settings:");
        lines.add("  name: '&8Chat Colors'");
        lines.add("  rows: 6");
        lines.add("  command: sinnerchatcolors");
        lines.add("  permission: sinnerchat.use");
        lines.add("  auto-refresh: 0");
        lines.add("");

        int buttonIndex = 0;
        if (colors != null) {
            for (String id : colors.getKeys(false)) {
                if (!SAFE_ID.matcher(id).matches()) {
                    plugin.getLogger().warning("Skipping invalid color ID in BetterGUI menu: " + id);
                    continue;
                }
                boolean hasCoinPrice = plugin.getConfig().isSet("chat-colors." + id + ".cost-coins");
                if (buttonIndex >= 26) {
                    plugin.getLogger().warning("BetterGUI chat-color menu supports 26 configured colors plus a close button; remaining colors are omitted from the GUI.");
                    break;
                }

                int selectSlot = buttonIndex * 2;
                int buySlot = selectSlot + 1;
                int x = selectSlot % 9 + 1;
                int y = selectSlot / 9 + 1;
                int buyX = buySlot % 9 + 1;
                int buyY = buySlot / 9 + 1;
                String displayName = plugin.getConfig().getString("chat-colors." + id + ".display-name", id);
                String hex = plugin.getConfig().getString("chat-colors." + id + ".hex", "#FFFFFF");
                List<String> gradientStops = plugin.getConfig().getStringList("chat-colors." + id + ".gradient");
                String gradient = String.join(" -> ", gradientStops);
                if (!gradientStops.isEmpty()) {
                    hex = gradientStops.getFirst();
                }
                var price = ColorPrice.parse(plugin.getConfig().get("chat-colors." + id + ".cost-credits"), true);

                lines.add("select-" + id + ":");
                lines.add("  NAME: '" + yamlQuote("&#" + stripHash(hex) + displayName) + "'");
                lines.add("  LORE:");
                lines.add("    - '&7" + yamlQuote(gradient.isEmpty() ? hex : gradient) + "'");
                lines.add("    - '&aClick to select if unlocked'");
                lines.add("  ID: " + selectMaterial(id));
                lines.add("  POSITION-X: " + x);
                lines.add("  POSITION-Y: " + y);
                lines.add("  COMMAND: 'chatcolor enable " + id + "'");
                lines.add("  CLOSE-ON-CLICK: true");
                lines.add("");

                lines.add("buy-" + id + ":");
                lines.add("  NAME: '&6Unlock " + yamlQuote(displayName) + "'");
                lines.add("  LORE:");
                lines.add("    - '&7Price: &f" + (price.isPresent() ? plugin.formatCredits(price.getAsDouble()) + " Credits" : "Unavailable") + "'");
                if (hasCoinPrice) {
                    var coinCost = ColorPrice.parse(plugin.getConfig().get("chat-colors." + id + ".cost-coins"), false);
                    lines.add("    - '&7Or: &f" + (coinCost.isPresent() ? plugin.formatCredits(coinCost.getAsDouble()) + " Coins" : "Unavailable") + "'");
                    lines.add("    - '&eLeft-click for Credits; right-click for Coins'");
                } else {
                    lines.add("    - '&eClick to purchase'");
                }
                lines.add("  ID: " + (price.isPresent() && price.getAsDouble() <= 0.0D ? "lime_dye" : "gold_nugget"));
                lines.add("  POSITION-X: " + buyX);
                lines.add("  POSITION-Y: " + buyY);
                if (hasCoinPrice) {
                    lines.add("  COMMAND:");
                    lines.add("    LEFT: 'chatcolor buy " + id + " credits'");
                    lines.add("    RIGHT: 'chatcolor buy " + id + " coins'");
                } else {
                    lines.add("  COMMAND: 'chatcolor buy " + id + "'");
                }
                lines.add("  CLOSE-ON-CLICK: true");
                lines.add("");
                buttonIndex++;
            }
        }

        lines.add("close-menu:");
        lines.add("  NAME: '&cClose'");
        lines.add("  ID: barrier");
        lines.add("  POSITION-X: 9");
        lines.add("  POSITION-Y: 6");
        lines.add("  COMMAND: 'closeinventory'");
        lines.add("  CLOSE-ON-CLICK: true");
        return String.join("\n", lines) + "\n";
    }

    private String stripHash(String hex) {
        return hex.startsWith("#") ? hex.substring(1) : hex;
    }

    private String yamlQuote(String value) {
        return value.replace("'", "''").replace("\n", " ").replace("\r", " ");
    }

    private String selectMaterial(String id) {
        String configured = plugin.getConfig().getString("chat-colors." + id + ".material", "name_tag");
        return configured.toLowerCase(Locale.ROOT).replace(' ', '_');
    }
}
