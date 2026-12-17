package dev.sinnernpc.hook;

import dev.sinnernpc.NpcDefinition;
import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

public final class DecentHologramsHook implements NpcHolograms {
    private final Plugin plugin;
    private final Map<UUID, Entry> holograms = new HashMap<>();
    private BukkitTask task;

    public DecentHologramsHook(Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "DecentHolograms";
    }

    @Override
    public boolean available() {
        return task != null && plugin.getServer().getPluginManager().isPluginEnabled(name());
    }

    @Override
    public void enable() {
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::updatePositions, 5L, 5L);
    }

    @Override
    public void disable() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (UUID id : new ArrayList<>(holograms.keySet())) {
            hide(id);
        }
    }

    @Override
    public void show(NpcDefinition npc, LivingEntity entity) {
        if (!available()) {
            throw new IllegalStateException("DecentHolograms is unavailable");
        }
        hide(npc.id());
        if (npc.hologramText().isBlank()) {
            return;
        }
        Location location = position(entity);
        Hologram hologram = DHAPI.createHologram("sinnernpc_" + npc.id(), location, false,
                List.of(npc.hologramText()));
        holograms.put(npc.id(), new Entry(entity, hologram, location));
    }

    @Override
    public void hide(UUID id) {
        Entry entry = holograms.remove(id);
        if (entry != null) {
            entry.hologram.delete();
        }
    }

    private void updatePositions() {
        for (UUID id : new ArrayList<>(holograms.keySet())) {
            Entry entry = holograms.get(id);
            if (!entry.entity.isValid()) {
                hide(id);
                continue;
            }
            Location next = position(entry.entity);
            if (!next.equals(entry.location)) {
                DHAPI.moveHologram(entry.hologram, next);
                holograms.put(id, new Entry(entry.entity, entry.hologram, next));
            }
        }
    }

    private Location position(LivingEntity entity) {
        return entity.getLocation().add(0, entity.getHeight() + 0.3, 0);
    }

    private record Entry(LivingEntity entity, Hologram hologram, Location location) {
    }
}
