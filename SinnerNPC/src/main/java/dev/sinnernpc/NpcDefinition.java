package dev.sinnernpc;

import java.util.Map;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public record NpcDefinition(UUID id, EntityType type, String name, Location location, String clickCommand,
                            String hologramText, String skinName, String displayName, boolean nameVisible,
                            LookMode lookMode, Map<EquipmentSlot, ItemStack> equipment,
                            String skinTexture, boolean slimSkin, UUID skinUuid) {
    public enum LookMode {
        OFF, NEAR, FAR
    }

    public NpcDefinition {
        equipment = Map.copyOf(equipment);
    }

    public NpcDefinition(UUID id, EntityType type, String name, Location location, String clickCommand,
                         String hologramText, String skinName) {
        this(id, type, name, location, clickCommand, hologramText, skinName, name, true,
                LookMode.OFF, Map.of(), "", false, null);
    }

    public static boolean validSkinName(String name) {
        return name.matches("[A-Za-z0-9_]{1,16}");
    }

    public NpcDefinition withAction(String action) {
        return new NpcDefinition(id, type, name, location, action, hologramText, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid);
    }

    public NpcDefinition withName(String selectionName) {
        return new NpcDefinition(id, type, selectionName, location, clickCommand, hologramText, skinName,
                displayName, nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid);
    }

    public NpcDefinition withHologram(String text) {
        return new NpcDefinition(id, type, name, location, clickCommand, text, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid);
    }

    public NpcDefinition withSkin(String username, String texture, boolean slim) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, username, displayName,
                nameVisible, lookMode, equipment, texture, slim, null);
    }

    public NpcDefinition withSkinUuid(UUID uuid) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, "", displayName,
                nameVisible, lookMode, equipment, "", false, uuid);
    }

    public NpcDefinition withDisplay(String display, boolean visible) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, display,
                visible, lookMode, equipment, skinTexture, slimSkin, skinUuid);
    }

    public NpcDefinition withLook(LookMode mode) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, displayName,
                nameVisible, mode, equipment, skinTexture, slimSkin, skinUuid);
    }

    public NpcDefinition withEquipment(Map<EquipmentSlot, ItemStack> items) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, displayName,
                nameVisible, lookMode, items, skinTexture, slimSkin, skinUuid);
    }
}
