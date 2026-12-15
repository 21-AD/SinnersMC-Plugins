package dev.sinnercosmetics;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class CosmeticCatalog {
    private static final Set<CosmeticDefinition.Slot> ARMOR_SLOTS = Set.of(
        CosmeticDefinition.Slot.HEAD, CosmeticDefinition.Slot.CHEST,
        CosmeticDefinition.Slot.LEGS, CosmeticDefinition.Slot.FEET);
    private final File file;
    private final YamlConfiguration yaml;
    private final Map<String, CosmeticDefinition> definitions;

    CosmeticCatalog(File file) throws IOException, InvalidConfigurationException {
        this.file = file;
        this.yaml = new YamlConfiguration();
        this.yaml.load(file);
        this.definitions = loadDefinitions();
    }

    private Map<String, CosmeticDefinition> loadDefinitions() {
        Map<String, CosmeticDefinition> loaded = new LinkedHashMap<>();
        ConfigurationSection section = yaml.getConfigurationSection("cosmetics");
        if (section == null) {
            return loaded;
        }
        for (String id : section.getKeys(false)) {
            ConfigurationSection item = section.getConfigurationSection(id);
            if (item == null) {
                throw new IllegalArgumentException("cosmetics." + id + " must be a section");
            }
            String name = required(item.getString("name"), "cosmetics." + id + ".name");
            String subsection = required(item.getString("subsection"), "cosmetics." + id + ".subsection");
            String ecoItemId = required(item.getString("ecoitem"), "cosmetics." + id + ".ecoitem");
            if (!id.matches("[a-z0-9_.-]{1,64}") || !ecoItemId.matches("[A-Za-z0-9_.:-]{1,128}")) {
                throw new IllegalArgumentException("Invalid cosmetic or EcoItems ID at cosmetics." + id);
            }
            CosmeticDefinition.Category category = CosmeticDefinition.parseCategory(
                required(item.getString("category"), "cosmetics." + id + ".category"));
            CosmeticDefinition.Slot slot = CosmeticDefinition.parseSlot(
                required(item.getString("slot"), "cosmetics." + id + ".slot"));
            CosmeticDefinition.EquipmentMode equipmentMode = CosmeticDefinition.parseEquipmentMode(
                item.getString("equipment-mode", "RESKIN"));
            validateSlot(id, category, slot);
            loaded.put(id, new CosmeticDefinition(id, name, category, subsection, slot, ecoItemId,
                item.getBoolean("tradeable", false), equipmentMode));
        }
        return loaded;
    }

    private static void validateSlot(String id, CosmeticDefinition.Category category, CosmeticDefinition.Slot slot) {
        boolean valid = switch (category) {
            case ARMOR -> ARMOR_SLOTS.contains(slot);
            case TOOLS -> slot == CosmeticDefinition.Slot.HAND || slot == CosmeticDefinition.Slot.OFF_HAND;
            case WINGS -> slot == CosmeticDefinition.Slot.WINGS;
            case FUTURE_ITEMS -> slot == CosmeticDefinition.Slot.NONE;
        };
        if (!valid) {
            throw new IllegalArgumentException("Cosmetic " + id + " has an incompatible category and slot");
        }
    }

    static void validateForCommand(CosmeticDefinition definition) {
        if (definition.id() == null || !definition.id().matches("[a-z0-9_.-]{1,64}")
            || definition.name() == null || definition.name().isBlank()
            || definition.subsection() == null || definition.subsection().isBlank()
            || definition.ecoItemId() == null || !definition.ecoItemId().matches("[A-Za-z0-9_.:-]{1,128}")) {
            throw new IllegalArgumentException("Invalid cosmetic ID, name, subsection, or EcoItems ID");
        }
        validateSlot(definition.id(), definition.category(), definition.slot());
        if (definition.equipmentMode() == null) {
            throw new IllegalArgumentException("Equipment mode is required");
        }
        if (definition.equipmentMode() == CosmeticDefinition.EquipmentMode.WEARABLE
            && definition.category() != CosmeticDefinition.Category.ARMOR
            && definition.category() != CosmeticDefinition.Category.WINGS) {
            throw new IllegalArgumentException("WEARABLE equipment mode is only valid for armor and wings");
        }
    }

    private static String required(String value, String path) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(path + " is required");
        }
        return value;
    }

    CosmeticDefinition get(String id) {
        return definitions.get(id.toLowerCase(Locale.ROOT));
    }

    List<CosmeticDefinition> all() {
        return List.copyOf(definitions.values());
    }

    List<CosmeticDefinition> inCategory(CosmeticDefinition.Category category) {
        return definitions.values().stream().filter(item -> item.category() == category).toList();
    }

    List<String> subsections(CosmeticDefinition.Category category) {
        List<String> names = new ArrayList<>();
        for (CosmeticDefinition item : definitions.values()) {
            if (item.category() == category && !names.contains(item.subsection())) {
                names.add(item.subsection());
            }
        }
        if (names.isEmpty() && category == CosmeticDefinition.Category.WINGS) {
            return List.of("Wings");
        }
        if (names.isEmpty() && category == CosmeticDefinition.Category.ARMOR) {
            return List.of("Head", "Chest", "Legs", "Feet");
        }
        if (names.isEmpty() && category == CosmeticDefinition.Category.TOOLS) {
            return List.of("Tools", "Weapons");
        }
        if (names.isEmpty() && category == CosmeticDefinition.Category.FUTURE_ITEMS) {
            return List.of("Coming Soon");
        }
        return Collections.unmodifiableList(names);
    }

    void add(CosmeticDefinition definition) throws IOException {
        if (definitions.containsKey(definition.id())) {
            throw new IllegalArgumentException("A cosmetic with that ID already exists");
        }
        String path = "cosmetics." + definition.id() + ".";
        yaml.set(path + "name", definition.name());
        yaml.set(path + "category", definition.category().name());
        yaml.set(path + "subsection", definition.subsection());
        yaml.set(path + "slot", definition.slot().name());
        yaml.set(path + "ecoitem", definition.ecoItemId());
        yaml.set(path + "tradeable", definition.tradeable());
        yaml.set(path + "equipment-mode", definition.equipmentMode().name());
        yaml.save(file);
        definitions.put(definition.id(), definition);
    }
}
