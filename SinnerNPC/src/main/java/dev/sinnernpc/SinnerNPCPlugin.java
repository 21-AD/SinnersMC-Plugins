package dev.sinnernpc;

import dev.sinnernpc.hook.DecentHologramsHook;
import dev.sinnernpc.hook.Hook;
import dev.sinnernpc.hook.HookManager;
import dev.sinnernpc.hook.NpcHolograms;
import dev.sinnernpc.hook.VaultHook;
import dev.sinnermc.update.SinnerUpdateChecker;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

public final class SinnerNPCPlugin extends JavaPlugin implements Listener {
    private final HookManager hooks = new HookManager();
    private final Map<UUID, NpcDefinition> npcs = new LinkedHashMap<>();
    private final Map<UUID, UUID> spawned = new LinkedHashMap<>();
    private final Map<UUID, BukkitTask> walking = new LinkedHashMap<>();
    private NpcStore store;
    private NamespacedKey npcKey;
    private NpcMenu menu;

    @Override
    public void onEnable() {
        npcKey = new NamespacedKey(this, "npc");
        store = new NpcStore(new File(getDataFolder(), "npcs.yml"));
        try {
            npcs.putAll(store.load());
        } catch (IOException | InvalidConfigurationException exception) {
            getLogger().log(Level.SEVERE, "Unable to load NPC data; disabling SinnerNPC.", exception);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (getServer().getPluginManager().isPluginEnabled("Vault")) {
            hooks.register(new VaultHook(getServer().getServicesManager()));
        }
        if (getServer().getPluginManager().isPluginEnabled("DecentHolograms")) {
            enableHolograms();
        }
        getServer().getPluginManager().registerEvents(this, this);
        menu = new NpcMenu(npcs);
        getServer().getPluginManager().registerEvents(menu, this);
        for (NpcDefinition npc : npcs.values()) {
            spawnIfLoaded(npc);
        }
        SinnerUpdateChecker.check(this);
    }

    @Override
    public void onDisable() {
        for (UUID id : new ArrayList<>(spawned.keySet())) {
            despawn(id);
        }
        hooks.disableAll();
    }

    private void spawnIfLoaded(NpcDefinition npc) {
        Location location = npc.location();
        World world = location.getWorld();
        if (world == null || !world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)
                || spawned.containsKey(npc.id())) {
            return;
        }
        Entity entity = world.spawnEntity(location, npc.type());
        if (!(entity instanceof LivingEntity living)) {
            entity.remove();
            throw new IllegalStateException("NPC type is not a living entity: " + npc.type());
        }
        try {
            living.setPersistent(false);
            living.setRemoveWhenFarAway(false);
            living.setAI(false);
            living.setInvulnerable(true);
            living.setCustomName(npc.name());
            living.setCustomNameVisible(true);
            living.getPersistentDataContainer().set(npcKey, PersistentDataType.STRING, npc.id().toString());
            spawned.put(npc.id(), living.getUniqueId());
        } catch (RuntimeException exception) {
            living.remove();
            throw exception;
        }
        refreshHologram(npc, living);
    }

    private void despawn(UUID id) {
        NpcHolograms holograms = holograms();
        if (holograms != null) {
            holograms.hide(id);
        }
        BukkitTask task = walking.remove(id);
        if (task != null) {
            task.cancel();
        }
        UUID entityId = spawned.remove(id);
        Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
        if (entity != null) {
            entity.remove();
        }
    }

    private NpcHolograms holograms() {
        Hook hook = hooks.get("DecentHolograms");
        return hook instanceof NpcHolograms integration && integration.available() ? integration : null;
    }

    private boolean refreshHologram(NpcDefinition npc, LivingEntity entity) {
        NpcHolograms holograms = holograms();
        if (holograms == null) {
            return npc.hologramText().isBlank();
        }
        try {
            holograms.show(npc, entity);
            return true;
        } catch (IllegalArgumentException | IllegalStateException exception) {
            getLogger().log(Level.WARNING, "Unable to show hologram for NPC " + npc.id(), exception);
            return false;
        }
    }

    private void enableHolograms() {
        hooks.register(new DecentHologramsHook(this));
        for (NpcDefinition npc : npcs.values()) {
            UUID entityId = spawned.get(npc.id());
            Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
            if (entity instanceof LivingEntity living) {
                refreshHologram(npc, living);
            }
        }
    }

    @EventHandler
    public void onPluginEnable(PluginEnableEvent event) {
        if (event.getPlugin().getName().equals("DecentHolograms") && hooks.get("DecentHolograms") == null) {
            enableHolograms();
        }
    }

    @EventHandler
    public void onPluginDisable(PluginDisableEvent event) {
        if (event.getPlugin().getName().equals("DecentHolograms")) {
            hooks.unregister("DecentHolograms");
        }
    }

    private void commit(Map<UUID, NpcDefinition> updated) throws IOException {
        store.save(updated);
        npcs.clear();
        npcs.putAll(updated);
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        for (NpcDefinition npc : npcs.values()) {
            Location location = npc.location();
            if (location.getWorld().equals(event.getWorld())
                    && (location.getBlockX() >> 4) == event.getChunk().getX()
                    && (location.getBlockZ() >> 4) == event.getChunk().getZ()) {
                spawnIfLoaded(npc);
            }
        }
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent event) {
        for (NpcDefinition npc : npcs.values()) {
            Location location = npc.location();
            if (location.getWorld().equals(event.getWorld())
                    && (location.getBlockX() >> 4) == event.getChunk().getX()
                    && (location.getBlockZ() >> 4) == event.getChunk().getZ()) {
                despawn(npc.id());
            }
        }
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        for (NpcDefinition npc : npcs.values()) {
            if (npc.location().getWorld().equals(event.getWorld())) {
                spawnIfLoaded(npc);
            }
        }
    }

    private NpcDefinition findNpc(Entity entity) {
        String value = entity.getPersistentDataContainer().get(npcKey, PersistentDataType.STRING);
        if (value == null) {
            return null;
        }
        try {
            return npcs.get(UUID.fromString(value));
        } catch (IllegalArgumentException exception) {
            getLogger().warning("Entity " + entity.getUniqueId() + " has an invalid SinnerNPC ID.");
            return null;
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (findNpc(event.getEntity()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onTarget(EntityTargetLivingEntityEvent event) {
        if (findNpc(event.getEntity()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEntityEvent event) {
        NpcDefinition npc = findNpc(event.getRightClicked());
        if (npc == null) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND && !npc.clickCommand().isBlank()) {
            String command = npc.clickCommand().replace("%player%", event.getPlayer().getName());
            if (!event.getPlayer().performCommand(command)) {
                event.getPlayer().sendMessage("[SinnerNPC] The NPC command could not be executed.");
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("[SinnerNPC] /snpc create <mob-type> <name> | list | menu | walk <id> | remove <id> | action <id> <command|clear> | hologram <id> <text|clear>");
            return true;
        }
        if (args[0].equalsIgnoreCase("menu") && args.length == 1) {
            if (sender instanceof Player player) {
                menu.open(player, 0);
            } else {
                sender.sendMessage("[SinnerNPC] Only a player can open the NPC menu.");
            }
            return true;
        }
        if (args[0].equalsIgnoreCase("list")) {
            if (npcs.isEmpty()) {
                sender.sendMessage("[SinnerNPC] No NPCs.");
            }
            npcs.values().forEach(npc -> sender.sendMessage(npc.id() + " " + npc.type() + " " + npc.name()));
            return true;
        }
        try {
            if (args[0].equalsIgnoreCase("create") && args.length >= 3 && sender instanceof Player player) {
                EntityType type;
                try {
                    type = EntityType.valueOf(args[1].toUpperCase(java.util.Locale.ROOT));
                } catch (IllegalArgumentException exception) {
                    sender.sendMessage("[SinnerNPC] Unknown mob type.");
                    return true;
                }
                if (!type.isAlive() || !type.isSpawnable() || type == EntityType.PLAYER) {
                    sender.sendMessage("[SinnerNPC] Choose a spawnable living mob type.");
                    return true;
                }
                String name = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
                NpcDefinition npc = new NpcDefinition(UUID.randomUUID(), type, name, player.getLocation().clone(), "", "");
                Map<UUID, NpcDefinition> updated = new LinkedHashMap<>(npcs);
                updated.put(npc.id(), npc);
                try {
                    spawnIfLoaded(npc);
                } catch (IllegalArgumentException | IllegalStateException exception) {
                    getLogger().log(Level.WARNING, "Unable to spawn NPC " + npc.id(), exception);
                    sender.sendMessage("[SinnerNPC] Could not spawn that NPC; see the server log.");
                    return true;
                }
                try {
                    commit(updated);
                } catch (IOException exception) {
                    despawn(npc.id());
                    throw exception;
                }
                sender.sendMessage("[SinnerNPC] Created " + npc.name() + " with ID " + npc.id());
                return true;
            }
            if ((args[0].equalsIgnoreCase("walk") && args.length == 2)
                    || (args[0].equalsIgnoreCase("remove") && args.length == 2)
                    || (args[0].equalsIgnoreCase("hologram") && args.length >= 3)
                    || (args[0].equalsIgnoreCase("action") && args.length >= 3)) {
                UUID id;
                try {
                    id = UUID.fromString(args[1]);
                } catch (IllegalArgumentException exception) {
                    sender.sendMessage("[SinnerNPC] Invalid NPC ID.");
                    return true;
                }
                NpcDefinition npc = npcs.get(id);
                if (npc == null) {
                    sender.sendMessage("[SinnerNPC] NPC not found.");
                    return true;
                }
                if (args[0].equalsIgnoreCase("walk")) {
                    if (!(sender instanceof Player player)) {
                        sender.sendMessage("[SinnerNPC] A player must select the walking destination.");
                        return true;
                    }
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (!(entity instanceof Mob mob)) {
                        sender.sendMessage("[SinnerNPC] This NPC is unloaded or cannot navigate.");
                        return true;
                    }
                    if (!mob.getWorld().equals(player.getWorld())) {
                        sender.sendMessage("[SinnerNPC] The NPC must be in your world.");
                        return true;
                    }
                    BukkitTask previous = walking.remove(id);
                    if (previous != null) {
                        previous.cancel();
                    }
                    if (!NpcNavigation.start(mob, player.getLocation())) {
                        sender.sendMessage("[SinnerNPC] No path to your location was found.");
                        return true;
                    }
                    BukkitTask task = new BukkitRunnable() {
                        @Override
                        public void run() {
                            if (!mob.isValid() || !mob.getPathfinder().hasPath()) {
                                if (mob.isValid()) {
                                    mob.setAI(false);
                                }
                                walking.remove(id);
                                cancel();
                            }
                        }
                    }.runTaskTimer(this, 1L, 10L);
                    walking.put(id, task);
                    sender.sendMessage("[SinnerNPC] NPC is walking to your current location.");
                    return true;
                }
                Map<UUID, NpcDefinition> updated = new LinkedHashMap<>(npcs);
                if (args[0].equalsIgnoreCase("remove")) {
                    updated.remove(id);
                    commit(updated);
                    despawn(id);
                    sender.sendMessage("[SinnerNPC] NPC removed.");
                } else if (args[0].equalsIgnoreCase("hologram")) {
                    String text = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
                    if (text.equalsIgnoreCase("clear")) {
                        text = "";
                    }
                    NpcDefinition changed = new NpcDefinition(id, npc.type(), npc.name(), npc.location(),
                            npc.clickCommand(), text);
                    updated.put(id, changed);
                    commit(updated);
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (holograms() == null && !text.isBlank()) {
                        sender.sendMessage("[SinnerNPC] Hologram saved; DecentHolograms is not available.");
                    } else if (entity instanceof LivingEntity living && !refreshHologram(changed, living)) {
                        sender.sendMessage("[SinnerNPC] Hologram saved, but could not be displayed; see the server log.");
                    } else {
                        sender.sendMessage("[SinnerNPC] Hologram updated.");
                    }
                } else {
                    String action = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
                    if (action.equalsIgnoreCase("clear")) {
                        action = "";
                    } else if (action.startsWith("/")) {
                        action = action.substring(1);
                    }
                    updated.put(id, new NpcDefinition(id, npc.type(), npc.name(), npc.location(), action,
                            npc.hologramText()));
                    commit(updated);
                    sender.sendMessage("[SinnerNPC] NPC click action updated.");
                }
                return true;
            }
        } catch (IOException exception) {
            getLogger().log(Level.SEVERE, "Failed to save NPC data.", exception);
            sender.sendMessage("[SinnerNPC] Could not save NPC data; see the server log.");
            return true;
        }
        sender.sendMessage("[SinnerNPC] Invalid arguments. Use /snpc for help.");
        return true;
    }
}
