package dev.sinnernpc;

import java.util.List;
import java.util.Map;
import java.util.UUID;

final class NpcSelection {
    private NpcSelection() {
    }

    static List<NpcDefinition> matches(Map<UUID, NpcDefinition> npcs, String input) {
        try {
            NpcDefinition npc = npcs.get(UUID.fromString(input));
            if (npc != null) {
                return List.of(npc);
            }
        } catch (IllegalArgumentException ignored) {
            // Names are not required to be UUIDs.
        }
        return npcs.values().stream().filter(npc -> npc.name().equalsIgnoreCase(input)).toList();
    }
}
