package dev.sinnercosmetics;

import java.util.Locale;

record CosmeticDefinition(
    String id,
    String name,
    Category category,
    String subsection,
    Slot slot,
    String ecoItemId,
    boolean tradeable,
    EquipmentMode equipmentMode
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

    enum EquipmentMode {
        RESKIN,
        WEARABLE
    }

    static Category parseCategory(String value) {
        return Category.valueOf(value.toUpperCase(Locale.ROOT).replace('-', '_'));
    }

    static Slot parseSlot(String value) {
        return Slot.valueOf(value.toUpperCase(Locale.ROOT));
    }

    static EquipmentMode parseEquipmentMode(String value) {
        return EquipmentMode.valueOf(value.toUpperCase(Locale.ROOT).replace('-', '_'));
    }
}
