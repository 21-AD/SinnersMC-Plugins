package dev.sinnerchat.chat;

import dev.sinnerchat.SinnerChatPlugin;
import dev.sinnerchat.profile.ChatProfileStore;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;

import java.util.List;

public final class MiniMessageChatFormatter {
    private final SinnerChatPlugin plugin;
    private final MiniMessage miniMessage = MiniMessage.builder()
        .tags(TagResolver.builder()
            .resolver(StandardTags.color())
            .resolver(StandardTags.decorations())
            .resolver(StandardTags.gradient())
            .resolver(StandardTags.rainbow())
            .resolver(StandardTags.reset())
            .resolver(StandardTags.newline())
            .build())
        .build();

    public MiniMessageChatFormatter(SinnerChatPlugin plugin) {
        this.plugin = plugin;
    }

    public Component format(Player player, String rawMessage, boolean allowFormatting) {
        Component playerName = Component.text(player.getName());
        Component message = allowFormatting
            ? miniMessage.deserialize(rawMessage, plugin.animatedGlyphs().tagResolver())
            : Component.text(rawMessage);

        String template = plugin.hooks().resolvePlaceholders(player, plugin.getConfig().getString(
            "chat.format",
            "<prefix><gray><player></gray><dark_gray>: <reset><message><suffix>"
        ));
        template = LegacyColorCodes.toMiniMessage(template);
        ChatProfileStore.ChatProfile profile = plugin.profiles().get(player.getUniqueId());
        String colorId = profile.chatColor().isBlank()
            ? plugin.getConfig().getString("chat.default-color", "white")
            : profile.chatColor();
        String gifName = plugin.getConfig().getString("chat-colors." + colorId + ".gif", "");
        String usage = plugin.getConfig().getString("chat-colors." + colorId + ".Usage", "color");
        TextColor animatedColor = usage.equalsIgnoreCase("gif")
            ? plugin.animatedGlyphs().spatialChatColor(colorId)
            : plugin.animatedGlyphs().chatColor(gifName);
        List<String> gradientStops = plugin.getConfig().getStringList("chat-colors." + colorId + ".gradient")
            .stream()
            .map(LegacyColorCodes::gradientStop)
            .toList();
        if (animatedColor != null) {
            message = message.color(animatedColor).shadowColor(usage.equalsIgnoreCase("gif")
                ? ShadowColor.none() : ShadowColor.shadowColor(0xFF000000));
        } else if (gradientStops.size() >= 2) {
            String gradientTemplate = "<gradient:" + String.join(":", gradientStops) + "><message></gradient>";
            TagResolver gradientMessage = TagResolver.resolver("message", Tag.inserting(message));
            message = miniMessage.deserialize(gradientTemplate,
                TagResolver.resolver(gradientMessage, plugin.animatedGlyphs().tagResolver()));
        } else {
            String hexColor = plugin.getConfig().getString("chat-colors." + colorId + ".hex", "#FFFFFF");
            TextColor baseColor = LegacyColorCodes.color(hexColor);
            if (baseColor != null) {
                message = message.color(baseColor);
            }
        }
        String defaultPrefix = profile.prefix().isEmpty()
            ? plugin.getConfig().getString("chat.default-prefix", "")
            : profile.prefix();
        String defaultSuffix = profile.suffix().isEmpty()
            ? plugin.getConfig().getString("chat.default-suffix", "")
            : profile.suffix();
        defaultPrefix = plugin.hooks().resolvePlaceholders(player, defaultPrefix);
        defaultSuffix = plugin.hooks().resolvePlaceholders(player, defaultSuffix);

        TagResolver gifTags = plugin.animatedGlyphs().tagResolver();
        TagResolver placeholders = TagResolver.builder()
            .resolver(TagResolver.resolver("prefix", Tag.inserting(miniMessage.deserialize(defaultPrefix, gifTags))))
            .resolver(TagResolver.resolver("suffix", Tag.inserting(miniMessage.deserialize(defaultSuffix, gifTags))))
            .resolver(TagResolver.resolver("player", Tag.inserting(playerName)))
            .resolver(TagResolver.resolver("message", Tag.inserting(message)))
            .build();
        return miniMessage.deserialize(template, TagResolver.resolver(placeholders, gifTags));
    }

    public Component deserialize(String miniMessageText) {
        return miniMessage.deserialize(LegacyColorCodes.toMiniMessage(miniMessageText), plugin.animatedGlyphs().tagResolver());
    }

    public String plainText(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }
}