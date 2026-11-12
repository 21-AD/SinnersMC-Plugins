package dev.sinnerchat.integration;

import dev.sinnerchat.SinnerChatPlugin;
import dev.sinnerchat.api.CurrencyPayment;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Server;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class VaultCurrencyHookTest {
    @Test
    void findsEachProviderIndependentlyAndNeverUsesAnotherPlugin() {
        SinnerChatPlugin plugin = mock(SinnerChatPlugin.class);
        Server server = mock(Server.class);
        ServicesManager services = mock(ServicesManager.class);
        Plugin owner = mock(Plugin.class);
        Plugin other = mock(Plugin.class);
        Economy coins = mock(Economy.class);
        Economy impersonator = mock(Economy.class);
        Player player = mock(Player.class);
        when(plugin.getConfig()).thenReturn(new YamlConfiguration());
        when(plugin.getServer()).thenReturn(server);
        when(server.getServicesManager()).thenReturn(services);
        when(owner.getName()).thenReturn("SinnerCred");
        when(other.getName()).thenReturn("OtherPlugin");
        when(coins.getName()).thenReturn("SinnerCred-Coins");
        when(coins.isEnabled()).thenReturn(true);
        when(impersonator.getName()).thenReturn("SinnerCred");
        when(services.getRegistrations(Economy.class)).thenReturn(List.of(
            new RegisteredServiceProvider<>(Economy.class, impersonator, ServicePriority.Highest, other),
            new RegisteredServiceProvider<>(Economy.class, coins, ServicePriority.Low, owner)
        ));
        when(coins.withdrawPlayer(player, 5)).thenReturn(
            new EconomyResponse(5, 0, EconomyResponse.ResponseType.SUCCESS, ""));
        VaultCurrencyHook hook = new VaultCurrencyHook(plugin);
        assertNull(hook.find(false));
        CurrencyPayment payment = hook.find(true);
        assertTrue(payment.withdraw(player, 5).success());
        verify(coins).withdrawPlayer(player, 5);
        verify(impersonator, never()).withdrawPlayer(any(Player.class), anyDouble());
        when(coins.isEnabled()).thenReturn(false);
        assertNull(hook.find(true));
    }
}
