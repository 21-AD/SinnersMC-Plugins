package dev.sinnercred;

import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class BetterGuiHookTest {
    @TempDir Path directory;

    @Test
    void createsAndOpensMenuAndReleasesHook() throws Exception {
        SinnerCredPlugin plugin = mock(SinnerCredPlugin.class);
        CommandRegistry registry = mock(CommandRegistry.class);
        Plugin betterGui = mock(Plugin.class);
        PluginManager plugins = mock(PluginManager.class);
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);
        Player player = mock(Player.class);
        when(plugin.getName()).thenReturn("SinnerCred");
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(registry.mainAlias("gui")).thenReturn("gui");
        when(registry.mainEnabled()).thenReturn(true);
        when(registry.mainLabel()).thenReturn("wallet");
        when(plugins.getPlugin("BetterGUI")).thenReturn(betterGui);
        when(betterGui.isEnabled()).thenReturn(true);
        when(betterGui.getDataFolder()).thenReturn(directory.toFile());
        when(player.getName()).thenReturn("Player");
        YamlConfiguration config = new YamlConfiguration();
        config.set("trim-menu-file-extension", true);
        config.save(directory.resolve("config.yml").toFile());
        BetterGuiHook hook = new BetterGuiHook(plugin, registry);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            bukkit.when(Bukkit::getConsoleSender).thenReturn(console);
            bukkit.when(() -> Bukkit.dispatchCommand(console, "reloadmenu")).thenReturn(true);
            bukkit.when(() -> Bukkit.dispatchCommand(console, "openmenu sinnercred Player")).thenReturn(true);
            hook.onEnable();
            assertTrue(Files.isRegularFile(directory.resolve("menu").resolve("sinnercred.yml")));
            assertTrue(hook.open(player));
            hook.onDisable();
            assertFalse(hook.open(player));
        }
    }
}
