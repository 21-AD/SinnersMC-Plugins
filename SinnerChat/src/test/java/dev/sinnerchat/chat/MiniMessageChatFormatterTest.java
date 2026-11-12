package dev.sinnerchat.chat;

import dev.sinnerchat.SinnerChatPlugin;
import dev.sinnerchat.animation.AnimatedGlyphService;
import dev.sinnerchat.api.ChatHookManager;
import dev.sinnerchat.profile.ChatProfileStore;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MiniMessageChatFormatterTest {
    @Test
    void spatialUsageAppliesTheNamedSpatialMarker() {
        SinnerChatPlugin plugin = mock(SinnerChatPlugin.class);
        ChatHookManager hooks = mock(ChatHookManager.class);
        ChatProfileStore profiles = mock(ChatProfileStore.class);
        AnimatedGlyphService glyphs = mock(AnimatedGlyphService.class);
        Player player = mock(Player.class);
        UUID playerId = UUID.randomUUID();
        TextColor marker = TextColor.color(0x0002FE);
        YamlConfiguration config = new YamlConfiguration();
        config.set("chat.format", "<message>");
        config.set("chat.default-color", "sparkle");
        config.set("chat-colors.sparkle.gif", "stars");
        config.set("chat-colors.sparkle.Usage", "gif");
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.hooks()).thenReturn(hooks);
        when(plugin.profiles()).thenReturn(profiles);
        when(plugin.animatedGlyphs()).thenReturn(glyphs);
        when(player.getUniqueId()).thenReturn(playerId);
        when(player.getName()).thenReturn("Player");
        when(profiles.get(playerId)).thenReturn(new ChatProfileStore.ChatProfile("", "", "", Set.of()));
        when(hooks.resolvePlaceholders(eq(player), anyString())).thenAnswer(invocation -> invocation.getArgument(1));
        when(glyphs.spatialChatColor("sparkle")).thenReturn(marker);
        when(glyphs.tagResolver()).thenReturn(TagResolver.builder().build());

        Component formatted = new MiniMessageChatFormatter(plugin).format(player, "Moving text", true);
        verify(glyphs).spatialChatColor("sparkle");
        assertTrue(hasColor(formatted, marker));
        assertTrue(hasShadow(formatted, ShadowColor.none()));
    }

    @Test
    void configuredGifColorIsAppliedToThePlayerMessage() {
        SinnerChatPlugin plugin = mock(SinnerChatPlugin.class);
        ChatHookManager hooks = mock(ChatHookManager.class);
        ChatProfileStore profiles = mock(ChatProfileStore.class);
        AnimatedGlyphService glyphs = mock(AnimatedGlyphService.class);
        Player player = mock(Player.class);
        UUID playerId = UUID.randomUUID();
        TextColor marker = TextColor.color(0x0001FE);
        YamlConfiguration config = new YamlConfiguration();
        config.set("chat.format", "<message>");
        config.set("chat.default-color", "ember");
        config.set("chat-colors.ember.gif", "flame");

        when(plugin.getConfig()).thenReturn(config);
        when(plugin.hooks()).thenReturn(hooks);
        when(plugin.profiles()).thenReturn(profiles);
        when(plugin.animatedGlyphs()).thenReturn(glyphs);
        when(player.getUniqueId()).thenReturn(playerId);
        when(player.getName()).thenReturn("Player");
        when(profiles.get(playerId)).thenReturn(new ChatProfileStore.ChatProfile("", "", "", Set.of()));
        when(hooks.resolvePlaceholders(eq(player), anyString())).thenAnswer(invocation -> invocation.getArgument(1));
        when(glyphs.chatColor("flame")).thenReturn(marker);
        when(glyphs.tagResolver()).thenReturn(TagResolver.builder().build());

        Component formatted = new MiniMessageChatFormatter(plugin).format(player, "Moving text", true);

        verify(glyphs).chatColor("flame");
        assertTrue(hasColor(formatted, marker));
        assertTrue(hasShadow(formatted, ShadowColor.shadowColor(0xFF000000)));
    }

    private boolean hasColor(Component component, TextColor expected) {
        if (expected.equals(component.style().color())) {
            return true;
        }
        return component.children().stream().anyMatch(child -> hasColor(child, expected));
    }

    private boolean hasShadow(Component component, ShadowColor expected) {
        if (expected.equals(component.style().shadowColor())) {
            return true;
        }
        return component.children().stream().anyMatch(child -> hasShadow(child, expected));
    }
}
