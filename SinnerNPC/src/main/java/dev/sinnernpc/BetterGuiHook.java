package dev.sinnernpc;

import dev.sinnernpc.hook.Hook;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

final class BetterGuiHook implements Hook {
    private static final String MENU_FILE = "sinnernpc.yml";
    private final SinnerNPCPlugin plugin;
    private Path menuFile;
    private boolean ready;

    BetterGuiHook(SinnerNPCPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "BetterGUI";
    }

    @Override
    public boolean available() {
        return ready && Bukkit.getPluginManager().isPluginEnabled("BetterGUI")
                && Files.isRegularFile(menuFile);
    }

    @Override
    public void enable() {
        Plugin betterGui = Bukkit.getPluginManager().getPlugin("BetterGUI");
        if (betterGui == null || !betterGui.isEnabled()) {
            return;
        }
        menuFile = betterGui.getDataFolder().toPath().resolve("menu").resolve(MENU_FILE);
        try {
            Files.createDirectories(menuFile.getParent());
            if (!Files.exists(menuFile)) {
                Files.writeString(menuFile, menu(), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
                if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "reloadmenu")) {
                    plugin.getLogger().warning("BetterGUI could not reload menus; run /reloadmenu after fixing it.");
                    return;
                }
            }
            ready = true;
        } catch (IOException exception) {
            plugin.getLogger().warning("Unable to create BetterGUI menu: " + exception.getMessage());
        }
    }

    @Override
    public void disable() {
        ready = false;
    }

    boolean open(Player player) {
        if (!available() || !player.hasPermission("sinnernpc.admin")) {
            return false;
        }
        Plugin betterGui = Bukkit.getPluginManager().getPlugin("BetterGUI");
        YamlConfiguration config = YamlConfiguration.loadConfiguration(
                betterGui.getDataFolder().toPath().resolve("config.yml").toFile());
        String name = config.getBoolean("trim-menu-file-extension", false) ? "sinnernpc" : MENU_FILE;
        return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "openmenu " + name + " " + player.getName());
    }

    static String menu() {
        String[][] buttons = {
            {"select", "Select NPC in sight", "spyglass", "sel"},
            {"edit", "Edit selected NPC", "comparator", "edit"},
            {"list", "NPC list and teleport", "book", "listmenu"},
            {"walk", "Walk to me", "leather_boots", "walk"},
            {"near", "Look nearby", "ender_eye", "looknear"},
            {"far", "Look farther", "ender_pearl", "lookfar"},
            {"off", "Stop looking", "ender_chest", "lookoff"},
            {"show", "Show name", "name_tag", "namevisible on"},
            {"hide", "Hide name", "paper", "namevisible off"},
            {"hand", "Equip hand", "iron_sword", "gear hand"},
            {"offhand", "Equip offhand", "shield", "gear offhand"},
            {"head", "Equip head", "iron_helmet", "gear head"},
            {"chest", "Equip chest", "iron_chestplate", "gear chest"},
            {"legs", "Equip legs", "iron_leggings", "gear legs"},
            {"feet", "Equip feet", "iron_boots", "gear feet"}
        };
        StringBuilder yaml = new StringBuilder("# SinnerNPC menu; edit this file to customize it.\n")
                .append("menu-settings:\n  name: '&8SinnerNPC'\n  rows: 3\n  permission: sinnernpc.admin\n");
        for (int i = 0; i < buttons.length; i++) {
            yaml.append("\n").append(buttons[i][0]).append(":\n  NAME: '&e").append(buttons[i][1])
                    .append("'\n  ID: ").append(buttons[i][2])
                    .append("\n  POSITION-X: ").append(i % 9 + 1)
                    .append("\n  POSITION-Y: ").append(i / 9 + 1)
                    .append("\n  COMMAND: 'sinnernpc:sinnernpc ").append(buttons[i][3])
                    .append("'\n  CLOSE-ON-CLICK: true\n");
        }
        return yaml.append("\nclose:\n  NAME: '&cClose'\n  ID: barrier\n")
                .append("  POSITION-X: 9\n  POSITION-Y: 3\n  CLOSE-ON-CLICK: true\n").toString();
    }
}
