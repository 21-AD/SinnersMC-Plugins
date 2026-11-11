package dev.sinnerchat.api;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

public final class LocalChatTransport implements ChatTransport {
    @Override
    public String name() {
        return "local";
    }

    @Override
    public void broadcast(Player sender, Component message) {
        for (Player recipient : Bukkit.getOnlinePlayers()) {
            recipient.sendMessage(message);
        }
        Bukkit.getConsoleSender().sendMessage(message);
    }
}