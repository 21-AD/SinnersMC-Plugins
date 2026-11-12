package dev.sinnercred;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;

import static org.mockito.Mockito.*;

class BetterGuiActionTest {
    private SinnerCredPlugin plugin;
    private CommandRegistry commands;
    private ChatMessages messages;
    private Player player;
    private BetterGuiHook hook;
    private PluginManager plugins;

    @BeforeEach
    void setUp() throws Exception {
        plugin = mock(SinnerCredPlugin.class);
        commands = mock(CommandRegistry.class);
        messages = mock(ChatMessages.class);
        player = mock(Player.class);
        plugins = mock(PluginManager.class);
        when(plugin.messages()).thenReturn(messages);
        when(plugin.getName()).thenReturn("SinnerCred");
        when(commands.mainEnabled()).thenReturn(true);
        when(commands.mainLabel()).thenReturn("wallet");
        when(commands.mainAlias("balance")).thenReturn("funds");
        when(plugins.isPluginEnabled("BetterGUI")).thenReturn(true);
        hook = new BetterGuiHook(plugin, commands);
        Field ready = BetterGuiHook.class.getDeclaredField("ready");
        ready.setAccessible(true);
        ready.setBoolean(hook, true);
    }

    @Test
    void dispatchesThroughConfiguredCommand() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            bukkit.when(() -> Bukkit.dispatchCommand(player, "sinnercred:wallet funds")).thenReturn(true);
            hook.action(player, "balance");
            bukkit.verify(() -> Bukkit.dispatchCommand(player, "sinnercred:wallet funds"));
        }
    }

    @Test
    void adminButtonsDoNotBypassPermissions() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            hook.action(player, "addcoins");
            verify(messages).send(player, "no-permission");
            bukkit.verify(() -> Bukkit.dispatchCommand(any(), anyString()), never());
        }
    }
}
