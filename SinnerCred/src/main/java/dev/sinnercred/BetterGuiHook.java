package dev.sinnercred;

import dev.sinnercred.hook.Hook;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput.OptionEntry;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class BetterGuiHook implements Hook {
    private static final String MENU_FILE = "sinnercred.yml";
    private static final String COMMAND_MARKER = "# SinnerCred command: ";
    private static final Set<String> ADMIN_ACTIONS = Set.of("restore", "addcoins", "setcoins", "takecoins",
        "addcredits", "setcredits", "takecredits", "reload");
    private final SinnerCredPlugin plugin;
    private final CommandRegistry commands;
    private Path menuFile;
    private boolean ready;

    BetterGuiHook(SinnerCredPlugin plugin, CommandRegistry commands) {
        this.plugin = plugin;
        this.commands = commands;
    }

    @Override
    public String name() {
        return "bettergui";
    }

    @Override
    public void onEnable() {
        Plugin betterGui = Bukkit.getPluginManager().getPlugin("BetterGUI");
        String guiAlias = commands.mainAlias("gui");
        if (betterGui == null || !betterGui.isEnabled() || !commands.mainEnabled() || guiAlias == null) {
            plugin.getLogger().warning("BetterGUI menu requires an enabled main command and gui subcommand.");
            return;
        }
        menuFile = betterGui.getDataFolder().toPath().resolve("menu").resolve(MENU_FILE);
        try {
            Files.createDirectories(menuFile.getParent());
            String prefix = plugin.getName().toLowerCase(java.util.Locale.ROOT) + ":" + commands.mainLabel() + " " + guiAlias;
            boolean changed = false;
            if (!Files.exists(menuFile)) {
                Files.writeString(menuFile, buildMenu(plugin.getName().toLowerCase(java.util.Locale.ROOT),
                    commands.mainLabel(), guiAlias), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
                changed = true;
            } else {
                String existing = Files.readString(menuFile, StandardCharsets.UTF_8);
                String updated = updateMenuCommands(existing, prefix);
                if (updated == null) {
                    plugin.getLogger().warning("Existing BetterGUI menu has no SinnerCred command marker; update its command labels manually if needed.");
                } else if (!updated.equals(existing)) {
                    Path temporary = Files.createTempFile(menuFile.getParent(), "sinnercred-menu-", ".tmp");
                    try {
                        Files.writeString(temporary, updated, StandardCharsets.UTF_8);
                        Files.move(temporary, menuFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } finally {
                        Files.deleteIfExists(temporary);
                    }
                    changed = true;
                }
            }
            if (changed) {
                if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "reloadmenu")) {
                    plugin.getLogger().warning("BetterGUI could not reload its menus. Run /reloadmenu after fixing it.");
                    return;
                }
            }
            ready = true;
        } catch (IOException exception) {
            plugin.getLogger().severe("Unable to create BetterGUI menu: " + exception.getMessage());
        }
    }

    @Override
    public void onDisable() {
        ready = false;
    }

    boolean open(Player player) {
        Plugin betterGui = Bukkit.getPluginManager().getPlugin("BetterGUI");
        if (!ready || betterGui == null || !betterGui.isEnabled() || !Files.isRegularFile(menuFile)) {
            return false;
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(betterGui.getDataFolder().toPath().resolve("config.yml").toFile());
        String name = config.getBoolean("trim-menu-file-extension", false) ? "sinnercred" : MENU_FILE;
        return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "openmenu " + name + " " + player.getName());
    }

    void action(Player player, String action) {
        if (!ready || !Bukkit.getPluginManager().isPluginEnabled("BetterGUI")) {
            plugin.messages().send(player, "gui-unavailable");
            return;
        }
        if (ADMIN_ACTIONS.contains(action) && !player.hasPermission("sinnercred.admin")
            || action.equals("lookup") && !player.hasPermission("sinnercred.lookup")) {
            plugin.messages().send(player, "no-permission");
            return;
        }
        switch (action) {
            case "balance", "reload" -> run(player, action);
            case "inspect-held" -> run(player, "inspect");
            case "redeem" -> {
                ItemStack item = player.getInventory().getItemInMainHand();
                SinnerCredPlugin.CreditTokenRecord record = plugin.getCreditRecord(item);
                if (record == null || !record.status().equalsIgnoreCase("ACTIVE") || record.amount() <= 0) {
                    plugin.messages().send(player, "gui-invalid-token");
                } else {
                    plugin.redeemCreditItem(player, item);
                }
            }
            case "pay", "withdraw", "inspect", "lookup", "restore",
                "addcoins", "setcoins", "takecoins", "addcredits", "setcredits", "takecredits" ->
                showDialog(player, action);
            default -> plugin.messages().send(player, "gui-disabled-action");
        }
    }

    private void showDialog(Player player, String action) {
        if (commands.mainAlias(action) == null) {
            plugin.messages().send(player, "gui-disabled-action");
            return;
        }
        boolean pay = action.equals("pay");
        boolean playerInput = pay || action.endsWith("coins") || action.endsWith("credits");
        boolean amountInput = pay || playerInput || action.equals("withdraw");
        boolean tokenInput = action.equals("inspect") || action.equals("lookup") || action.equals("restore");
        List<DialogInput> inputs = new ArrayList<>();
        if (pay) {
            inputs.add(DialogInput.singleOption("currency", plugin.messages().component("gui-currency"), List.of(
                OptionEntry.create("credits", plugin.messages().component("gui-credits"), true),
                OptionEntry.create("coins", plugin.messages().component("gui-coins"), false)
            )).build());
        }
        if (playerInput) {
            inputs.add(DialogInput.text("player", plugin.messages().component("gui-player")).maxLength(16).build());
        }
        if (amountInput) {
            inputs.add(DialogInput.text("amount", plugin.messages().component("gui-amount")).maxLength(32).build());
        }
        if (tokenInput) {
            inputs.add(DialogInput.text("token", plugin.messages().component("gui-token")).maxLength(36).build());
        }
        Dialog dialog = Dialog.create(builder -> builder.empty()
            .base(DialogBase.builder(plugin.messages().component("gui-title-" + action)).inputs(inputs).build())
            .type(DialogType.confirmation(
                ActionButton.builder(plugin.messages().component("gui-confirm"))
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player respondent && respondent.getUniqueId().equals(player.getUniqueId())) {
                            submit(respondent, action, view, playerInput, amountInput, tokenInput, pay);
                        }
                    }, ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(5)).build())).build(),
                ActionButton.builder(plugin.messages().component("gui-cancel")).build()
            )));
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                player.showDialog(dialog);
            }
        });
    }

    private void submit(Player player, String action, DialogResponseView view,
                        boolean playerInput, boolean amountInput, boolean tokenInput, boolean pay) {
        String target = playerInput ? view.getText("player") : null;
        String amount = amountInput ? view.getText("amount") : null;
        String token = tokenInput ? view.getText("token") : null;
        String currency = pay ? view.getText("currency") : null;
        if (playerInput && (target == null || !target.matches("[A-Za-z0-9_]{1,16}"))
            || amountInput && (amount == null || !amount.matches("[0-9]+(\\.[0-9]+)?"))
            || tokenInput && (token == null || !token.matches("[0-9a-fA-F-]{36}"))
            || pay && !("coins".equals(currency) || "credits".equals(currency))) {
            plugin.messages().send(player, "gui-invalid-input");
            return;
        }
        if (pay) {
            run(player, action, currency, target, amount);
        } else if (playerInput) {
            run(player, action, target, amount);
        } else if (amountInput) {
            run(player, action, amount);
        } else {
            run(player, action, token);
        }
    }

    private void run(Player player, String action, String... args) {
        String alias = commands.mainAlias(action);
        if (alias == null || !commands.mainEnabled()) {
            plugin.messages().send(player, "gui-disabled-action");
            return;
        }
        String input = plugin.getName().toLowerCase(java.util.Locale.ROOT) + ":" + commands.mainLabel() + " " + alias;
        if (args.length > 0) {
            input += " " + String.join(" ", args);
        }
        if (!Bukkit.dispatchCommand(player, input)) {
            plugin.messages().send(player, "gui-unavailable");
        }
    }

    static String buildMenu(String namespace, String mainLabel, String guiAlias) {
        String[][] buttons = {
            {"balance", "Balance", "gold_ingot"}, {"pay", "Pay a player", "emerald"},
            {"withdraw", "Withdraw a token", "paper"}, {"redeem", "Redeem held token", "book"},
            {"inspect-held", "Inspect held token", "spyglass"}, {"inspect", "Inspect token ID", "map"},
            {"lookup", "Look up token", "compass"}, {"restore", "Restore token", "chest"},
            {"addcredits", "Add Credits", "gold_ingot"}, {"setcredits", "Set Credits", "gold_block"},
            {"takecredits", "Take Credits", "gold_nugget"}, {"addcoins", "Add Coins", "sunflower"},
            {"setcoins", "Set Coins", "gold_block"}, {"takecoins", "Take Coins", "gold_nugget"},
            {"reload", "Reload configuration", "redstone"}
        };
        StringBuilder yaml = new StringBuilder(COMMAND_MARKER).append(namespace).append(":").append(mainLabel)
            .append(" ").append(guiAlias).append("\nmenu-settings:\n  name: '&8SinnerCred'\n  rows: 3\n  permission: sinnercred.use\n");
        for (int i = 0; i < buttons.length; i++) {
            yaml.append("\n").append(buttons[i][0]).append(":\n  NAME: '&e").append(buttons[i][1])
                .append("'\n  ID: ").append(buttons[i][2])
                .append("\n  POSITION-X: ").append(i % 9 + 1)
                .append("\n  POSITION-Y: ").append(i / 9 + 1)
                .append("\n  COMMAND: '").append(namespace).append(":")
                .append(mainLabel).append(" ").append(guiAlias).append(" ").append(buttons[i][0])
                .append("'\n  CLOSE-ON-CLICK: true\n");
        }
        yaml.append("\nclose:\n  NAME: '&cClose'\n  ID: barrier\n  POSITION-X: 9\n  POSITION-Y: 3\n  CLOSE-ON-CLICK: true\n");
        return yaml.toString();
    }

    static String updateMenuCommands(String content, String newPrefix) {
        int end = content.indexOf('\n');
        if (end < 0 || !content.startsWith(COMMAND_MARKER)) {
            return null;
        }
        String oldPrefix = content.substring(COMMAND_MARKER.length(), end).trim();
        if (!oldPrefix.matches("[a-z0-9_-]+:[a-z0-9_-]+ [a-z0-9_-]+")) {
            return null;
        }
        return COMMAND_MARKER + newPrefix + content.substring(end)
            .replace("COMMAND: '" + oldPrefix + " ", "COMMAND: '" + newPrefix + " ");
    }
}
