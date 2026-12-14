package dev.sinnercosmetics;

import java.util.Locale;

record CosmeticDefinition(
    String id,
    String name,
    Category category,
    String subsection,
    Slot slot,
    String ecoItemId,
    boolean tradeable
) {
    enum Category {
        ARMOR,
        TOOLS,
        WINGS,
        FUTURE_ITEMS
    }

    enum Slot {
        HEAD,
        CHEST,
        LEGS,
        FEET,
        HAND,
        OFF_HAND,
        WINGS,
        NONE
    }

    static Category parseCategory(String value) {
        return Category.valueOf(value.toUpperCase(Locale.ROOT).replace('-', '_'));
    }

    static Slot parseSlot(String value) {
        return Slot.valueOf(value.toUpperCase(Locale.ROOT));
    }
}
