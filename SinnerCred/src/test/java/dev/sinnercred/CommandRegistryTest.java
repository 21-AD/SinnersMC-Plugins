package dev.sinnercred;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class CommandRegistryTest {
    @TempDir Path directory;

    @Test
    void renamedRootCanHideOriginalAndPreservesOtherAliases() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.set("main.label", "Wallet");
        config.set("main.aliases", List.of("sinnercred", "cash"));
        config.set("main.hide-original", true);
        assertEquals(List.of("wallet", "cash"), CommandRegistry.root(config, "main", "sinnercred").names());
        config.set("main.hide-original", false);
        assertEquals(List.of("wallet", "sinnercred", "cash"), CommandRegistry.root(config, "main", "sinnercred").names());
    }

    @Test
    void renamedActionsRejectCollisions() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.set("sub.balance", List.of("wallet"));
        config.set("sub.pay", List.of("send"));
        assertEquals("balance", CommandRegistry.actions(config, "sub", Set.of("balance", "pay")).get("wallet"));
        config.set("sub.pay", List.of("WALLET"));
        assertThrows(InvalidConfigurationException.class, () -> CommandRegistry.actions(config, "sub", Set.of("balance", "pay")));
        config.set("main.label", "sinnercred");
        config.set("main.hide-original", true);
        assertThrows(InvalidConfigurationException.class, () -> CommandRegistry.root(config, "main", "sinnercred"));
    }

    @Test
    void registersRenamedCommandsAndRemovesOnlyOwnMappings() throws Exception {
        Path file = directory.resolve("Commands.yml");
        try (var source = getClass().getResourceAsStream("/Commands.yml")) {
            Files.copy(source, file);
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file.toFile());
        config.set("main.label", "wallet");
        config.set("main.hide-original", true);
        config.set("main.aliases", List.of("cash", "sinnercred"));
        config.set("subcommands.balance", List.of("funds"));
        for (String action : List.of("cases", "confirm", "dismiss", "infractions", "votes", "vote")) {
            config.set("subcommands." + action, null);
        }
        config.save(file.toFile());
        SinnerCredPlugin plugin = mock(SinnerCredPlugin.class);
        YamlConfiguration pluginConfig = new YamlConfiguration();
        pluginConfig.set("anti-dupe.consumed-token-cleanup.enabled", true);
        pluginConfig.set("anti-dupe.consumed-token-cleanup.command", "purge-token");
        Server server = mock(Server.class);
        CommandMap map = mock(CommandMap.class);
        Map<String, Command> known = new HashMap<>() {
            @Override
            public Set<Map.Entry<String, Command>> entrySet() {
                return Collections.unmodifiableSet(super.entrySet());
            }
        };
        Command other = mock(Command.class);
        known.put("unrelated", other);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getConfig()).thenReturn(pluginConfig);
        when(plugin.getName()).thenReturn("SinnerCred");
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(server.getCommandMap()).thenReturn(map);
        when(map.getKnownCommands()).thenReturn(known);
        when(map.getCommand(anyString())).thenAnswer(invocation -> known.get(invocation.getArgument(0)));
        when(map.register(eq("SinnerCred"), any(Command.class))).thenAnswer(invocation -> {
            Command value = invocation.getArgument(1);
            known.put(value.getName(), value);
            known.put("sinnercred:" + value.getName(), value);
            value.getAliases().forEach(alias -> known.put(alias, value));
            value.register(map);
            return true;
        });
        CommandRegistry registry = new CommandRegistry(plugin);
        registry.register();
        assertFalse(known.containsKey("sinnercred"));
        assertSame(known.get("wallet"), known.get("cash"));
        assertEquals("balance", registry.mainAction("funds"));
        assertEquals("cleanup", registry.mainAction("purge-token"));
        assertEquals("vote", registry.mainAction("vote"));
        assertNull(registry.mainAction("balance"));
        registry.unregister();
        assertEquals(Map.of("unrelated", other), known);
    }
}
