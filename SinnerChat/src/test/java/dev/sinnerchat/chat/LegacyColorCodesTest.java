package dev.sinnerchat.chat;

import net.kyori.adventure.text.format.TextColor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LegacyColorCodesTest {
    @Test
    void convertsMinecraftLegacyAndBothHexFormsToMiniMessage() {
        assertEquals("<red>Hello <#12ABCD><bold>world<reset>",
            LegacyColorCodes.toMiniMessage("&cHello &#12ABCD&lworld&r"));
        assertEquals("<#FF8800>text",
            LegacyColorCodes.toMiniMessage("&x&F&F&8&8&0&0text"));
    }

    @Test
    void acceptsLegacyAndHexValuesForChatColorFields() {
        assertEquals("#FF5555", LegacyColorCodes.gradientStop("&c"));
        assertEquals("#55FF55", LegacyColorCodes.gradientStop("&#55FF55"));
        assertEquals(TextColor.color(0x55FF55), LegacyColorCodes.color("&#55FF55"));
    }
}
