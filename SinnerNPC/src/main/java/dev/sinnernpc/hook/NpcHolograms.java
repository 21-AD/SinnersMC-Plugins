package dev.sinnernpc.hook;

import dev.sinnernpc.NpcDefinition;
import java.util.UUID;
import org.bukkit.entity.LivingEntity;

public interface NpcHolograms extends Hook {
    void show(NpcDefinition npc, LivingEntity entity);

    void hide(UUID id);
}
