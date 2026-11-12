package dev.sinnercred;

import dev.sinnercred.hook.Hook;
import org.bukkit.plugin.Plugin;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class SinnerChatColors implements Hook {
    private static final Pattern TAG = Pattern.compile("(?<!\\\\)<sinnercolor:([a-z0-9_-]{1,32})>|(?<!\\\\)</sinnercolor>", Pattern.CASE_INSENSITIVE);
    private final SinnerCredPlugin plugin;
    private final Set<String> warned = new HashSet<>();

    SinnerChatColors(SinnerCredPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "sinnerchat-colors";
    }

    @Override
    public void onDisable() {
        warned.clear();
    }

    String expand(String template) {
        return expand(template, this::lookup);
    }

    private List<String> lookup(String id) {
        Plugin chat = plugin.getServer().getPluginManager().getPlugin("SinnerChat");
        if (chat == null || !chat.isEnabled() || !id.matches("[a-z0-9_-]{1,32}")) {
            warn(id);
            return List.of();
        }
        String path = "chat-colors." + id;
        if (!chat.getConfig().isConfigurationSection(path)) {
            warn(id);
            return List.of();
        }
        List<String> gradient = chat.getConfig().getStringList(path + ".gradient");
        if (gradient.size() >= 2 && gradient.stream().allMatch(SinnerChatColors::validHex)) {
            return gradient;
        }
        if (!gradient.isEmpty()) {
            warn(id);
            return List.of();
        }
        String hex = chat.getConfig().getString(path + ".hex");
        if (!validHex(hex)) {
            warn(id);
            return List.of();
        }
        return List.of(hex);
    }

    private void warn(String id) {
        if (warned.add(id)) {
            plugin.getLogger().warning("SinnerChat color '" + id + "' is unavailable or invalid.");
        }
    }

    private static boolean validHex(String value) {
        return value != null && value.matches("#[0-9a-fA-F]{6}");
    }

    static String expand(String template, Function<String, List<String>> colors) {
        Matcher matcher = TAG.matcher(template);
        StringBuffer result = new StringBuffer();
        Deque<String> closing = new ArrayDeque<>();
        while (matcher.find()) {
            String replacement = matcher.group();
            if (matcher.group(1) != null) {
                List<String> values = colors.apply(matcher.group(1).toLowerCase(java.util.Locale.ROOT));
                if (values.size() == 1) {
                    replacement = "<color:" + values.getFirst() + ">";
                    closing.push("</color>");
                } else if (values.size() >= 2) {
                    replacement = "<gradient:" + String.join(":", values) + ">";
                    closing.push("</gradient>");
                } else {
                    closing.push("</sinnercolor>");
                }
            } else if (!closing.isEmpty()) {
                replacement = closing.pop();
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }
}
