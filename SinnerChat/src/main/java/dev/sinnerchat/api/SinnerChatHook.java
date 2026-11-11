package dev.sinnerchat.api;

import dev.sinnerchat.SinnerChatPlugin;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

public interface SinnerChatHook {
    String name();

    default void onEnable(SinnerChatPlugin plugin) {
    }

    default String resolvePlaceholders(Player player, String text) {
        return text;
    }

    default Component decorate(Player player, Component message) {
        return message;
    }

    default void onDisable() {
    }
}