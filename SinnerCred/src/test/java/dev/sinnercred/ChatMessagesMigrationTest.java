package dev.sinnercred;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ChatMessagesMigrationTest {
    @TempDir Path directory;

    @Test
    void migratesExistingMessagesOnceAndKeepsPreviousTemplatesOnInvalidReload() throws Exception {
        SinnerCredPlugin plugin = mock(SinnerCredPlugin.class);
        YamlConfiguration old = new YamlConfiguration();
        old.set("messages.prefix", "&7Old: ");
        old.set("messages.payment-sent", "&bSent {amount} to {player}");
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getConfig()).thenReturn(old);
        when(plugin.getResource("ChatMessages.yml")).thenAnswer(
            invocation -> getClass().getResourceAsStream("/ChatMessages.yml"));
        doAnswer(invocation -> {
            try (var source = getClass().getResourceAsStream("/ChatMessages.yml")) {
                Files.copy(source, directory.resolve("ChatMessages.yml"));
            }
            return null;
        }).when(plugin).saveResource(eq("ChatMessages.yml"), eq(false));
        ChatMessages messages = new ChatMessages(plugin);
        messages.reload();
        YamlConfiguration file = YamlConfiguration.loadConfiguration(directory.resolve("ChatMessages.yml").toFile());
        assertEquals("&bSent {amount} to {player}", file.getString("payment-sent"));
        file.set("format", "invalid");
        file.save(directory.resolve("ChatMessages.yml").toFile());
        assertThrows(InvalidConfigurationException.class, messages::reload);
        CommandSender sender = mock(CommandSender.class);
        messages.send(sender, "payment-sent", "amount", "5", "player", "Alex");
        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(sender).sendMessage(sent.capture());
        assertTrue(PlainTextComponentSerializer.plainText().serialize(sent.getValue()).contains("Old: Sent 5 to Alex"));
    }

    @Test
    void addsConfigurableMessagesToExistingMiniMessageFiles() throws Exception {
        Path file = directory.resolve("ChatMessages.yml");
        YamlConfiguration old = new YamlConfiguration();
        old.set("format", "sinnerchat");
        old.set("prefix", "<gray>Custom</gray> ");
        old.set("duplicate-warning", "<red>Custom warning</red>");
        old.save(file.toFile());
        SinnerCredPlugin plugin = mock(SinnerCredPlugin.class);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getResource("ChatMessages.yml")).thenAnswer(
            invocation -> getClass().getResourceAsStream("/ChatMessages.yml"));
        new ChatMessages(plugin).reload();
        YamlConfiguration upgraded = YamlConfiguration.loadConfiguration(file.toFile());
        assertEquals("<red>Custom warning</red>", upgraded.getString("duplicate-warning"));
        assertTrue(upgraded.isSet("case-confirmed"));
        assertTrue(upgraded.isSet("vote-start"));
        String text = PlainTextComponentSerializer.plainText().serialize(
            ChatMessages.format(upgraded.getString("case-confirmed"), "sinnerchat",
                "player", "Alex", "count", "3", "case", "123"));
        assertTrue(text.contains("Alex"));
        assertTrue(text.contains("#3"));
        assertTrue(!text.contains("&e"));
    }
}
