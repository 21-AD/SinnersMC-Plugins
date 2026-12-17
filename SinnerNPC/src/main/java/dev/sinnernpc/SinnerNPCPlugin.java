package dev.sinnernpc;

import dev.sinnernpc.hook.DecentHologramsHook;
import dev.sinnernpc.hook.Hook;
import dev.sinnernpc.hook.HookManager;
import dev.sinnernpc.hook.NpcHolograms;
import dev.sinnernpc.hook.VaultHook;
import dev.sinnermc.update.SinnerUpdateChecker;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.entity.LookAnchor;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.profile.PlayerTextures;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;

public final class SinnerNPCPlugin extends JavaPlugin implements Listener {
    private final HookManager hooks = new HookManager();
    private final Map<UUID, NpcDefinition> npcs = new LinkedHashMap<>();
    private final Map<UUID, UUID> spawned = new LinkedHashMap<>();
    private final Map<UUID, BukkitTask> walking = new LinkedHashMap<>();
    private final Map<UUID, UUID> navigationCarriers = new LinkedHashMap<>();
    private final Map<UUID, UUID> selections = new LinkedHashMap<>();
    private NpcStore store;
    private NamespacedKey npcKey;
    private NpcMenu menu;
    private NpcMessages messages;

    @Override
    public void onEnable() {
        npcKey = new NamespacedKey(this, "npc");
        store = new NpcStore(new File(getDataFolder(), "npcs.yml"));
        messages = new NpcMessages(this);
        try {
            messages.load();
            npcs.putAll(store.load());
        } catch (IOException | InvalidConfigurationException exception) {
            getLogger().log(Level.SEVERE, "Unable to load NPC data or messages; disabling SinnerNPC.", exception);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        java.util.Objects.requireNonNull(getCommand("sinnernpc")).permissionMessage(messages.prefixed("no-permission"));
        if (getServer().getPluginManager().isPluginEnabled("Vault")) {
            hooks.register(new VaultHook(getServer().getServicesManager()));
        }
        if (getServer().getPluginManager().isPluginEnabled("DecentHolograms")) {
            enableHolograms();
        }
        if (getServer().getPluginManager().isPluginEnabled("BetterGUI")) {
            hooks.register(new BetterGuiHook(this));
        }
        getServer().getPluginManager().registerEvents(this, this);
        menu = new NpcMenu(npcs, messages);
        getServer().getPluginManager().registerEvents(menu, this);
        for (NpcDefinition npc : npcs.values()) {
            spawnIfLoaded(npc);
        }
        getServer().getScheduler().runTaskTimer(this, this::updateLooking, 1L, 5L);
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
        EntityType spawnType = npc.type() == EntityType.PLAYER ? EntityType.MANNEQUIN : npc.type();
        Entity entity = world.spawnEntity(location, spawnType);
        if (!(entity instanceof LivingEntity living)) {
            entity.remove();
            throw new IllegalStateException("NPC type is not a living entity: " + npc.type());
        }
        try {
            living.setPersistent(false);
            living.setRemoveWhenFarAway(false);
            living.setAI(false);
            living.setInvulnerable(true);
            living.customName(messages.format(npc.displayName()));
            living.setCustomNameVisible(npc.nameVisible());
            EntityEquipment equipment = living.getEquipment();
            if (equipment != null) {
                npc.equipment().forEach((slot, item) -> equipment.setItem(slot, item.clone()));
            } else if (!npc.equipment().isEmpty()) {
                getLogger().warning("NPC " + npc.id() + " cannot display its saved equipment.");
            }
            if (npc.type() == EntityType.PLAYER && living instanceof Mannequin mannequin) {
                mannequin.setDescription(null);
                applySkin(mannequin, npc);
            }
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
        stopWalking(id);
        UUID entityId = spawned.remove(id);
        Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
        if (entity != null) {
            entity.remove();
        }
    }

    private void stopWalking(UUID id) {
        BukkitTask task = walking.remove(id);
        if (task != null) {
            task.cancel();
        }
        UUID carrierId = navigationCarriers.remove(id);
        Entity carrier = carrierId == null ? null : Bukkit.getEntity(carrierId);
        if (carrier != null) {
            carrier.remove();
        }
    }

    static void applySkin(Mannequin mannequin, NpcDefinition npc) {
        if (!npc.skinTexture().isEmpty()) {
            mannequin.setProfile(ResolvableProfile.resolvableProfile().skinPatch(patch -> patch
                    .body(Key.key("sinnernpc", "entity/npcskins/" + npc.skinTexture()))
                    .model(npc.slimSkin() ? PlayerTextures.SkinModel.SLIM : PlayerTextures.SkinModel.CLASSIC))
                    .build());
        } else if (npc.skinUuid() != null) {
            mannequin.setProfile(ResolvableProfile.resolvableProfile().uuid(npc.skinUuid()).build());
        } else {
            mannequin.setProfile(npc.skinName().isEmpty() ? Mannequin.defaultProfile()
                    : ResolvableProfile.resolvableProfile().name(npc.skinName()).build());
        }
    }

    private void updateLooking() {
        for (NpcDefinition npc : npcs.values()) {
            if (npc.lookMode() == NpcDefinition.LookMode.OFF) {
                continue;
            }
            UUID entityId = spawned.get(npc.id());
            Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
            if (!(entity instanceof LivingEntity living) || !living.isValid()) {
                continue;
            }
            double radius = npc.lookMode() == NpcDefinition.LookMode.NEAR ? 5.0 : 32.0;
            Player nearest = NpcLook.nearest(living.getLocation(), living.getWorld().getPlayers(), radius);
            if (nearest != null) {
                Location target = nearest.getEyeLocation();
                living.lookAt(target.getX(), target.getY(), target.getZ(), LookAnchor.EYES);
            }
        }
    }

    private void walkPlayerNpc(UUID id, Mannequin mannequin, Location destination, CommandSender sender) {
        WanderingTrader carrier = mannequin.getWorld().spawn(mannequin.getLocation(), WanderingTrader.class, trader -> {
            trader.setVisibleByDefault(false);
            trader.setPersistent(false);
            trader.setRemoveWhenFarAway(false);
            trader.setInvulnerable(true);
            trader.setSilent(true);
            trader.setCollidable(false);
            trader.setCanPickupItems(false);
            trader.setDespawnDelay(Integer.MAX_VALUE);
            trader.setAI(false);
            trader.getPersistentDataContainer().set(npcKey, PersistentDataType.STRING, id.toString());
        });
        navigationCarriers.put(id, carrier.getUniqueId());
        try {
            Bukkit.getMobGoals().removeAllGoals(carrier);
            carrier.setAI(true);
            BukkitTask preparation = new BukkitRunnable() {
                private int attempts;

                @Override
                public void run() {
                    try {
                        if (!carrier.isValid() || !mannequin.isValid()) {
                            stopWalking(id);
                            messages.send(sender, "walk-unavailable");
                            return;
                        }
                        // Ground navigation cannot calculate a path until the new carrier settles.
                        if (!carrier.isOnGround() && !carrier.isInWater()) {
                            if (++attempts >= 40) {
                                stopWalking(id);
                                messages.send(sender, "walk-surface");
                            }
                            return;
                        }
                        if (!NpcNavigation.startPlayerCarrier(carrier, destination)) {
                            stopWalking(id);
                            messages.send(sender, "no-path");
                            return;
                        }
                        BukkitTask task = new BukkitRunnable() {
                            @Override
                            public void run() {
                                if (!carrier.isValid() || !mannequin.isValid()) {
                                    stopWalking(id);
                                    messages.send(sender, "walk-stopped");
                                    return;
                                }
                                Location next = carrier.getLocation();
                                NpcDefinition current = npcs.get(id);
                                if (current != null && current.lookMode() != NpcDefinition.LookMode.OFF) {
                                    Location facing = mannequin.getLocation();
                                    next.setYaw(facing.getYaw());
                                    next.setPitch(facing.getPitch());
                                }
                                if (!mannequin.teleport(next)) {
                                    getLogger().warning("Unable to move player NPC " + id + "; stopping navigation.");
                                    stopWalking(id);
                                    messages.send(sender, "walk-move-failed");
                                    return;
                                }
                                if (!carrier.getPathfinder().hasPath()) {
                                    stopWalking(id);
                                    if (mannequin.getLocation().distanceSquared(destination) > 4.0) {
                                        messages.send(sender, "walk-short");
                                    }
                                }
                            }
                        }.runTaskTimer(SinnerNPCPlugin.this, 1L, 1L);
                        cancel();
                        walking.put(id, task);
                        messages.send(sender, "walking");
                    } catch (RuntimeException exception) {
                        stopWalking(id);
                        messages.send(sender, "walk-start-failed");
                        throw exception;
                    }
                }
            }.runTaskTimer(this, 1L, 1L);
            walking.put(id, preparation);
        } catch (RuntimeException exception) {
            stopWalking(id);
            throw exception;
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
        if (event.getPlugin().getName().equals("BetterGUI") && hooks.get("BetterGUI") == null) {
            hooks.register(new BetterGuiHook(this));
        }
    }

    @EventHandler
    public void onPluginDisable(PluginDisableEvent event) {
        if (event.getPlugin().getName().equals("DecentHolograms")) {
            hooks.unregister("DecentHolograms");
        }
        if (event.getPlugin().getName().equals("BetterGUI")) {
            hooks.unregister("BetterGUI");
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
                messages.send(event.getPlayer(), "action-failed");
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        selections.remove(event.getPlayer().getUniqueId());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            messages.send(sender, "help");
            return true;
        }
        if ((args[0].equalsIgnoreCase("menu") || args[0].equalsIgnoreCase("listmenu")) && args.length == 1) {
            if (sender instanceof Player player) {
                Hook hook = hooks.get("BetterGUI");
                if (args[0].equalsIgnoreCase("menu") && hook instanceof BetterGuiHook gui) {
                    if (gui.open(player)) {
                        return true;
                    }
                    messages.send(sender, "menu-bettergui-failed");
                }
                menu.open(player, 0);
            } else {
                messages.send(sender, "player-only");
            }
            return true;
        }
        if (args[0].equalsIgnoreCase("list") && args.length == 1) {
            if (npcs.isEmpty()) {
                messages.send(sender, "empty-list");
            }
            npcs.values().forEach(npc -> messages.send(sender, "list-entry", "name", npc.name(),
                    "type", npc.type().name(), "id", npc.id().toString()));
            return true;
        }
        if (args[0].equalsIgnoreCase("sel") || args[0].equalsIgnoreCase("select")) {
            if (!(sender instanceof Player player)) {
                messages.send(sender, "player-only");
                return true;
            }
            selections.remove(player.getUniqueId());
            NpcDefinition npc;
            if (args.length > 1) {
                npc = lookup(sender, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
            } else {
                Location eye = player.getEyeLocation();
                RayTraceResult hit = player.getWorld().rayTrace(eye, eye.getDirection(), 16,
                        FluidCollisionMode.NEVER, true, 0.1,
                        entity -> !entity.equals(player) && !navigationCarriers.containsValue(entity.getUniqueId()));
                npc = hit == null || hit.getHitEntity() == null ? null : findNpc(hit.getHitEntity());
                if (npc == null) {
                    messages.send(sender, "none-looking");
                }
            }
            if (npc != null) {
                selections.put(player.getUniqueId(), npc.id());
                messages.send(sender, "selected", "name", npc.name());
            }
            return true;
        }
        try {
            if (args[0].equalsIgnoreCase("create") && args.length >= 3 && sender instanceof Player player) {
                EntityType type;
                try {
                    type = EntityType.valueOf(args[1].toUpperCase(java.util.Locale.ROOT));
                } catch (IllegalArgumentException exception) {
                    messages.send(sender, "unknown-type");
                    return true;
                }
                if (type != EntityType.PLAYER && (!type.isAlive() || !type.isSpawnable())) {
                    messages.send(sender, "invalid-type");
                    return true;
                }
                String name = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
                if (name.isBlank()) {
                    messages.send(sender, "invalid-arguments");
                    return true;
                }
                if (npcs.values().stream().anyMatch(existing -> existing.name().equalsIgnoreCase(name))) {
                    messages.send(sender, "duplicate-name");
                    return true;
                }
                NpcDefinition npc = new NpcDefinition(UUID.randomUUID(), type, name, player.getLocation().clone(), "", "", "");
                Map<UUID, NpcDefinition> updated = new LinkedHashMap<>(npcs);
                updated.put(npc.id(), npc);
                try {
                    spawnIfLoaded(npc);
                } catch (IllegalArgumentException | IllegalStateException exception) {
                    getLogger().log(Level.WARNING, "Unable to spawn NPC " + npc.id(), exception);
                    messages.send(sender, "spawn-failed");
                    return true;
                }
                try {
                    commit(updated);
                } catch (IOException exception) {
                    despawn(npc.id());
                    throw exception;
                }
                selections.put(player.getUniqueId(), npc.id());
                messages.send(sender, "created", "name", npc.name(), "id", npc.id().toString());
                return true;
            }
            String subcommand = args[0].toLowerCase(Locale.ROOT);
            if (List.of("walk", "remove", "skin", "skinfile", "hologram", "action", "display", "rename",
                    "namevisible", "looknear", "lookfar", "lookoff", "gear").contains(subcommand)) {
                args = resolveArguments(sender, args, subcommand);
                if (args == null) {
                    return true;
                }
            }
            if ((args[0].equalsIgnoreCase("walk") && args.length == 2)
                    || (args[0].equalsIgnoreCase("remove") && args.length == 2)
                    || (args[0].equalsIgnoreCase("skin") && args.length == 3)
                    || (args[0].equalsIgnoreCase("skinfile") && args.length >= 3 && args.length <= 4)
                    || (args[0].equalsIgnoreCase("hologram") && args.length >= 3)
                    || (args[0].equalsIgnoreCase("action") && args.length >= 3)
                    || (args[0].equalsIgnoreCase("display") && args.length >= 3)
                    || (args[0].equalsIgnoreCase("rename") && args.length >= 3)
                    || (args[0].equalsIgnoreCase("namevisible") && args.length == 3)
                    || (List.of("looknear", "lookfar", "lookoff").contains(subcommand)
                        && args.length >= 2 && args.length <= 3)
                    || (args[0].equalsIgnoreCase("gear") && args.length >= 3 && args.length <= 4)) {
                UUID id;
                try {
                    id = UUID.fromString(args[1]);
                } catch (IllegalArgumentException exception) {
                    messages.send(sender, "not-found");
                    return true;
                }
                NpcDefinition npc = npcs.get(id);
                if (npc == null) {
                    messages.send(sender, "not-found");
                    return true;
                }
                if (args[0].equalsIgnoreCase("walk")) {
                    if (!(sender instanceof Player player)) {
                        messages.send(sender, "player-only");
                        return true;
                    }
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (!(entity instanceof LivingEntity living)) {
                        messages.send(sender, "npc-unavailable");
                        return true;
                    }
                    if (!living.getWorld().equals(player.getWorld())) {
                        messages.send(sender, "world-mismatch");
                        return true;
                    }
                    stopWalking(id);
                    if (npc.type() == EntityType.PLAYER && living instanceof Mannequin mannequin) {
                        walkPlayerNpc(id, mannequin, player.getLocation(), sender);
                        return true;
                    }
                    if (!(living instanceof Mob mob)) {
                        messages.send(sender, "cannot-navigate");
                        return true;
                    }
                    if (!NpcNavigation.start(mob, player.getLocation())) {
                        messages.send(sender, "no-path");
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
                    messages.send(sender, "walking");
                    return true;
                }
                Map<UUID, NpcDefinition> updated = new LinkedHashMap<>(npcs);
                if (args[0].equalsIgnoreCase("remove")) {
                    updated.remove(id);
                    commit(updated);
                    despawn(id);
                    selections.values().removeIf(id::equals);
                    messages.send(sender, "removed");
                } else if (args[0].equalsIgnoreCase("skin")) {
                    if (npc.type() != EntityType.PLAYER) {
                        messages.send(sender, "skin-player-only");
                        return true;
                    }
                    String profileId = args[2].equalsIgnoreCase("clear") ? "" : SkinSources.profileId(args[2]);
                    if (profileId == null) {
                        messages.send(sender, "invalid-skin");
                        return true;
                    }
                    UUID skinUuid = SkinSources.playerUuid(profileId);
                    NpcDefinition changed = skinUuid == null ? npc.withSkin(profileId, "", false)
                            : npc.withSkinUuid(skinUuid);
                    updated.put(id, changed);
                    commit(updated);
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (entity instanceof Mannequin mannequin) {
                        applySkin(mannequin, changed);
                    }
                    messages.send(sender, "skin-updated");
                } else if (args[0].equalsIgnoreCase("skinfile")) {
                    if (npc.type() != EntityType.PLAYER) {
                        messages.send(sender, "skin-player-only");
                        return true;
                    }
                    if (!args[2].matches("[a-z0-9_-]{1,64}\\.png")
                            || (args.length == 4 && !args[3].equalsIgnoreCase("slim")
                                && !args[3].equalsIgnoreCase("classic"))) {
                        messages.send(sender, "invalid-skinfile");
                        return true;
                    }
                    String texture;
                    try {
                        texture = SkinSources.prepareFile(getDataFolder().toPath(), args[2]);
                    } catch (IOException exception) {
                        getLogger().log(Level.WARNING, "Unable to prepare skin file " + args[2], exception);
                        messages.send(sender, "skinfile-failed");
                        return true;
                    }
                    NpcDefinition changed = npc.withSkin("", texture,
                            args.length == 4 && args[3].equalsIgnoreCase("slim"));
                    updated.put(id, changed);
                    commit(updated);
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (entity instanceof Mannequin mannequin) {
                        applySkin(mannequin, changed);
                    }
                    messages.send(sender, "skinfile-updated");
                } else if (args[0].equalsIgnoreCase("hologram")) {
                    String text = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
                    if (text.equalsIgnoreCase("clear")) {
                        text = "";
                    }
                    NpcDefinition changed = npc.withHologram(text);
                    updated.put(id, changed);
                    commit(updated);
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (holograms() == null && !text.isBlank()) {
                        messages.send(sender, "hologram-saved");
                    } else if (entity instanceof LivingEntity living && !refreshHologram(changed, living)) {
                        messages.send(sender, "hologram-failed");
                    } else {
                        messages.send(sender, "hologram-updated");
                    }
                } else if (args[0].equalsIgnoreCase("rename")) {
                    String name = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                    if (name.isBlank()) {
                        messages.send(sender, "invalid-arguments");
                        return true;
                    }
                    if (npcs.values().stream().anyMatch(existing -> !existing.id().equals(id)
                            && existing.name().equalsIgnoreCase(name))) {
                        messages.send(sender, "duplicate-name");
                        return true;
                    }
                    updated.put(id, npc.withName(name));
                    commit(updated);
                    messages.send(sender, "renamed", "name", name);
                } else if (args[0].equalsIgnoreCase("display") || args[0].equalsIgnoreCase("namevisible")) {
                    String display = npc.displayName();
                    boolean visible = npc.nameVisible();
                    if (args[0].equalsIgnoreCase("display")) {
                        display = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                        if (display.equalsIgnoreCase("reset")) {
                            display = npc.name();
                        }
                    } else if (args[2].equalsIgnoreCase("on") || args[2].equalsIgnoreCase("off")) {
                        visible = args[2].equalsIgnoreCase("on");
                    } else {
                        messages.send(sender, "invalid-arguments");
                        return true;
                    }
                    NpcDefinition changed = npc.withDisplay(display, visible);
                    updated.put(id, changed);
                    commit(updated);
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (entity instanceof LivingEntity living) {
                        living.customName(messages.format(display));
                        living.setCustomNameVisible(visible);
                    }
                    if (args[0].equalsIgnoreCase("display")) {
                        messages.send(sender, "display-updated");
                    } else {
                        messages.send(sender, "visibility-updated", "value", visible ? "on" : "off");
                    }
                } else if (List.of("looknear", "lookfar", "lookoff").contains(subcommand)) {
                    if (args.length == 3 && !args[2].equalsIgnoreCase("on")
                            && !args[2].equalsIgnoreCase("off")) {
                        messages.send(sender, "invalid-arguments");
                        return true;
                    }
                    NpcDefinition.LookMode mode = subcommand.equals("lookoff")
                            || (args.length == 3 && args[2].equalsIgnoreCase("off"))
                            ? NpcDefinition.LookMode.OFF : subcommand.equals("looknear")
                            ? NpcDefinition.LookMode.NEAR : NpcDefinition.LookMode.FAR;
                    updated.put(id, npc.withLook(mode));
                    commit(updated);
                    messages.send(sender, "look-updated", "value", mode.name().toLowerCase(Locale.ROOT));
                } else if (args[0].equalsIgnoreCase("gear")) {
                    if (!(sender instanceof Player player)) {
                        messages.send(sender, "player-only");
                        return true;
                    }
                    EquipmentSlot slot = switch (args[2].toLowerCase(Locale.ROOT)) {
                        case "hand" -> EquipmentSlot.HAND;
                        case "offhand" -> EquipmentSlot.OFF_HAND;
                        case "head" -> EquipmentSlot.HEAD;
                        case "chest" -> EquipmentSlot.CHEST;
                        case "legs" -> EquipmentSlot.LEGS;
                        case "feet" -> EquipmentSlot.FEET;
                        default -> null;
                    };
                    if (slot == null) {
                        messages.send(sender, "gear-slot");
                        return true;
                    }
                    if (args.length == 4 && !args[3].equalsIgnoreCase("clear")) {
                        messages.send(sender, "invalid-arguments");
                        return true;
                    }
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (!(entity instanceof LivingEntity living) || living.getEquipment() == null
                            || !living.canUseEquipmentSlot(slot)) {
                        messages.send(sender, "gear-unavailable");
                        return true;
                    }
                    ItemStack item = player.getInventory().getItemInMainHand().clone();
                    Map<EquipmentSlot, ItemStack> items = new LinkedHashMap<>(npc.equipment());
                    if (args.length == 4 || item.getType().isAir()) {
                        items.remove(slot);
                        item = null;
                    } else {
                        items.put(slot, item);
                    }
                    updated.put(id, npc.withEquipment(items));
                    commit(updated);
                    living.getEquipment().setItem(slot, item);
                    messages.send(sender, "gear-updated");
                } else {
                    String action = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
                    if (action.equalsIgnoreCase("clear")) {
                        action = "";
                    } else if (action.startsWith("/")) {
                        action = action.substring(1);
                    }
                    updated.put(id, npc.withAction(action));
                    commit(updated);
                    messages.send(sender, "action-updated");
                }
                return true;
            }
        } catch (IOException exception) {
            getLogger().log(Level.SEVERE, "Failed to save NPC data.", exception);
            messages.send(sender, "save-failed");
            return true;
        }
        messages.send(sender, "invalid-arguments");
        return true;
    }

    private NpcDefinition lookup(CommandSender sender, String input) {
        List<NpcDefinition> matches = NpcSelection.matches(npcs, input);
        if (matches.size() != 1) {
            messages.send(sender, matches.isEmpty() ? "not-found" : "ambiguous");
            return null;
        }
        return matches.getFirst();
    }

    private String[] resolveArguments(CommandSender sender, String[] args, String subcommand) {
        boolean noValue = List.of("walk", "remove", "looknear", "lookfar", "lookoff").contains(subcommand);
        boolean look = subcommand.startsWith("look");
        boolean gearSlot = subcommand.equals("gear") && args.length == 3
                && List.of("hand", "offhand", "head", "chest", "legs", "feet")
                    .contains(args[1].toLowerCase(Locale.ROOT))
                && args[2].equalsIgnoreCase("clear");
        boolean explicit = args.length > 1 && !gearSlot && !(look && (args[1].equalsIgnoreCase("on")
                || args[1].equalsIgnoreCase("off")))
                && (noValue || args.length >= 3 && !NpcSelection.matches(npcs, args[1]).isEmpty()
                    || !(sender instanceof Player player && selections.containsKey(player.getUniqueId())));
        NpcDefinition npc;
        int valueStart;
        if (explicit) {
            npc = lookup(sender, args[1]);
            valueStart = 2;
        } else {
            UUID id = sender instanceof Player player ? selections.get(player.getUniqueId()) : null;
            npc = id == null ? null : npcs.get(id);
            if (npc == null) {
                messages.send(sender, "not-found");
            }
            valueStart = 1;
        }
        if (npc == null) {
            return null;
        }
        String[] result = new String[2 + args.length - valueStart];
        result[0] = subcommand;
        result[1] = npc.id().toString();
        System.arraycopy(args, valueStart, result, 2, args.length - valueStart);
        return result;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 0 || !sender.hasPermission("sinnernpc.admin")) {
            return List.of();
        }
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(List.of("create", "sel", "list", "menu", "listmenu", "walk", "remove", "action",
                    "hologram", "skin", "skinfile", "rename", "display", "namevisible", "looknear", "lookfar",
                    "lookoff", "gear"));
        } else if (args.length == 2 && !List.of("create", "list", "menu", "listmenu")
                .contains(args[0].toLowerCase(Locale.ROOT))) {
            npcs.values().stream().map(NpcDefinition::name).filter(name -> !name.contains(" "))
                    .distinct().forEach(options::add);
            if (args[0].equalsIgnoreCase("gear")) {
                options.addAll(List.of("hand", "offhand", "head", "chest", "legs", "feet"));
            } else if (args[0].equalsIgnoreCase("namevisible") || args[0].toLowerCase(Locale.ROOT).startsWith("look")) {
                options.addAll(List.of("on", "off"));
            }
        } else {
            return List.of();
        }
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
    }
}
