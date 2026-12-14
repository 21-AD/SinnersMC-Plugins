package dev.sinnercred;

import dev.sinnercred.hook.HookManager;
import io.papermc.paper.plugin.configuration.PluginMeta;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PluginStartupTest {
    @TempDir Path directory;

    @Test
    void startsWithoutOptionalPluginsAndRegistersWorkingCommands() throws Exception {
        UUID owner = UUID.randomUUID();
        String token = UUID.randomUUID().toString();
        YamlConfiguration oldBalances = new YamlConfiguration();
        oldBalances.set("credits." + owner, 12.5);
        oldBalances.save(directory.resolve("balances.yml").toFile());
        YamlConfiguration oldTokens = new YamlConfiguration();
        oldTokens.set("records." + token + ".owner", owner.toString());
        oldTokens.set("records." + token + ".owner-name", "Owner");
        oldTokens.set("records." + token + ".amount", 4.0);
        oldTokens.save(directory.resolve("credit-items.yml").toFile());
        SinnerCredPlugin plugin = mock(SinnerCredPlugin.class, CALLS_REAL_METHODS);
        Server server = mock(Server.class);
        PluginManager plugins = mock(PluginManager.class);
        ServicesManager services = mock(ServicesManager.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        CommandMap map = mock(CommandMap.class);
        Map<String, Command> known = new HashMap<>();
        field(plugin, "hookManager", new HookManager());
        field(plugin, "coinBalances", new HashMap<>());
        field(plugin, "creditBalances", new HashMap<>());
        field(plugin, "creditRecords", new HashMap<>());
        field(plugin, "chatColors", new SinnerChatColors(plugin));
        doReturn(directory.toFile()).when(plugin).getDataFolder();
        doReturn(server).when(plugin).getServer();
        doReturn("SinnerCred").when(plugin).getName();
        PluginMeta pluginMeta = mock(PluginMeta.class);
        when(pluginMeta.getVersion()).thenReturn("0.1.0");
        doReturn(pluginMeta).when(plugin).getPluginMeta();
        doReturn(Logger.getAnonymousLogger()).when(plugin).getLogger();
        doReturn(new YamlConfiguration()).when(plugin).getConfig();
        doNothing().when(plugin).saveDefaultConfig();
        doAnswer(invocation -> getClass().getResourceAsStream("/" + invocation.getArgument(0)))
            .when(plugin).getResource(anyString());
        doAnswer(invocation -> {
            String name = invocation.getArgument(0);
            try (var source = getClass().getResourceAsStream("/" + name)) {
                Files.copy(source, directory.resolve(name));
            }
            return null;
        }).when(plugin).saveResource(anyString(), eq(false));
        when(server.getPluginManager()).thenReturn(plugins);
        when(server.getServicesManager()).thenReturn(services);
        when(server.getScheduler()).thenReturn(scheduler);
        when(server.getCommandMap()).thenReturn(map);
        when(map.getKnownCommands()).thenReturn(known);
        when(map.getCommand(anyString())).thenAnswer(invocation -> known.get(invocation.getArgument(0)));
        when(map.register(eq("SinnerCred"), any(Command.class))).thenAnswer(invocation -> {
            Command value = invocation.getArgument(1);
            known.put(value.getName(), value);
            value.getAliases().forEach(alias -> known.put(alias, value));
            value.register(map);
            return true;
        });
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            plugin.onEnable();
            verify(plugins, never()).disablePlugin(plugin);
            verify(scheduler).runTaskTimer(eq(plugin), any(Runnable.class), eq(600L), eq(600L));
            assertEquals(12.5, plugin.getCreditBalance(owner));
            assertEquals(owner, plugin.getCreditRecord(token).ownerId());
            assertTrue(Files.isRegularFile(directory.resolve("ChatMessages.yml")));
            assertTrue(Files.isRegularFile(directory.resolve("Commands.yml")));
            CommandSender console = mock(CommandSender.class);
            when(console.hasPermission("sinnercred.use")).thenReturn(true);
            known.get("sinnercred").execute(console, "sinnercred", new String[] {"balance"});
            ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
            verify(console).sendMessage(sent.capture());
            assertTrue(PlainTextComponentSerializer.plainText().serialize(sent.getValue()).contains("only be used by a player"));
            plugin.onDisable();
            assertTrue(known.isEmpty());
            verify(services).unregisterAll(plugin);
            YamlConfiguration changedDatabase = new YamlConfiguration();
            changedDatabase.set("database.sqlite-file", "other.db");
            doReturn(changedDatabase).when(plugin).getConfig();
            plugin.onEnable();
            verify(plugins).disablePlugin(plugin);
            assertFalse(Files.exists(directory.resolve("other.db")));
        }
        try (TokenDatabase database = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            Map<UUID, Double> coins = new HashMap<>();
            Map<UUID, Double> credits = new HashMap<>();
            Map<String, SinnerCredPlugin.CreditTokenRecord> tokens = new HashMap<>();
            database.load(coins, credits, tokens);
            assertEquals(12.5, credits.get(owner));
            assertEquals(owner, tokens.get(token).ownerId());
        }
    }

    private void field(SinnerCredPlugin plugin, String name, Object value) throws Exception {
        Field field = SinnerCredPlugin.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(plugin, value);
    }
}
