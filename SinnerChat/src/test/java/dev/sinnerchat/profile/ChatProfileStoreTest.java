package dev.sinnerchat.profile;

import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class ChatProfileStoreTest {
    @TempDir Path directory;

    @Test
    void purchasedColorSurvivesReload() {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        UUID player = UUID.randomUUID();
        ChatProfileStore store = new ChatProfileStore(plugin);
        assertTrue(store.unlockChatColor(player, "aqua"));
        ChatProfileStore reloaded = new ChatProfileStore(plugin);
        reloaded.load();
        assertTrue(reloaded.get(player).unlockedChatColors().contains("aqua"));
    }

    @Test
    void failedSaveDoesNotKeepUnlockInMemory() throws Exception {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        Files.createDirectory(directory.resolve("profiles.yml"));
        UUID player = UUID.randomUUID();
        ChatProfileStore store = new ChatProfileStore(plugin);
        assertFalse(store.unlockChatColor(player, "aqua"));
        assertFalse(store.get(player).unlockedChatColors().contains("aqua"));
    }

    @Test
    void loadsPreviouslySavedYamlSets() throws Exception {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        UUID player = UUID.randomUUID();
        YamlConfiguration legacy = new YamlConfiguration();
        legacy.set("profiles." + player + ".unlocked-chat-colors", new HashSet<>(Set.of("aqua")));
        legacy.set("profiles." + player + ".prefix", "founder");
        legacy.save(directory.resolve("profiles.yml").toFile());
        ChatProfileStore store = new ChatProfileStore(plugin);
        store.load();
        assertTrue(store.get(player).unlockedChatColors().contains("aqua"));
        assertEquals("founder", store.get(player).prefix());
        assertTrue(store.save());
        ChatProfileStore reloaded = new ChatProfileStore(plugin);
        reloaded.load();
        assertTrue(reloaded.get(player).unlockedChatColors().contains("aqua"));
        assertEquals("founder", reloaded.get(player).prefix());
    }

    @Test
    void malformedProfilesAreNotOverwritten() throws Exception {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        Path file = directory.resolve("profiles.yml");
        String invalid = "profiles: [unterminated";
        Files.writeString(file, invalid);
        ChatProfileStore store = new ChatProfileStore(plugin);
        store.load();
        assertFalse(store.unlockChatColor(UUID.randomUUID(), "aqua"));
        assertFalse(store.save());
        assertEquals(invalid, Files.readString(file));
    }
}
