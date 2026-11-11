package dev.sinnercred.event;

import org.bukkit.OfflinePlayer;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

public final class CreditPurchaseEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final OfflinePlayer player;
    private final double amount;

    public CreditPurchaseEvent(OfflinePlayer player, double amount) {
        this.player = player;
        this.amount = amount;
    }

    public OfflinePlayer getPlayer() {
        return player;
    }

    public double getAmount() {
        return amount;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
