package dev.sinnerchat.api;

import dev.sinnerchat.SinnerChatPlugin;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

public final class ChatHookManager {
    private final SinnerChatPlugin plugin;
    private final List<SinnerChatHook> hooks = new ArrayList<>();

    public ChatHookManager(SinnerChatPlugin plugin) {
        this.plugin = plugin;
    }

    public void register(SinnerChatHook hook) {
        if (hooks.stream().anyMatch(existing -> existing.name().equalsIgnoreCase(hook.name()))) {
            plugin.getLogger().warning("Ignoring duplicate chat hook: " + hook.name());
            return;
        }
        hook.onEnable(plugin);
        hooks.add(hook);
        plugin.getLogger().info("Enabled chat hook: " + hook.name());
    }

    public String resolvePlaceholders(Player player, String text) {
        String resolved = text;
        for (SinnerChatHook hook : hooks) {
            resolved = hook.resolvePlaceholders(player, resolved);
        }
        return resolved;
    }

    public Component decorate(Player player, Component message) {
        Component decorated = message;
        for (SinnerChatHook hook : hooks) {
            decorated = hook.decorate(player, decorated);
        }
        return decorated;
    }

    public void unregisterAll() {
        for (int index = hooks.size() - 1; index >= 0; index--) {
            hooks.get(index).onDisable();
        }
        hooks.clear();
    }
}