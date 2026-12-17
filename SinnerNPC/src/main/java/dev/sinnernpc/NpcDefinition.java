package dev.sinnernpc;

import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;

public record NpcDefinition(UUID id, EntityType type, String name, Location location, String clickCommand,
                            String hologramText) {
}
