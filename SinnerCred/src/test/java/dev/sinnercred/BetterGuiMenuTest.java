package dev.sinnercred;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;

class BetterGuiMenuTest {
    @Test
    void menuContainsAllActionsAndUsesConfiguredCommandWithoutSlotCollisions() throws Exception {
        YamlConfiguration menu = new YamlConfiguration();
        menu.loadFromString(BetterGuiHook.buildMenu("sinnercred", "wallet", "menu"));
        Set<String> actions = Set.of("balance", "pay", "withdraw", "redeem", "inspect-held", "inspect", "lookup",
            "restore", "addcredits", "setcredits", "takecredits", "addcoins", "setcoins", "takecoins", "reload");
        Set<String> slots = new HashSet<>();
        for (String action : actions) {
            assertEquals("sinnercred:wallet menu " + action, menu.getString(action + ".COMMAND"));
            int x = menu.getInt(action + ".POSITION-X");
            int y = menu.getInt(action + ".POSITION-Y");
            assertTrue(x >= 1 && x <= 9 && y >= 1 && y <= 3);
            assertTrue(slots.add(x + ":" + y), action);
        }
        assertEquals(15, slots.size());
    }

    @Test
    void commandChangesKeepCustomizedMenuContent() {
        String menu = BetterGuiHook.buildMenu("sinnercred", "wallet", "menu").replace("Pay a player", "Send funds");
        String updated = BetterGuiHook.updateMenuCommands(menu, "sinnercred:money gui");
        assertTrue(updated.contains("Send funds"));
        assertTrue(updated.contains("COMMAND: 'sinnercred:money gui pay'"));
        assertNull(BetterGuiHook.updateMenuCommands("custom menu", "sinnercred:money gui"));
    }
}
