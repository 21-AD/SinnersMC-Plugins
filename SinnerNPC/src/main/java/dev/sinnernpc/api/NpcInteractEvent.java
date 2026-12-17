package dev.sinnernpc.api;

import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.EquipmentSlot;

public final class NpcInteractEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final UUID npcId;
    private final String npcName;
    private final Player player;
    private final EquipmentSlot hand;
    private boolean cancelled;

    public NpcInteractEvent(UUID npcId, String npcName, Player player, EquipmentSlot hand) {
        this.npcId = npcId;
        this.npcName = npcName;
        this.player = player;
        this.hand = hand;
    }

    public UUID getNpcId() {
        return npcId;
    }

    public String getNpcName() {
        return npcName;
    }

    public Player getPlayer() {
        return player;
    }

    public EquipmentSlot getHand() {
        return hand;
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
