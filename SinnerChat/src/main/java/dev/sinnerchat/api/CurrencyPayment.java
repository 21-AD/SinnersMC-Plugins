package dev.sinnerchat.api;

import org.bukkit.entity.Player;

public interface CurrencyPayment {
    Result withdraw(Player player, double amount);
    Result deposit(Player player, double amount);

    record Result(boolean success, String error) {}
}
