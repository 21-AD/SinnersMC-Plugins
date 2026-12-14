package dev.sinnercred;

import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class CommandRegistry {
    private final SinnerCredPlugin plugin;
    private final List<Command> registered = new ArrayList<>();
    private Map<String, String> mainActions;
    private Map<String, String> creditActions;
    private Map<String, String> coinActions;
    private String mainLabel;
    private String creditLabel;
    private boolean mainEnabled;

    CommandRegistry(SinnerCredPlugin plugin) {
        this.plugin = plugin;
    }

    void register() throws IOException, InvalidConfigurationException {
        File file = new File(plugin.getDataFolder(), "Commands.yml");
        if (!file.isFile()) {
            plugin.saveResource("Commands.yml", false);
        }
        YamlConfiguration config = new YamlConfiguration();
        config.load(file);
        mainActions = actions(config, "subcommands", Set.of("balance", "pay", "gui", "coins", "credits", "addcoins",
            "setcoins", "takecoins", "addcredits", "setcredits", "takecredits", "withdraw", "inspect", "lookup", "restore", "reload",
            "cases", "confirm", "dismiss", "infractions", "votes", "vote", "cleanup"));
        Map<String, String> withDefaults = new HashMap<>(mainActions);
        for (String action : List.of("cases", "confirm", "dismiss", "infractions", "votes", "vote")) {
            if (!config.isSet("subcommands." + action) && withDefaults.putIfAbsent(action, action) != null) {
                throw new InvalidConfigurationException("Default subcommand conflicts with an existing alias: " + action);
            }
        }
        if (plugin.getConfig().getBoolean("anti-dupe.consumed-token-cleanup.enabled", true)) {
            String cleanupCommand = normalizedLabel(plugin.getConfig().getString(
                "anti-dupe.consumed-token-cleanup.command", "cleanup"));
            if (withDefaults.putIfAbsent(cleanupCommand, "cleanup") != null) {
                throw new InvalidConfigurationException("Consumed-token cleanup command conflicts with another subcommand: " + cleanupCommand);
            }
        }
        mainActions = Map.copyOf(withDefaults);
        creditActions = actions(config, "credits-subcommands", Set.of("balance", "withdraw", "inspect", "lookup", "restore", "add", "set", "take"));
        coinActions = actions(config, "coins-subcommands", Set.of("add", "set", "take"));
        Root main = root(config, "main", "sinnercred");
        Root credits = root(config, "credits", "credits");
        Set<String> names = new HashSet<>();
        for (Root root : List.of(main, credits)) {
            if (root.enabled()) {
                for (String name : root.names()) {
                    if (!names.add(name)) {
                        throw new InvalidConfigurationException("Duplicate root command: " + name);
                    }
                }
            }
        }
        mainLabel = main.names().getFirst();
        creditLabel = credits.names().getFirst();
        mainEnabled = main.enabled();
        if (main.enabled()) {
            registerRoot(main, false);
        }
        if (credits.enabled()) {
            registerRoot(credits, true);
        }
    }

    static Root root(YamlConfiguration config, String path, String original) throws InvalidConfigurationException {
        String label = normalizedLabel(config.getString(path + ".label", original));
        boolean hide = config.getBoolean(path + ".hide-original", false);
        if (hide && label.equals(original)) {
            throw new InvalidConfigurationException(path + ".label must differ from " + original + " when hide-original is true");
        }
        List<String> names = new ArrayList<>();
        names.add(label);
        for (String alias : config.getStringList(path + ".aliases")) {
            String name = normalizedLabel(alias);
            if (!(hide && name.equals(original)) && !names.contains(name)) {
                names.add(name);
            }
        }
        if (!hide && !names.contains(original)) {
            names.add(original);
        }
        return new Root(config.getBoolean(path + ".enabled", true), List.copyOf(names));
    }

    static Map<String, String> actions(YamlConfiguration config, String path, Set<String> valid) throws InvalidConfigurationException {
        ConfigurationSection section = config.getConfigurationSection(path);
        if (section == null) {
            throw new InvalidConfigurationException("Missing section: " + path);
        }
        Map<String, String> result = new HashMap<>();
        for (String action : section.getKeys(false)) {
            if (!valid.contains(action) || !section.isList(action)) {
                throw new InvalidConfigurationException("Invalid action configuration: " + path + "." + action);
            }
            for (String alias : section.getStringList(action)) {
                String name = normalizedLabel(alias);
                if (result.putIfAbsent(name, action) != null) {
                    throw new InvalidConfigurationException("Duplicate subcommand in " + path + ": " + name);
                }
            }
        }
        return Map.copyOf(result);
    }

    private static String normalizedLabel(String input) throws InvalidConfigurationException {
        if (input == null || !input.matches("[A-Za-z0-9_-]+")) {
            throw new InvalidConfigurationException("Invalid command label: " + input);
        }
        return input.toLowerCase(Locale.ROOT);
    }

    private void registerRoot(Root root, boolean credits) {
        CommandMap map = plugin.getServer().getCommandMap();
        Command command = new ConfiguredCommand(root.names().getFirst(), credits);
        command.setAliases(root.names().subList(1, root.names().size()));
        boolean registeredLabel = map.register(plugin.getName(), command);
        registered.add(command);
        if (!registeredLabel) {
            plugin.getLogger().warning("Command /" + root.names().getFirst() + " is already registered; only the namespaced command is available.");
        }
        for (String name : root.names().subList(1, root.names().size())) {
            if (map.getCommand(name) != command) {
                plugin.getLogger().warning("Command alias /" + name + " is already registered and was not claimed.");
            }
        }
    }

    void unregister() {
        CommandMap map = plugin.getServer().getCommandMap();
        for (Command command : registered) {
            Map<String, Command> known = map.getKnownCommands();
            List<String> names = known.entrySet().stream()
                .filter(entry -> entry.getValue() == command)
                .map(Map.Entry::getKey)
                .toList();
            names.forEach(name -> known.remove(name, command));
            command.unregister(map);
        }
        registered.clear();
    }

    String mainLabel() { return mainLabel; }
    String creditLabel() { return creditLabel; }
    String mainAction(String label) { return mainActions.get(label.toLowerCase(Locale.ROOT)); }
    String creditAction(String label) { return creditActions.get(label.toLowerCase(Locale.ROOT)); }
    String coinAction(String label) { return coinActions.get(label.toLowerCase(Locale.ROOT)); }
    String mainAlias(String action) {
        return mainActions.entrySet().stream().filter(entry -> entry.getValue().equals(action))
            .map(Map.Entry::getKey).sorted().findFirst().orElse(null);
    }
    String creditAlias(String action) {
        return creditActions.entrySet().stream().filter(entry -> entry.getValue().equals(action))
            .map(Map.Entry::getKey).sorted().findFirst().orElse(null);
    }

    boolean mainEnabled() {
        return mainEnabled;
    }

    record Root(boolean enabled, List<String> names) {}

    private final class ConfiguredCommand extends Command implements PluginIdentifiableCommand {
        private final SinnerCredPlugin.SinnerCredCommand executor;

        private ConfiguredCommand(String name, boolean credits) {
            super(name);
            setDescription(credits ? "Check and manage credits." : "Manage SinnerCred balances.");
            executor = new SinnerCredPlugin.SinnerCredCommand(plugin, credits);
        }

        @Override
        public boolean execute(CommandSender sender, String label, String[] args) {
            return executor.onCommand(sender, this, label, args);
        }

        @Override
        public Plugin getPlugin() {
            return plugin;
        }
    }
}
