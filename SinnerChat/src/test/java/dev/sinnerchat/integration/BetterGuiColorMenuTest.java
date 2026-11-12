package dev.sinnerchat.integration;

import dev.sinnerchat.SinnerChatPlugin;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.*;

class BetterGuiColorMenuTest {
    @Test
    void allowsChoosingEitherCurrencyAndKeepsLegacyButton() throws Exception {
        SinnerChatPlugin plugin = mock(SinnerChatPlugin.class);
        YamlConfiguration config = new YamlConfiguration();
        config.set("chat-colors.aqua.hex", "#55FFFF");
        config.set("chat-colors.aqua.cost-credits", 25);
        config.set("chat-colors.aqua.cost-coins", 50);
        config.set("chat-colors.gold.cost-credits", 10);
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(plugin.formatCredits(anyDouble())).thenAnswer(invocation -> Double.toString(invocation.getArgument(0)));
        BetterGuiHook hook = new BetterGuiHook();
        Field field = BetterGuiHook.class.getDeclaredField("plugin");
        field.setAccessible(true);
        field.set(hook, plugin);
        YamlConfiguration menu = new YamlConfiguration();
        menu.loadFromString(hook.buildMenu());
        assertEquals("chatcolor buy aqua credits", menu.getString("buy-aqua.COMMAND.LEFT"));
        assertEquals("chatcolor buy aqua coins", menu.getString("buy-aqua.COMMAND.RIGHT"));
        assertEquals("chatcolor buy gold", menu.getString("buy-gold.COMMAND"));
    }
}
