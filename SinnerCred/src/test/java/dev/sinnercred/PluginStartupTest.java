package dev.sinnercred;

import dev.sinnercred.hook.HookManager;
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
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PluginStartupTest {
    @TempDir Path directory;

    @Test
    void startsWithoutOptionalPluginsAndRegistersWorkingCommands() throws Exception {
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
        }
    }

    private void field(SinnerCredPlugin plugin, String name, Object value) throws Exception {
        Field field = SinnerCredPlugin.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(plugin, value);
    }
}
