package dev.sinnercred;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.util.List;
import java.util.Locale;

class ChatMessagesTest {
    @Test
    void legacyHexAndLiteralPlaceholders() {
        Component formatted = ChatMessages.format("&#ff00aaHello {player}", "legacy", "player", "<red>name");
        assertEquals("Hello <red>name", PlainTextComponentSerializer.plainText().serialize(formatted));
        String json = GsonComponentSerializer.gson().serialize(formatted);
        assertTrue(json.toLowerCase(Locale.ROOT).contains("#ff00aa"), json);
    }

    @Test
    void sinnerChatMiniMessageSupportsColorsWithoutParsingPlaceholderValues() {
        Component formatted = ChatMessages.format("<#123456>Hello {player}", "sinnerchat", "player", "<red>name");
        assertEquals("Hello <red>name", PlainTextComponentSerializer.plainText().serialize(formatted));
        assertTrue(GsonComponentSerializer.gson().serialize(formatted).contains("#123456"));
    }

    @Test
    void sinnerChatPaletteSupportsSolidAndGradientColors() {
        var colors = (java.util.function.Function<String, List<String>>) id -> id.equals("solid")
            ? List.of("#123456") : List.of("#FF0000", "#0000FF");
        Component solid = ChatMessages.format(SinnerChatColors.expand("<sinnercolor:solid>Hello</sinnercolor>", colors), "sinnerchat");
        Component gradient = ChatMessages.format(SinnerChatColors.expand("<sinnercolor:rain>Hi</sinnercolor>", colors), "sinnerchat");
        assertEquals("Hello", PlainTextComponentSerializer.plainText().serialize(solid));
        assertTrue(GsonComponentSerializer.gson().serialize(solid).contains("#123456"));
        String json = GsonComponentSerializer.gson().serialize(gradient).toLowerCase(Locale.ROOT);
        assertEquals("Hi", PlainTextComponentSerializer.plainText().serialize(gradient));
        assertTrue(json.contains("#ff0000"), json);
        assertTrue(json.contains("#0000ff"), json);
    }

    @Test
    void tokenIdsAreShortClickableAndRetainTheFullIdInTheCommand() {
        String id = UUID.randomUUID().toString();
        String command = "/wallet lookup " + id;
        Component token = ChatMessages.tokenLink(id, command);

        assertEquals(id.substring(0, 8), PlainTextComponentSerializer.plainText().serialize(token));
        assertTrue(GsonComponentSerializer.gson().serialize(token).contains(command));
        assertNull(ChatMessages.tokenLink("not-a-token", command).clickEvent());
    }
}
