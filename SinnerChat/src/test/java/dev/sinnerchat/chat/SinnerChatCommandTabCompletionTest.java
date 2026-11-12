package dev.sinnerchat.chat;

import dev.sinnerchat.SinnerChatPlugin;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SinnerChatCommandTabCompletionTest {
    @Test
    void completesConfiguredColorNamesAndCurrencyOptions() {
        SinnerChatPlugin plugin = mock(SinnerChatPlugin.class);
        YamlConfiguration config = new YamlConfiguration();
        config.set("chat-colors.aqua.display-name", "Aqua");
        config.set("chat-colors.amber.display-name", "Amber");
        when(plugin.getConfig()).thenReturn(config);
        CommandSender sender = mock(CommandSender.class);
        Command command = mock(Command.class);
        when(command.getName()).thenReturn("chatcolor");

        SinnerChatCommand completer = new SinnerChatCommand(plugin);

        assertEquals(List.of("aqua", "amber"),
            completer.onTabComplete(sender, command, "chatcolor", new String[] {"buy", "a"}));
        assertEquals(List.of("credits", "coins"),
            completer.onTabComplete(sender, command, "chatcolor", new String[] {"buy", "aqua", ""}));
    }

    @Test
    void completesGifActionsOnlyForAdmins() {
        SinnerChatPlugin plugin = mock(SinnerChatPlugin.class);
        CommandSender sender = mock(CommandSender.class);
        Command command = mock(Command.class);
        when(sender.hasPermission("sinnerchat.admin")).thenReturn(true);
        when(command.getName()).thenReturn("sinnerchat");

        List<String> options = new SinnerChatCommand(plugin)
            .onTabComplete(sender, command, "sinnerchat", new String[] {"gif", "g"});

        assertEquals(List.of("generate"), options);
    }
}
