package dev.sinnerchat.api;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

public interface ChatTransport {
    String name();

    void broadcast(Player sender, Component message);
}