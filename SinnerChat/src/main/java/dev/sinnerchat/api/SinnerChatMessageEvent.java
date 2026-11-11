package dev.sinnerchat.api;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.Objects;

public final class SinnerChatMessageEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player sender;
    private final String rawMessage;
    private Component message;
    private boolean cancelled;

    public SinnerChatMessageEvent(Player sender, String rawMessage, Component message) {
        this.sender = Objects.requireNonNull(sender, "sender");
        this.rawMessage = Objects.requireNonNull(rawMessage, "rawMessage");
        this.message = Objects.requireNonNull(message, "message");
    }

    public Player getSender() {
        return sender;
    }

    public String getRawMessage() {
        return rawMessage;
    }

    public Component getMessage() {
        return message;
    }

    public void setMessage(Component message) {
        this.message = Objects.requireNonNull(message, "message");
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}