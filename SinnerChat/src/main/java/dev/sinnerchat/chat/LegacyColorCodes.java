package dev.sinnerchat.chat;

import net.kyori.adventure.text.format.TextColor;

import java.util.Locale;
import java.util.Map;

public final class LegacyColorCodes {
    private static final Map<Character, String> TAGS = Map.ofEntries(
        Map.entry('0', "black"),
        Map.entry('1', "dark_blue"),
        Map.entry('2', "dark_green"),
        Map.entry('3', "dark_aqua"),
        Map.entry('4', "dark_red"),
        Map.entry('5', "dark_purple"),
        Map.entry('6', "gold"),
        Map.entry('7', "gray"),
        Map.entry('8', "dark_gray"),
        Map.entry('9', "blue"),
        Map.entry('a', "green"),
        Map.entry('b', "aqua"),
        Map.entry('c', "red"),
        Map.entry('d', "light_purple"),
        Map.entry('e', "yellow"),
        Map.entry('f', "white"),
        Map.entry('k', "obfuscated"),
        Map.entry('l', "bold"),
        Map.entry('m', "strikethrough"),
        Map.entry('n', "underlined"),
        Map.entry('o', "italic"),
        Map.entry('r', "reset")
    );
    private static final Map<Character, String> COLOR_HEX = Map.ofEntries(
        Map.entry('0', "#000000"),
        Map.entry('1', "#0000AA"),
        Map.entry('2', "#00AA00"),
        Map.entry('3', "#00AAAA"),
        Map.entry('4', "#AA0000"),
        Map.entry('5', "#AA00AA"),
        Map.entry('6', "#FFAA00"),
        Map.entry('7', "#AAAAAA"),
        Map.entry('8', "#555555"),
        Map.entry('9', "#5555FF"),
        Map.entry('a', "#55FF55"),
        Map.entry('b', "#55FFFF"),
        Map.entry('c', "#FF5555"),
        Map.entry('d', "#FF55FF"),
        Map.entry('e', "#FFFF55"),
        Map.entry('f', "#FFFFFF")
    );

    private LegacyColorCodes() {}

    static String toMiniMessage(String input) {
        StringBuilder output = new StringBuilder(input.length());
        for (int index = 0; index < input.length(); index++) {
            if (input.charAt(index) != '&' || index + 1 >= input.length()) {
                output.append(input.charAt(index));
                continue;
            }

            String hex = hexAt(input, index);
            if (hex != null) {
                output.append("<").append(hex).append(">");
                index += input.regionMatches(true, index, "&#", 0, 2) ? 7 : 13;
                continue;
            }

            String tag = TAGS.get(Character.toLowerCase(input.charAt(index + 1)));
            if (tag == null) {
                output.append('&');
                continue;
            }
            output.append('<').append(tag).append('>');
            index++;
        }
        return output.toString();
    }

    static String gradientStop(String input) {
        String hex = hexAt(input, 0);
        if (hex != null && hex.length() == 7) {
            return hex;
        }
        if (input.length() == 2 && input.charAt(0) == '&') {
            return COLOR_HEX.get(Character.toLowerCase(input.charAt(1)));
        }
        return input;
    }

    public static TextColor color(String input) {
        String stop = gradientStop(input);
        if (stop == null) {
            return null;
        }
        return TextColor.fromHexString(stop);
    }

    private static String hexAt(String input, int index) {
        if (index + 8 <= input.length() && input.charAt(index) == '&' && input.charAt(index + 1) == '#') {
            String digits = input.substring(index + 2, index + 8);
            if (isHex(digits)) {
                return "#" + digits;
            }
        }
        if (index + 14 <= input.length() && input.regionMatches(true, index, "&x", 0, 2)) {
            StringBuilder digits = new StringBuilder(6);
            for (int pair = 0; pair < 6; pair++) {
                int ampersand = index + 2 + pair * 2;
                if (input.charAt(ampersand) != '&' || !isHex(input.substring(ampersand + 1, ampersand + 2))) {
                    return null;
                }
                digits.append(input.charAt(ampersand + 1));
            }
            return "#" + digits;
        }
        return null;
    }

    private static boolean isHex(String value) {
        for (int index = 0; index < value.length(); index++) {
            char character = Character.toLowerCase(value.charAt(index));
            if (!(character >= '0' && character <= '9') && !(character >= 'a' && character <= 'f')) {
                return false;
            }
        }
        return true;
    }
}
