package dev.sinnercred;

import org.bukkit.ChatColor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class CreditLoreTest {
    @Test
    void omitsTokenFromLegacyConfiguredLore() {
        SinnerCredPlugin plugin = mock(SinnerCredPlugin.class, CALLS_REAL_METHODS);
        YamlConfiguration config = new YamlConfiguration();
        String id = UUID.randomUUID().toString();
        config.set("credit-item.lore", List.of("&7Owner: {owner}", "&7Token: {token}", "&7Copied: " + id));
        doReturn(config).when(plugin).getConfig();
        var record = new SinnerCredPlugin.CreditTokenRecord(id, UUID.randomUUID(), "Player",
            1, "", 1, 0, "ACTIVE", "withdraw", "Player", "", "", "", 1);
        assertEquals(List.of(ChatColor.GRAY + "Owner: Player"), plugin.creditLore(record));
    }
}
