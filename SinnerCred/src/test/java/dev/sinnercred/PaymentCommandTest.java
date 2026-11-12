package dev.sinnercred;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import net.milkbowl.vault.economy.EconomyResponse;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class PaymentCommandTest {
    @TempDir Path directory;
    private SinnerCredPlugin plugin;
    private Player payer;
    private Player target;
    private UUID payerId;
    private UUID targetId;
    private Command command;

    @BeforeEach
    void setUp() throws Exception {
        plugin = mock(SinnerCredPlugin.class, CALLS_REAL_METHODS);
        payer = mock(Player.class);
        target = mock(Player.class);
        command = mock(Command.class);
        payerId = UUID.randomUUID();
        targetId = UUID.randomUUID();
        Map<UUID, Double> coins = new HashMap<>(Map.of(payerId, 20.0, targetId, 1.0));
        Map<UUID, Double> credits = new HashMap<>(Map.of(payerId, 8.0, targetId, 2.0));
        field("coinBalances", coins);
        field("creditBalances", credits);
        field("balanceFile", directory.resolve("balances.yml").toFile());
        field("messages", mock(ChatMessages.class));
        CommandRegistry registry = mock(CommandRegistry.class);
        when(registry.mainAction("pay")).thenReturn("pay");
        field("commands", registry);
        YamlConfiguration config = new YamlConfiguration();
        config.set("currency.decimals", 2);
        doReturn(config).when(plugin).getConfig();
        doReturn(Logger.getAnonymousLogger()).when(plugin).getLogger();
        when(payer.hasPermission("sinnercred.use")).thenReturn(true);
        when(payer.getUniqueId()).thenReturn(payerId);
        when(payer.getName()).thenReturn("Payer");
        when(target.getUniqueId()).thenReturn(targetId);
        when(target.getName()).thenReturn("Target");
    }

    @Test
    void paysOnlyChosenCurrencyAndPersistsBothAccounts() {
        pay("coins", "3.25");
        assertEquals(16.75, plugin.getCoinBalance(payerId));
        assertEquals(4.25, plugin.getCoinBalance(targetId));
        assertEquals(8, plugin.getCreditBalance(payerId));
        YamlConfiguration saved = YamlConfiguration.loadConfiguration(directory.resolve("balances.yml").toFile());
        assertEquals(16.75, saved.getDouble("coins." + payerId));
        assertEquals(4.25, saved.getDouble("coins." + targetId));
        assertEquals(8, saved.getDouble("credits." + payerId));
    }

    @Test
    void invalidInsufficientAndFailedWritesDoNotMoveMoney() throws Exception {
        pay("credits", "0.001");
        pay("credits", "9");
        assertEquals(8, plugin.getCreditBalance(payerId));
        Files.createDirectory(directory.resolve("balances.yml"));
        pay("credits", "2");
        assertEquals(8, plugin.getCreditBalance(payerId));
        assertEquals(2, plugin.getCreditBalance(targetId));
    }

    @Test
    void vaultCurrenciesAreIndependentAndRefundsPersist() {
        var coinProvider = new SinnerCredPlugin.VaultEconomyHook(plugin, true);
        var creditProvider = new SinnerCredPlugin.VaultEconomyHook(plugin);
        assertTrue(coinProvider.withdrawPlayer(payer, 3).transactionSuccess());
        assertEquals(17, plugin.getCoinBalance(payerId));
        assertEquals(8, creditProvider.getBalance(payer));
        assertTrue(coinProvider.depositPlayer(payer, 3).transactionSuccess());
        assertTrue(creditProvider.depositPlayer(payer, 0).transactionSuccess());
        assertEquals(20, plugin.getCoinBalance(payerId));
        EconomyResponse rejected = creditProvider.withdrawPlayer(payer, 9);
        assertFalse(rejected.transactionSuccess());
        assertEquals(8, plugin.getCreditBalance(payerId));
        YamlConfiguration saved = YamlConfiguration.loadConfiguration(directory.resolve("balances.yml").toFile());
        assertEquals(20, saved.getDouble("coins." + payerId));
        assertEquals(8, saved.getDouble("credits." + payerId));
    }

    private void pay(String currency, String amount) {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayerExact("Target")).thenReturn(target);
            new SinnerCredPlugin.SinnerCredCommand(plugin, false)
                .onCommand(payer, command, "sinnercred", new String[] {"pay", currency, "Target", amount});
        }
    }

    private void field(String name, Object value) throws Exception {
        Field field = SinnerCredPlugin.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(plugin, value);
    }
}
