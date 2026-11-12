package dev.sinnerchat.integration;

import dev.sinnerchat.SinnerChatPlugin;
import dev.sinnerchat.api.CurrencyPayment;
import dev.sinnerchat.api.SinnerChatHook;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

public final class VaultCurrencyHook implements SinnerChatHook {
    private final SinnerChatPlugin plugin;

    public VaultCurrencyHook(SinnerChatPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "vault-currencies";
    }

    public CurrencyPayment find(boolean coins) {
        String path = coins ? "integrations.coins-economy" : "integrations.credits-economy";
        String fallback = coins ? "SinnerCred-Coins" : "SinnerCred";
        String expected = plugin.getConfig().getString(path, fallback);
        if (expected == null) {
            return null;
        }
        for (RegisteredServiceProvider<Economy> registration : plugin.getServer().getServicesManager().getRegistrations(Economy.class)) {
            Economy economy = registration.getProvider();
            if (registration.getPlugin().getName().equalsIgnoreCase("SinnerCred")
                && economy.getName().equalsIgnoreCase(expected) && economy.isEnabled()) {
                return new CurrencyPayment() {
                    @Override
                    public Result withdraw(Player player, double amount) {
                        return result(economy.withdrawPlayer(player, amount));
                    }

                    @Override
                    public Result deposit(Player player, double amount) {
                        return result(economy.depositPlayer(player, amount));
                    }
                };
            }
        }
        return null;
    }

    private static CurrencyPayment.Result result(EconomyResponse response) {
        return new CurrencyPayment.Result(response.transactionSuccess(), response.errorMessage);
    }
}
