package dev.sinnernpc;

import com.destroystokyo.paper.profile.ProfileProperty;
import com.destroystokyo.paper.profile.PlayerProfile;
import dev.sinnernpc.api.NpcInteractEvent;
import dev.sinnernpc.hook.DecentHologramsHook;
import dev.sinnernpc.hook.Hook;
import dev.sinnernpc.hook.HookManager;
import dev.sinnernpc.hook.NpcHolograms;
import dev.sinnernpc.hook.PaperViewerSkins;
import dev.sinnernpc.hook.VaultHook;
import dev.sinnernpc.hook.ViewerSkins;
import dev.sinnermc.update.SinnerUpdateChecker;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.entity.LookAnchor;
import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import io.papermc.paper.event.player.PlayerUntrackEntityEvent;
import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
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
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.entity.ChestedHorse;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Bogged;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.Sittable;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Bee;
import org.bukkit.entity.Steerable;
import org.bukkit.entity.Strider;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Bat;
import org.bukkit.entity.Fox;
import org.bukkit.entity.Goat;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.Ocelot;
import org.bukkit.entity.PolarBear;
import org.bukkit.entity.Turtle;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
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
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.messaging.ChannelNotRegisteredException;
import org.bukkit.plugin.messaging.MessageTooLargeException;
import org.bukkit.profile.PlayerTextures;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

public final class SinnerNPCPlugin extends JavaPlugin implements Listener {
    private final HookManager hooks = new HookManager();
    private final Map<UUID, NpcDefinition> npcs = new LinkedHashMap<>();
    private final Map<UUID, UUID> spawned = new LinkedHashMap<>();
    private final Map<UUID, BukkitTask> walking = new LinkedHashMap<>();
    private final Map<UUID, UUID> navigationCarriers = new LinkedHashMap<>();
    private final Map<UUID, UUID> steeringMobs = new LinkedHashMap<>();
    private final Map<UUID, Patrol> patrols = new LinkedHashMap<>();
    private final Map<UUID, WanderState> wanderers = new LinkedHashMap<>();
    private final Map<UUID, UUID> selections = new LinkedHashMap<>();
    private final Map<UUID, UUID> skinRefreshes = new LinkedHashMap<>();
    private final Map<ViewerKey, ViewerState> viewerSkins = new LinkedHashMap<>();
    private NpcStore store;
    private NamespacedKey npcKey;
    private NpcMenu menu;
    private NpcEditMenu editor;
    private NpcMessages messages;

    private record ViewerKey(UUID npc, UUID viewer) { }

    private record ViewerState(String name, Set<ProfileProperty> properties, ResolvableProfile profile) { }

    private static final class Patrol {
        private int next;
        private int direction = 1;
        private NpcDefinition.Waypoint destination;
        private int remainingDelay;
        private boolean arrived;
        private List<Integer> guidedPath;
        private CommandSender guideSender;
    }

    private static final class WanderState {
        private Location lastSafe;
        private int cooldown;

        private WanderState(Location location) {
            lastSafe = location.clone();
        }
    }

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
        if (getServer().getMinecraftVersion().equals("26.3")) {
            try {
                hooks.register(new PaperViewerSkins());
            } catch (ReflectiveOperationException | LinkageError | SecurityException
                     | java.lang.reflect.InaccessibleObjectException exception) {
                getLogger().log(Level.WARNING, "Per-viewer skins are unavailable on this Paper build.", exception);
            }
        } else {
            getLogger().warning("Per-viewer skins require a supported Paper 26.3 build.");
        }
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getMessenger().registerOutgoingPluginChannel(this, "BungeeCord");
        menu = new NpcMenu(npcs, messages);
        getServer().getPluginManager().registerEvents(menu, this);
        editor = new NpcEditMenu(this, npcs, messages);
        getServer().getPluginManager().registerEvents(editor, this);
        for (NpcDefinition npc : npcs.values()) {
            spawnIfLoaded(npc);
        }
        getServer().getScheduler().runTaskTimer(this, this::updateLooking, 1L, 5L);
        getServer().getScheduler().runTaskTimer(this, this::updatePatrols, 1L, 1L);
        getServer().getScheduler().runTaskTimer(this, this::updateWandering, 1L, 1L);
        getServer().getScheduler().runTaskTimer(this, this::updateRiding, 1L, 1L);
        getServer().getScheduler().runTaskTimer(this, this::updateViewerSkins, 20L, 20L);
        SinnerUpdateChecker.check(this);
    }

    @Override
    public void onDisable() {
        for (UUID id : new ArrayList<>(spawned.keySet())) {
            despawn(id);
        }
        hooks.disableAll();
        getServer().getMessenger().unregisterOutgoingPluginChannel(this, "BungeeCord");
    }

    private void spawnIfLoaded(NpcDefinition npc) {
        if (!npc.spawned()) {
            return;
        }
        if (npc.viewerSkin() && viewerSkinHook() == null) {
            getLogger().warning("NPC " + npc.id() + " cannot spawn: per-viewer skins are unavailable.");
            return;
        }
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
            npc.flags().forEach((flag, enabled) -> applyFlag(living, flag, enabled));
            npc.properties().forEach((property, value) -> property.apply(living, value));
            if (npc.ageSettings() != null && living instanceof Ageable ageable) {
                ageable.setAge(npc.ageSettings().age());
                ageable.setAgeLock(npc.ageSettings().locked());
            }
            living.customName(npc.nameVisible() ? messages.format(npc.displayName()) : null);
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
        if (npc.wanderSettings() != null) {
            wanderers.put(npc.id(), new WanderState(living.getLocation()));
        } else if (!npc.waypoints().isEmpty()
                && !npc.flags().getOrDefault(NpcDefinition.Flag.GUIDE_ONLY, false)) {
            patrols.put(npc.id(), new Patrol());
        }
    }

    private void despawn(UUID id) {
        viewerSkins.keySet().removeIf(key -> key.npc().equals(id));
        skinRefreshes.remove(id);
        stopSteering(id);
        NpcHolograms holograms = holograms();
        if (holograms != null) {
            holograms.hide(id);
        }
        Patrol interrupted = patrols.remove(id);
        if (interrupted != null) {
            guideMessage(interrupted, "guide-stopped");
        }
        wanderers.remove(id);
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
            UUID entityId = spawned.get(id);
            Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
            if (entity instanceof Mob mob && mob.isValid()) {
                mob.getPathfinder().stopPathfinding();
                mob.setAI(false);
            }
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
        } else if (npc.signedSkin() != null) {
            mannequin.setProfile(ResolvableProfile.resolvableProfile()
                    .addProperty(new ProfileProperty("textures", npc.signedSkin().value(),
                            npc.signedSkin().signature())).build());
        } else if (npc.skinUuid() != null) {
            mannequin.setProfile(ResolvableProfile.resolvableProfile().uuid(npc.skinUuid()).build());
        } else {
            mannequin.setProfile(npc.skinName().isEmpty() ? Mannequin.defaultProfile()
                    : ResolvableProfile.resolvableProfile().name(npc.skinName()).build());
        }
    }

    private ViewerSkins viewerSkinHook() {
        Hook hook = hooks.get("PaperViewerSkins");
        return hook instanceof ViewerSkins skins && skins.available() ? skins : null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTrack(PlayerTrackEntityEvent event) {
        if (!(event.getEntity() instanceof Mannequin mannequin)) {
            return;
        }
        NpcDefinition npc = findNpc(mannequin);
        if (npc != null && npc.viewerSkin()) {
            UUID id = npc.id();
            Player viewer = event.getPlayer();
            getServer().getScheduler().runTask(this, () -> updateViewerSkin(id, mannequin, viewer, true));
        }
    }

    @EventHandler
    public void onUntrack(PlayerUntrackEntityEvent event) {
        NpcDefinition npc = findNpc(event.getEntity());
        if (npc != null) {
            viewerSkins.remove(new ViewerKey(npc.id(), event.getPlayer().getUniqueId()));
        }
    }

    private void updateViewerSkins() {
        for (NpcDefinition npc : npcs.values()) {
            if (!npc.viewerSkin()) {
                continue;
            }
            UUID entityId = spawned.get(npc.id());
            Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
            if (entity instanceof Mannequin mannequin) {
                for (Player viewer : mannequin.getTrackedBy()) {
                    updateViewerSkin(npc.id(), mannequin, viewer, false);
                    if (!mannequin.isValid()) {
                        break;
                    }
                }
            }
        }
    }

    private void updateViewerSkin(UUID id, Mannequin mannequin, Player viewer, boolean force) {
        NpcDefinition npc = npcs.get(id);
        if (npc == null || !npc.viewerSkin() || !mannequin.isValid() || !viewer.isOnline()
                || !mannequin.getUniqueId().equals(spawned.get(id)) || !mannequin.isTrackedBy(viewer)) {
            return;
        }
        ViewerSkins hook = viewerSkinHook();
        if (hook == null) {
            getLogger().severe("Per-viewer skin hook became unavailable; despawning NPC " + id);
            despawn(id);
            return;
        }
        ViewerKey key = new ViewerKey(id, viewer.getUniqueId());
        ViewerState state = new ViewerState(viewer.getName(),
                Set.copyOf(viewer.getPlayerProfile().getProperties()), mannequin.getProfile());
        if (!force && state.equals(viewerSkins.get(key))) {
            return;
        }
        try {
            hook.showOwnSkin(viewer, mannequin);
            viewerSkins.put(key, state);
        } catch (IllegalStateException exception) {
            getLogger().log(Level.SEVERE, "Unable to update viewer skin; despawning NPC " + id, exception);
            despawn(id);
        }
    }

    private void refreshViewerSkins(NpcDefinition npc, Mannequin mannequin, boolean restore) {
        viewerSkins.keySet().removeIf(key -> key.npc().equals(npc.id()));
        getServer().getScheduler().runTask(this, () -> {
            if (!mannequin.isValid() || !mannequin.getUniqueId().equals(spawned.get(npc.id()))) {
                return;
            }
            NpcDefinition current = npcs.get(npc.id());
            if (current == null || current.viewerSkin() == restore) {
                return;
            }
            for (Player viewer : mannequin.getTrackedBy()) {
                if (!restore) {
                    updateViewerSkin(npc.id(), mannequin, viewer, true);
                    if (!mannequin.isValid()) {
                        break;
                    }
                } else {
                    ViewerSkins hook = viewerSkinHook();
                    if (hook == null) {
                        getLogger().severe("Cannot restore NPC skin: per-viewer skin hook is unavailable.");
                        return;
                    }
                    try {
                        hook.restoreSkin(viewer, mannequin);
                    } catch (IllegalStateException exception) {
                        getLogger().log(Level.SEVERE, "Unable to restore NPC skin for viewer " + viewer.getName(), exception);
                    }
                }
            }
        });
    }

    private static void applyFlag(LivingEntity entity, NpcDefinition.Flag flag, boolean enabled) {
        switch (flag) {
            case GLOWING -> entity.setGlowing(enabled);
            case SILENT -> entity.setSilent(enabled);
            case COLLIDABLE -> entity.setCollidable(enabled);
            case RIDABLE, STEERABLE, GUIDE_ONLY -> { }
            case GRAVITY -> entity.setGravity(enabled);
            case SITTING -> ((Sittable) entity).setSitting(enabled);
            case SHEARED -> {
                if (entity instanceof Sheep sheep) {
                    sheep.setSheared(enabled);
                } else if (entity instanceof Bogged bogged) {
                    bogged.setSheared(enabled);
                } else {
                    throw new IllegalStateException("NPC entity does not support the sheared flag");
                }
            }
            case POWERED -> ((Creeper) entity).setPowered(enabled);
            case CHESTED -> ((ChestedHorse) entity).setCarryingChest(enabled);
            case ANGRY -> ((Wolf) entity).setAngry(enabled);
            case SADDLED -> ((Steerable) entity).setSaddle(enabled);
            case SHIVERING -> ((Strider) entity).setShivering(enabled);
            case NECTAR -> ((Bee) entity).setHasNectar(enabled);
            case STUNG -> ((Bee) entity).setHasStung(enabled);
            case GOAT_LEFT_HORN -> ((Goat) entity).setLeftHorn(enabled);
            case GOAT_RIGHT_HORN -> ((Goat) entity).setRightHorn(enabled);
            case GOAT_SCREAMING -> ((Goat) entity).setScreaming(enabled);
            case TURTLE_HAS_EGG -> ((Turtle) entity).setHasEgg(enabled);
            case OCELOT_TRUSTING -> ((Ocelot) entity).setTrusting(enabled);
            case BAT_AWAKE -> ((Bat) entity).setAwake(enabled);
            case FOX_CROUCHING -> ((Fox) entity).setCrouching(enabled);
            case FOX_SLEEPING -> ((Fox) entity).setSleeping(enabled);
            case POLAR_BEAR_STANDING -> ((PolarBear) entity).setStanding(enabled);
            case ZOMBIE_ARMS_RAISED -> ((Zombie) entity).setArmsRaised(enabled);
            case HOGLIN_ZOMBIFICATION_IMMUNE -> ((Hoglin) entity).setImmuneToZombification(enabled);
            case HOGLIN_HUNTABLE -> ((Hoglin) entity).setIsAbleToBeHunted(enabled);
            case ARMOR_STAND_VISIBLE -> ((ArmorStand) entity).setVisible(enabled);
            case ARMOR_STAND_ARMS -> ((ArmorStand) entity).setArms(enabled);
            case ARMOR_STAND_BASEPLATE -> ((ArmorStand) entity).setBasePlate(enabled);
            case ARMOR_STAND_SMALL -> ((ArmorStand) entity).setSmall(enabled);
            case ARMOR_STAND_MARKER -> ((ArmorStand) entity).setMarker(enabled);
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
            if (npc.flags().getOrDefault(NpcDefinition.Flag.RIDABLE, false)
                    && npc.flags().getOrDefault(NpcDefinition.Flag.STEERABLE, false)
                    && !living.getPassengers().isEmpty()) {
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

    private void updateRiding() {
        Set<UUID> inactive = new LinkedHashSet<>(steeringMobs.keySet());
        for (NpcDefinition npc : npcs.values()) {
            if (!npc.flags().getOrDefault(NpcDefinition.Flag.RIDABLE, false)
                    || !npc.flags().getOrDefault(NpcDefinition.Flag.STEERABLE, false)) {
                continue;
            }
            UUID entityId = spawned.get(npc.id());
            Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
            if (!(entity instanceof LivingEntity living) || !living.isValid()
                    || living.getPassengers().isEmpty()
                    || !(living.getPassengers().getFirst() instanceof Player rider)
                    || !rider.hasPermission("sinnernpc.ride")) {
                continue;
            }
            if (living instanceof Mob mob && !steeringMobs.containsKey(npc.id())) {
                Bukkit.getMobGoals().removeAllGoals(mob);
                mob.setAI(true);
                steeringMobs.put(npc.id(), entityId);
            }
            inactive.remove(npc.id());
            NpcNavigation.steer(living, rider);
        }
        inactive.forEach(this::stopSteering);
    }

    private void stopSteering(UUID id) {
        UUID entityId = steeringMobs.remove(id);
        Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
        if (entity instanceof Mob mob && mob.isValid() && !walking.containsKey(id)) {
            mob.setAI(false);
        }
    }

    private void walkPlayerNpc(UUID id, Mannequin mannequin, Location destination, CommandSender sender,
                               NpcDefinition.WanderSettings bounds, boolean loadedPath) {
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
                            navigationMessage(sender, "walk-unavailable", id);
                            return;
                        }
                        // Ground navigation cannot calculate a path until the new carrier settles.
                        if (!carrier.isOnGround() && !carrier.isInWater()) {
                            if (++attempts >= 40) {
                                stopWalking(id);
                                navigationMessage(sender, "walk-surface", id);
                            }
                            return;
                        }
                        if (!(bounds != null ? NpcNavigation.startWander(carrier, destination, bounds)
                                : loadedPath ? NpcNavigation.startComplete(carrier, destination)
                                : NpcNavigation.startPlayerCarrier(carrier, destination))) {
                            stopWalking(id);
                            if (bounds == null) {
                                navigationMessage(sender, "no-path", id);
                            }
                            return;
                        }
                        BukkitTask task = new BukkitRunnable() {
                            @Override
                            public void run() {
                                if (!carrier.isValid() || !mannequin.isValid()) {
                                    stopWalking(id);
                                    navigationMessage(sender, "walk-stopped", id);
                                    return;
                                }
                                Location next = carrier.getLocation();
                                if (loadedPath && !next.getWorld().isChunkLoaded(
                                        next.getBlockX() >> 4, next.getBlockZ() >> 4)) {
                                    stopWalking(id);
                                    getLogger().warning("NPC " + id + " pathfinder entered an unloaded chunk.");
                                    return;
                                }
                                if (bounds != null && !bounds.contains(next)) {
                                    wanderers.remove(id);
                                    stopWalking(id);
                                    getLogger().warning("NPC " + id + " pathfinder left its wander area; wandering stopped.");
                                    return;
                                }
                                NpcDefinition current = npcs.get(id);
                                if (current != null && current.lookMode() != NpcDefinition.LookMode.OFF) {
                                    Location facing = mannequin.getLocation();
                                    next.setYaw(facing.getYaw());
                                    next.setPitch(facing.getPitch());
                                }
                                if (!mannequin.teleport(next)) {
                                    getLogger().warning("Unable to move player NPC " + id + "; stopping navigation.");
                                    stopWalking(id);
                                    navigationMessage(sender, "walk-move-failed", id);
                                    return;
                                }
                                if (!carrier.getPathfinder().hasPath()) {
                                    stopWalking(id);
                                    if (mannequin.getLocation().distanceSquared(destination) > 4.0) {
                                        navigationMessage(sender, "walk-short", id);
                                    }
                                }
                            }
                        }.runTaskTimer(SinnerNPCPlugin.this, 1L, 1L);
                        cancel();
                        walking.put(id, task);
                        navigationMessage(sender, "walking", id);
                    } catch (RuntimeException exception) {
                        stopWalking(id);
                        navigationMessage(sender, "walk-start-failed", id);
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

    private void navigationMessage(CommandSender sender, String key, UUID id) {
        if (sender != null) {
            messages.send(sender, key);
        } else if (!key.equals("walking")) {
            getLogger().warning("NPC " + id + " route navigation: " + key);
        }
    }

    private boolean walkMob(UUID id, Mob mob, Location destination, NpcDefinition.WanderSettings bounds,
                            boolean completePath) {
        if (!(bounds != null ? NpcNavigation.startWander(mob, destination, bounds)
                : completePath ? NpcNavigation.startComplete(mob, destination)
                : NpcNavigation.start(mob, destination))) {
            return false;
        }
        try {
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
            return true;
        } catch (RuntimeException exception) {
            mob.getPathfinder().stopPathfinding();
            mob.setAI(false);
            throw exception;
        }
    }

    private void updatePatrols() {
        for (Map.Entry<UUID, Patrol> entry : new ArrayList<>(patrols.entrySet())) {
            UUID id = entry.getKey();
            Patrol state = entry.getValue();
            NpcDefinition npc = npcs.get(id);
            UUID entityId = spawned.get(id);
            Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
            if (npc == null || npc.waypoints().isEmpty() || !(entity instanceof LivingEntity living)
                    || !living.isValid()) {
                patrols.remove(id);
                guideMessage(state, "guide-failed");
                continue;
            }
            if (!living.getWorld().equals(npc.location().getWorld())) {
                getLogger().warning("NPC " + id + " left its route's world; route stopped.");
                patrols.remove(id);
                stopWalking(id);
                guideMessage(state, "guide-failed");
                continue;
            }
            if (!living.getPassengers().isEmpty()) {
                patrols.remove(id);
                stopWalking(id);
                getLogger().warning("NPC " + id + " has a passenger; route paused.");
                guideMessage(state, "guide-failed");
                continue;
            }
            if (walking.containsKey(id)) {
                if (state.guidedPath != null) {
                    UUID carrierId = navigationCarriers.get(id);
                    Entity carrier = carrierId == null ? null : Bukkit.getEntity(carrierId);
                    Mob navigator = carrier instanceof Mob mob ? mob : living instanceof Mob mob ? mob : null;
                    if (navigator != null && navigator.getPathfinder().hasPath()
                            && !NpcNavigation.pathInLoadedChunks(navigator.getPathfinder().getCurrentPath())) {
                        patrols.remove(id);
                        stopWalking(id);
                        guideMessage(state, "guide-unloaded");
                    }
                }
                continue;
            }
            if (state.destination != null
                    && living.getLocation().distanceSquared(state.destination.location()) > 4.0) {
                getLogger().warning("NPC " + id + " did not reach its waypoint; route stopped.");
                patrols.remove(id);
                guideMessage(state, "guide-failed");
                continue;
            }
            if (state.destination != null && !state.arrived) {
                state.remainingDelay = state.destination.delayTicks();
                state.arrived = true;
            }
            if (state.remainingDelay > 0) {
                state.remainingDelay--;
                continue;
            }
            if (state.guidedPath != null && state.next >= state.guidedPath.size()) {
                patrols.remove(id);
                guideMessage(state, "guide-arrived");
                continue;
            }
            NpcDefinition.Waypoint waypoint;
            if (state.guidedPath != null) {
                waypoint = npc.waypoints().get(state.guidedPath.get(state.next++));
            } else {
                waypoint = npc.waypoints().get(state.next);
                int count = npc.waypoints().size();
                if (npc.reverseRoute() && count > 1) {
                    int next = state.next + state.direction;
                    if (next >= count || next < 0) {
                        state.direction = -state.direction;
                        next = state.next + state.direction;
                    }
                    state.next = next;
                } else {
                    state.next = (state.next + 1) % count;
                }
            }
            state.destination = waypoint;
            state.arrived = false;
            Location destination = waypoint.location();
            if (state.guidedPath != null && !destination.getWorld().isChunkLoaded(
                    destination.getBlockX() >> 4, destination.getBlockZ() >> 4)) {
                patrols.remove(id);
                guideMessage(state, "guide-unloaded");
                continue;
            }
            if (living.getLocation().distanceSquared(destination) <= 1.0) {
                continue;
            }
            try {
                if (living instanceof Mannequin mannequin && npc.type() == EntityType.PLAYER) {
                    walkPlayerNpc(id, mannequin, destination, null, null, state.guidedPath != null);
                } else if (!(living instanceof Mob mob)
                        || !walkMob(id, mob, destination, null, state.guidedPath != null)) {
                    getLogger().warning("NPC " + id + " cannot navigate to its waypoint; route stopped.");
                    patrols.remove(id);
                    guideMessage(state, "guide-failed");
                }
            } catch (RuntimeException exception) {
                patrols.remove(id);
                stopWalking(id);
                getLogger().log(Level.WARNING, "NPC " + id + " route failed.", exception);
                guideMessage(state, "guide-failed");
            }
        }
    }

    private void guideMessage(Patrol state, String key) {
        if (state.guideSender != null) {
            messages.send(state.guideSender, key);
        }
    }

    private void updateWandering() {
        for (Map.Entry<UUID, WanderState> entry : new ArrayList<>(wanderers.entrySet())) {
            UUID id = entry.getKey();
            NpcDefinition npc = npcs.get(id);
            NpcDefinition.WanderSettings bounds = npc == null ? null : npc.wanderSettings();
            UUID entityId = spawned.get(id);
            Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
            if (bounds == null || !(entity instanceof LivingEntity living) || !living.isValid()) {
                wanderers.remove(id);
                stopWalking(id);
                continue;
            }
            if (!living.getPassengers().isEmpty()) {
                wanderers.remove(id);
                stopWalking(id);
                getLogger().warning("NPC " + id + " has a passenger; wandering paused.");
                continue;
            }
            WanderState state = entry.getValue();
            Location current = living.getLocation();
            if (!bounds.contains(current)) {
                stopWalking(id);
                wanderers.remove(id);
                living.setVelocity(new Vector());
                if (!state.lastSafe.getWorld().isChunkLoaded(
                        state.lastSafe.getBlockX() >> 4, state.lastSafe.getBlockZ() >> 4)
                        || !living.teleport(state.lastSafe)) {
                    getLogger().severe("NPC " + id + " left its wander area and could not be returned.");
                } else {
                    getLogger().warning("NPC " + id + " left its wander area; wandering stopped.");
                }
                continue;
            }
            state.lastSafe = current.clone();
            UUID carrierId = navigationCarriers.get(id);
            Entity carrier = carrierId == null ? null : Bukkit.getEntity(carrierId);
            if (carrier != null && !bounds.contains(carrier.getLocation())) {
                stopWalking(id);
                wanderers.remove(id);
                getLogger().warning("NPC " + id + " pathfinder left its wander area; wandering stopped.");
                continue;
            }
            Mob navigator = carrier instanceof Mob mob ? mob : living instanceof Mob mob ? mob : null;
            if (walking.containsKey(id)) {
                if (navigator != null && navigator.getPathfinder().hasPath()
                        && !NpcNavigation.pathWithinBounds(navigator.getPathfinder().getCurrentPath(), bounds)) {
                    stopWalking(id);
                    getLogger().warning("NPC " + id + " path left its wander area; navigation stopped.");
                }
                continue;
            }
            if (state.cooldown-- > 0) {
                continue;
            }
            state.cooldown = 100;
            ThreadLocalRandom random = ThreadLocalRandom.current();
            double angle = random.nextDouble(Math.PI * 2);
            double distance = Math.sqrt(random.nextDouble()) * bounds.radius() * 0.8;
            Location destination = new Location(current.getWorld(),
                    bounds.anchor().getX() + Math.cos(angle) * distance, current.getY(),
                    bounds.anchor().getZ() + Math.sin(angle) * distance);
            if (!destination.getWorld().isChunkLoaded(destination.getBlockX() >> 4, destination.getBlockZ() >> 4)) {
                continue;
            }
            try {
                if (living instanceof Mannequin mannequin && npc.type() == EntityType.PLAYER) {
                    walkPlayerNpc(id, mannequin, destination, null, bounds, false);
                } else if (living instanceof Mob mob) {
                    walkMob(id, mob, destination, bounds, false);
                }
            } catch (RuntimeException exception) {
                wanderers.remove(id);
                stopWalking(id);
                getLogger().log(Level.WARNING, "NPC " + id + " wandering failed.", exception);
            }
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
            } else {
                UUID entityId = spawned.get(npc.id());
                Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                if (entity != null && entity.getWorld().equals(event.getWorld())
                        && (entity.getLocation().getBlockX() >> 4) == event.getChunk().getX()
                        && (entity.getLocation().getBlockZ() >> 4) == event.getChunk().getZ()) {
                    despawn(npc.id());
                    getServer().getScheduler().runTask(this, () -> {
                        NpcDefinition current = npcs.get(npc.id());
                        if (current != null) {
                            spawnIfLoaded(current);
                        }
                    });
                }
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
        if (event.getHand() == EquipmentSlot.HAND) {
            Player player = event.getPlayer();
            NpcInteractEvent npcEvent = new NpcInteractEvent(npc.id(), npc.name(), player, event.getHand());
            getServer().getPluginManager().callEvent(npcEvent);
            if (npcEvent.isCancelled()) {
                return;
            }
            npc = npcs.get(npc.id());
            if (npc == null || !event.getRightClicked().getUniqueId().equals(spawned.get(npc.id()))) {
                return;
            }
            if (npc.flags().getOrDefault(NpcDefinition.Flag.RIDABLE, false) && !player.isSneaking()
                    && event.getRightClicked().getUniqueId().equals(spawned.get(npc.id()))) {
                if (!player.hasPermission("sinnernpc.ride")) {
                    messages.send(player, "ride-no-permission");
                } else if (player.isInsideVehicle() || !event.getRightClicked().getPassengers().isEmpty()) {
                    messages.send(player, "ride-occupied");
                } else if (!event.getRightClicked().addPassenger(player)) {
                    messages.send(player, "ride-failed");
                } else {
                    patrols.remove(npc.id());
                    wanderers.remove(npc.id());
                    stopWalking(npc.id());
                    messages.send(player, "ride-mounted");
                }
            } else if (!npc.targetServer().isEmpty()) {
                try {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    DataOutputStream output = new DataOutputStream(bytes);
                    output.writeUTF("Connect");
                    output.writeUTF(npc.targetServer());
                    player.sendPluginMessage(this, "BungeeCord", bytes.toByteArray());
                } catch (IOException | IllegalArgumentException | IllegalStateException
                         | ChannelNotRegisteredException | MessageTooLargeException exception) {
                    getLogger().log(Level.WARNING, "Unable to send proxy transfer request for NPC " + npc.id(), exception);
                    messages.send(player, "server-transfer-failed");
                }
            } else if (!npc.clickCommand().isBlank()) {
                String command = npc.clickCommand().replace("%player%", player.getName());
                if (!player.performCommand(command)) {
                    messages.send(player, "action-failed");
                }
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        selections.remove(event.getPlayer().getUniqueId());
        viewerSkins.keySet().removeIf(key -> key.viewer().equals(event.getPlayer().getUniqueId()));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            messages.send(sender, "help");
            return true;
        }
        if (args[0].equalsIgnoreCase("migrate")) {
            migrateCitizens(sender, args);
            return true;
        }
        if (args[0].equalsIgnoreCase("edit")) {
            if (!(sender instanceof Player player)) {
                messages.send(sender, "player-only");
                return true;
            }
            NpcDefinition npc;
            if (args.length > 1) {
                npc = lookup(sender, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
            } else {
                UUID selected = selections.get(player.getUniqueId());
                npc = selected == null ? null : npcs.get(selected);
                if (npc == null) {
                    messages.send(sender, "not-found");
                }
            }
            if (npc != null) {
                selections.put(player.getUniqueId(), npc.id());
                editor.open(player, npc.id());
            }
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
            if (List.of("walk", "route", "guide", "wander", "spawn", "despawn", "tp", "tphere", "center", "server", "flag", "property", "copy", "type", "remove", "skin", "viewerskin", "skinfile", "skinrefresh", "hologram", "action", "display", "rename", "age",
                    "namevisible", "looknear", "lookfar", "lookoff", "gear").contains(subcommand)) {
                args = resolveArguments(sender, args, subcommand);
                if (args == null) {
                    return true;
                }
            }
            if ((args[0].equalsIgnoreCase("walk") && args.length == 2)
                    || (args[0].equalsIgnoreCase("remove") && args.length == 2)
                    || (List.of("spawn", "despawn").contains(subcommand) && args.length == 2)
                    || (List.of("tp", "tphere").contains(subcommand) && args.length == 2)
                    || (subcommand.equals("center") && args.length == 2)
                    || (subcommand.equals("server") && args.length == 3)
                    || (args[0].equalsIgnoreCase("skin") && args.length == 3)
                    || (subcommand.equals("viewerskin") && args.length == 3)
                    || (args[0].equalsIgnoreCase("skinfile") && args.length >= 3 && args.length <= 4)
                    || (args[0].equalsIgnoreCase("skinrefresh") && args.length == 2)
                    || (args[0].equalsIgnoreCase("hologram") && args.length >= 3)
                    || (args[0].equalsIgnoreCase("action") && args.length >= 3)
                    || (args[0].equalsIgnoreCase("display") && args.length >= 3)
                    || (args[0].equalsIgnoreCase("rename") && args.length >= 3)
                    || (args[0].equalsIgnoreCase("namevisible") && args.length == 3)
                    || (args[0].equalsIgnoreCase("age") && args.length == 4)
                    || (args[0].equalsIgnoreCase("age") && args.length == 3 && args[2].equalsIgnoreCase("clear"))
                    || (args[0].equalsIgnoreCase("type") && args.length == 3)
                    || (args[0].equalsIgnoreCase("flag") && args.length == 4)
                    || (args[0].equalsIgnoreCase("property") && (args.length == 4
                        || args.length == 3 && args[2].equalsIgnoreCase("list")))
                    || (args[0].equalsIgnoreCase("copy") && args.length >= 3)
                    || (args[0].equalsIgnoreCase("route") && args.length >= 3 && args.length <= 4)
                    || (args[0].equalsIgnoreCase("guide") && args.length >= 3 && args.length <= 5)
                    || (args[0].equalsIgnoreCase("wander") && args.length >= 3 && args.length <= 4)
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
                    if (!living.getPassengers().isEmpty()) {
                        messages.send(sender, "navigation-passengers");
                        return true;
                    }
                    if (!living.getWorld().equals(player.getWorld())) {
                        messages.send(sender, "world-mismatch");
                        return true;
                    }
                    patrols.remove(id);
                    wanderers.remove(id);
                    stopWalking(id);
                    if (npc.type() == EntityType.PLAYER && living instanceof Mannequin mannequin) {
                        walkPlayerNpc(id, mannequin, player.getLocation(), sender, null, false);
                        return true;
                    }
                    if (!(living instanceof Mob mob)) {
                        messages.send(sender, "cannot-navigate");
                        return true;
                    }
                    if (!walkMob(id, mob, player.getLocation(), null, false)) {
                        messages.send(sender, "no-path");
                        return true;
                    }
                    messages.send(sender, "walking");
                    return true;
                }
                if (args[0].equalsIgnoreCase("tp")) {
                    if (!(sender instanceof Player player)) {
                        messages.send(sender, "player-only");
                        return true;
                    }
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    Location destination = entity == null ? npc.location() : entity.getLocation();
                    if (player.teleport(destination)) {
                        messages.send(sender, "teleported-to-npc");
                    } else {
                        messages.send(sender, "teleport-failed");
                    }
                    return true;
                }
                Map<UUID, NpcDefinition> updated = new LinkedHashMap<>(npcs);
                if (args[0].equalsIgnoreCase("remove")) {
                    updated.remove(id);
                    commit(updated);
                    despawn(id);
                    selections.values().removeIf(id::equals);
                    messages.send(sender, "removed");
                } else if (args[0].equalsIgnoreCase("copy")) {
                    String name = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                    if (name.isBlank()) {
                        messages.send(sender, "invalid-arguments");
                        return true;
                    }
                    if (npcs.values().stream().anyMatch(existing -> existing.name().equalsIgnoreCase(name))) {
                        messages.send(sender, "duplicate-name");
                        return true;
                    }
                    NpcDefinition copied = npc.copy(UUID.randomUUID(), name);
                    updated.put(copied.id(), copied);
                    try {
                        spawnIfLoaded(copied);
                    } catch (RuntimeException exception) {
                        despawn(copied.id());
                        getLogger().log(Level.WARNING, "Unable to spawn copied NPC " + copied.id(), exception);
                        messages.send(sender, "spawn-failed");
                        return true;
                    }
                    try {
                        commit(updated);
                    } catch (IOException exception) {
                        despawn(copied.id());
                        throw exception;
                    }
                    if (sender instanceof Player player) {
                        selections.put(player.getUniqueId(), copied.id());
                    }
                    messages.send(sender, "copied", "name", copied.name(), "id", copied.id().toString());
                } else if (args[0].equalsIgnoreCase("spawn") || args[0].equalsIgnoreCase("despawn")) {
                    boolean shouldSpawn = args[0].equalsIgnoreCase("spawn");
                    NpcDefinition changed = npc.withSpawned(shouldSpawn);
                    updated.put(id, changed);
                    commit(updated);
                    if (shouldSpawn) {
                        try {
                            spawnIfLoaded(changed);
                        } catch (RuntimeException exception) {
                            getLogger().log(Level.WARNING, "Unable to spawn NPC " + id, exception);
                            messages.send(sender, "changed-spawn-failed");
                            return true;
                        }
                        messages.send(sender, "npc-spawn-enabled");
                    } else {
                        despawn(id);
                        messages.send(sender, "npc-despawned");
                    }
                } else if (args[0].equalsIgnoreCase("type")) {
                    EntityType type;
                    try {
                        type = EntityType.valueOf(args[2].toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException exception) {
                        messages.send(sender, "unknown-type");
                        return true;
                    }
                    if (type != EntityType.PLAYER && (!type.isAlive() || !type.isSpawnable())) {
                        messages.send(sender, "invalid-type");
                        return true;
                    }
                    if (type != EntityType.PLAYER && (npc.viewerSkin() || !npc.skinName().isEmpty() || !npc.skinTexture().isEmpty()
                            || npc.skinUuid() != null || npc.signedSkin() != null)) {
                        messages.send(sender, "type-clear-skin");
                        return true;
                    }
                    if (npc.ageSettings() != null && !NpcDefinition.supportsAge(type)) {
                        messages.send(sender, "type-clear-age");
                        return true;
                    }
                    if (!npc.waypoints().isEmpty() && !NpcDefinition.supportsNavigation(type)) {
                        messages.send(sender, "type-clear-route");
                        return true;
                    }
                    if (npc.wanderSettings() != null && !NpcDefinition.supportsNavigation(type)) {
                        messages.send(sender, "type-clear-wander");
                        return true;
                    }
                    if (npc.flags().entrySet().stream()
                            .anyMatch(entry -> entry.getValue() && !entry.getKey().supports(type))) {
                        messages.send(sender, "type-clear-flags");
                        return true;
                    }
                    if (npc.properties().keySet().stream().anyMatch(property -> !property.supports(type))) {
                        messages.send(sender, "type-clear-properties");
                        return true;
                    }
                    Map<NpcDefinition.Flag, Boolean> compatibleFlags = new LinkedHashMap<>(npc.flags());
                    compatibleFlags.keySet().removeIf(flag -> !flag.supports(type));
                    NpcDefinition changed = npc.withType(type).withFlags(compatibleFlags);
                    updated.put(id, changed);
                    commit(updated);
                    despawn(id);
                    try {
                        spawnIfLoaded(changed);
                    } catch (RuntimeException exception) {
                        getLogger().log(Level.WARNING, "Unable to spawn NPC " + id + " as " + type, exception);
                        messages.send(sender, "changed-spawn-failed");
                        return true;
                    }
                    messages.send(sender, "type-updated", "type", type.name());
                } else if (subcommand.equals("tphere") || subcommand.equals("center")) {
                    if (subcommand.equals("tphere") && !(sender instanceof Player)) {
                        messages.send(sender, "player-only");
                        return true;
                    }
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (subcommand.equals("center") && entity != null && !entity.getPassengers().isEmpty()) {
                        messages.send(sender, "navigation-passengers");
                        return true;
                    }
                    Location destination = subcommand.equals("tphere")
                            ? ((Player) sender).getLocation().clone()
                            : (entity == null ? npc.location() : entity.getLocation()).clone();
                    if (subcommand.equals("center")) {
                        destination.setX(destination.getBlockX() + 0.5);
                        destination.setZ(destination.getBlockZ() + 0.5);
                    }
                    if (npc.wanderSettings() != null && !npc.wanderSettings().contains(destination)) {
                        messages.send(sender, "move-wander-outside");
                        return true;
                    }
                    if (!npc.waypoints().isEmpty() && !destination.getWorld().equals(npc.location().getWorld())) {
                        messages.send(sender, "move-route-world");
                        return true;
                    }
                    NpcDefinition changed = npc.withLocation(destination);
                    updated.put(id, changed);
                    commit(updated);
                    despawn(id);
                    try {
                        spawnIfLoaded(changed);
                    } catch (RuntimeException exception) {
                        getLogger().log(Level.WARNING, "Unable to spawn moved NPC " + id, exception);
                        messages.send(sender, "changed-spawn-failed");
                        return true;
                    }
                    messages.send(sender, subcommand.equals("center") ? "npc-centered" : "npc-moved");
                } else if (subcommand.equals("server")) {
                    String server = args[2].equalsIgnoreCase("clear") ? "" : args[2];
                    if (!server.isEmpty() && !server.matches("[A-Za-z0-9_.-]{1,128}")) {
                        messages.send(sender, "server-invalid");
                        return true;
                    }
                    updated.put(id, npc.withTargetServer(server));
                    commit(updated);
                    messages.send(sender, server.isEmpty() ? "server-cleared" : "server-updated", "server", server);
                } else if (args[0].equalsIgnoreCase("flag")) {
                    NpcDefinition.Flag flag;
                    try {
                        flag = NpcDefinition.Flag.valueOf(args[2].toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException exception) {
                        messages.send(sender, "flag-usage");
                        return true;
                    }
                    if (!args[3].equalsIgnoreCase("on") && !args[3].equalsIgnoreCase("off")) {
                        messages.send(sender, "flag-usage");
                        return true;
                    }
                    if (!flag.supports(npc.type())) {
                        messages.send(sender, "flag-incompatible");
                        return true;
                    }
                    boolean enabled = args[3].equalsIgnoreCase("on");
                    Map<NpcDefinition.Flag, Boolean> flags = new LinkedHashMap<>(npc.flags());
                    flags.put(flag, enabled);
                    updated.put(id, npc.withFlags(flags));
                    commit(updated);
                    Patrol patrol = patrols.get(id);
                    if (flag == NpcDefinition.Flag.GUIDE_ONLY && enabled
                            && patrol != null && patrol.guidedPath == null) {
                        patrols.remove(id);
                        stopWalking(id);
                    }
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (entity instanceof LivingEntity living) {
                        try {
                            applyFlag(living, flag, enabled);
                        } catch (RuntimeException exception) {
                            getLogger().log(Level.WARNING, "Unable to apply NPC flag " + flag + " to " + id, exception);
                            messages.send(sender, "flag-apply-failed");
                            return true;
                        }
                    }
                    messages.send(sender, "flag-updated");
                } else if (args[0].equalsIgnoreCase("property")) {
                    if (args.length == 3 && args[2].equalsIgnoreCase("list")) {
                        messages.send(sender, "property-list", "count", Integer.toString(npc.properties().size()));
                        npc.properties().forEach((property, value) -> messages.send(sender, "property-entry",
                                "property", property.name().toLowerCase(Locale.ROOT), "value", value));
                        return true;
                    }
                    NpcMobProperty property;
                    try {
                        property = NpcMobProperty.valueOf(args[2].toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException exception) {
                        messages.send(sender, "property-usage");
                        return true;
                    }
                    if (!property.supports(npc.type())) {
                        messages.send(sender, "property-incompatible");
                        return true;
                    }
                    boolean clear = args[3].equalsIgnoreCase("clear");
                    if (!clear && !property.valid(args[3])) {
                        messages.send(sender, "property-invalid");
                        return true;
                    }
                    Map<NpcMobProperty, String> properties = new LinkedHashMap<>(npc.properties());
                    if (clear) {
                        properties.remove(property);
                    } else {
                        properties.put(property, args[3].toLowerCase(Locale.ROOT));
                    }
                    updated.put(id, npc.withProperties(properties));
                    commit(updated);
                    if (clear) {
                        messages.send(sender, "property-cleared");
                        return true;
                    }
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (entity instanceof LivingEntity living) {
                        try {
                            property.apply(living, args[3]);
                        } catch (RuntimeException exception) {
                            getLogger().log(Level.WARNING, "Unable to apply NPC property " + property + " to " + id, exception);
                            messages.send(sender, "property-apply-failed");
                            return true;
                        }
                    }
                    messages.send(sender, "property-updated");
                } else if (args[0].equalsIgnoreCase("guide")) {
                    guide(sender, npc, args);
                } else if (args[0].equalsIgnoreCase("wander")) {
                    if (!NpcDefinition.supportsNavigation(npc.type())) {
                        messages.send(sender, "cannot-navigate");
                        return true;
                    }
                    if (args[2].equalsIgnoreCase("here") && args.length == 4) {
                        if (!(sender instanceof Player player)) {
                            messages.send(sender, "player-only");
                            return true;
                        }
                        int radius;
                        try {
                            radius = Integer.parseInt(args[3]);
                        } catch (NumberFormatException exception) {
                            messages.send(sender, "wander-usage");
                            return true;
                        }
                        if (radius < 1 || radius > 32 || !player.getWorld().equals(npc.location().getWorld())) {
                            messages.send(sender, "wander-usage");
                            return true;
                        }
                        NpcDefinition.WanderSettings bounds =
                                new NpcDefinition.WanderSettings(player.getLocation(), radius);
                        UUID entityId = spawned.get(id);
                        Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                        if (entity != null && !entity.getPassengers().isEmpty()) {
                            messages.send(sender, "navigation-passengers");
                            return true;
                        }
                        if (!bounds.contains(npc.location()) || entity != null && !bounds.contains(entity.getLocation())) {
                            messages.send(sender, "wander-outside");
                            return true;
                        }
                        updated.put(id, npc.withWander(bounds));
                        commit(updated);
                        patrols.remove(id);
                        stopWalking(id);
                        if (entity instanceof LivingEntity living && living.isValid()) {
                            wanderers.put(id, new WanderState(living.getLocation()));
                        }
                        messages.send(sender, "wander-configured", "radius", Integer.toString(radius));
                    } else if (args[2].equalsIgnoreCase("stop") && args.length == 3) {
                        updated.put(id, npc.withWander(null));
                        commit(updated);
                        if (wanderers.remove(id) != null) {
                            stopWalking(id);
                        }
                        messages.send(sender, "wander-stopped");
                    } else if (args[2].equalsIgnoreCase("start") && args.length == 3) {
                        UUID entityId = spawned.get(id);
                        Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                        if (npc.wanderSettings() == null || !(entity instanceof LivingEntity living)
                                || !living.isValid() || !npc.wanderSettings().contains(living.getLocation())) {
                            messages.send(sender, "wander-unavailable");
                            return true;
                        }
                        if (!living.getPassengers().isEmpty()) {
                            messages.send(sender, "navigation-passengers");
                            return true;
                        }
                        patrols.remove(id);
                        stopWalking(id);
                        wanderers.put(id, new WanderState(living.getLocation()));
                        messages.send(sender, "wander-started");
                    } else {
                        messages.send(sender, "wander-usage");
                    }
                } else if (args[0].equalsIgnoreCase("route")) {
                    if (!NpcDefinition.supportsNavigation(npc.type())) {
                        messages.send(sender, "cannot-navigate");
                        return true;
                    }
                    if (args[2].equalsIgnoreCase("add")) {
                        if (!(sender instanceof Player player)) {
                            messages.send(sender, "player-only");
                            return true;
                        }
                        Location point = player.getLocation().clone();
                        if (!point.getWorld().equals(npc.location().getWorld())) {
                            messages.send(sender, "world-mismatch");
                            return true;
                        }
                        if (npc.waypoints().size() >= 128) {
                            messages.send(sender, "route-limit");
                            return true;
                        }
                        int delay = 0;
                        if (args.length == 4) {
                            try {
                                delay = Integer.parseInt(args[3]);
                            } catch (NumberFormatException exception) {
                                messages.send(sender, "route-delay");
                                return true;
                            }
                            if (delay < 0 || delay > 1_728_000) {
                                messages.send(sender, "route-delay");
                                return true;
                            }
                        }
                        List<NpcDefinition.Waypoint> points = new ArrayList<>(npc.waypoints());
                        points.add(new NpcDefinition.Waypoint(point, delay));
                        updated.put(id, npc.withWaypoints(points));
                        commit(updated);
                        wanderers.remove(id);
                        stopWalking(id);
                        if (spawned.containsKey(id)) {
                            patrols.put(id, new Patrol());
                        }
                        messages.send(sender, "route-added", "count", Integer.toString(points.size()));
                    } else if (args[2].equalsIgnoreCase("list") && args.length == 3) {
                        messages.send(sender, "route-list", "count", Integer.toString(npc.waypoints().size()),
                                "mode", npc.reverseRoute() ? "reverse" : "loop");
                        for (int i = 0; i < npc.waypoints().size(); i++) {
                            NpcDefinition.Waypoint waypoint = npc.waypoints().get(i);
                            Location point = waypoint.location();
                            messages.send(sender, "route-entry", "index", Integer.toString(i + 1),
                                    "x", Double.toString(point.getX()), "y", Double.toString(point.getY()),
                                    "z", Double.toString(point.getZ()),
                                    "delay", Integer.toString(waypoint.delayTicks()));
                        }
                    } else if (args[2].equalsIgnoreCase("remove") && args.length == 4) {
                        int index;
                        try {
                            index = Integer.parseInt(args[3]) - 1;
                        } catch (NumberFormatException exception) {
                            messages.send(sender, "route-invalid-index");
                            return true;
                        }
                        if (index < 0 || index >= npc.waypoints().size()) {
                            messages.send(sender, "route-invalid-index");
                            return true;
                        }
                        List<NpcDefinition.Waypoint> points = NpcGuideGraph.remove(npc.waypoints(), index);
                        boolean active = patrols.containsKey(id);
                        boolean guided = active && patrols.get(id).guidedPath != null;
                        updated.put(id, npc.withWaypoints(points));
                        commit(updated);
                        if (active) {
                            stopWalking(id);
                            if (points.isEmpty() || guided) {
                                patrols.remove(id);
                            } else {
                                patrols.put(id, new Patrol());
                            }
                        }
                        messages.send(sender, "route-removed");
                    } else if (args[2].equalsIgnoreCase("mode") && args.length == 4
                            && (args[3].equalsIgnoreCase("loop") || args[3].equalsIgnoreCase("reverse"))) {
                        boolean active = patrols.containsKey(id);
                        updated.put(id, npc.withRouteReverse(args[3].equalsIgnoreCase("reverse")));
                        commit(updated);
                        if (active) {
                            stopWalking(id);
                            patrols.put(id, new Patrol());
                        }
                        messages.send(sender, "route-mode");
                    } else if (args[2].equalsIgnoreCase("clear") && args.length == 3) {
                        updated.put(id, npc.withWaypoints(List.of()));
                        commit(updated);
                        patrols.remove(id);
                        stopWalking(id);
                        messages.send(sender, "route-cleared");
                    } else if (args[2].equalsIgnoreCase("stop") && args.length == 3) {
                        patrols.remove(id);
                        stopWalking(id);
                        messages.send(sender, "route-stopped");
                    } else if (args[2].equalsIgnoreCase("start") && args.length == 3) {
                        if (npc.waypoints().isEmpty() || !spawned.containsKey(id)) {
                            messages.send(sender, "route-unavailable");
                            return true;
                        }
                        wanderers.remove(id);
                        stopWalking(id);
                        patrols.put(id, new Patrol());
                        messages.send(sender, "route-started");
                    } else {
                        messages.send(sender, "route-usage");
                    }
                } else if (args[0].equalsIgnoreCase("age")) {
                    if (!NpcDefinition.supportsAge(npc.type())) {
                        messages.send(sender, "age-unavailable");
                        return true;
                    }
                    if (args.length == 3) {
                        updated.put(id, npc.withAge(null));
                        commit(updated);
                        messages.send(sender, "age-cleared");
                        return true;
                    }
                    int age;
                    try {
                        age = Integer.parseInt(args[2]);
                    } catch (NumberFormatException exception) {
                        messages.send(sender, "age-usage");
                        return true;
                    }
                    if (!args[3].equalsIgnoreCase("locked") && !args[3].equalsIgnoreCase("unlocked")) {
                        messages.send(sender, "age-usage");
                        return true;
                    }
                    NpcDefinition changed = npc.withAge(new NpcDefinition.AgeSettings(age,
                            args[3].equalsIgnoreCase("locked")));
                    updated.put(id, changed);
                    commit(updated);
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (entity instanceof Ageable ageable) {
                        ageable.setAge(changed.ageSettings().age());
                        ageable.setAgeLock(changed.ageSettings().locked());
                    }
                    messages.send(sender, "age-updated");
                } else if (subcommand.equals("viewerskin")) {
                    if (npc.type() != EntityType.PLAYER) {
                        messages.send(sender, "skin-player-only");
                        return true;
                    }
                    if (!args[2].equalsIgnoreCase("on") && !args[2].equalsIgnoreCase("off")) {
                        messages.send(sender, "invalid-arguments");
                        return true;
                    }
                    boolean enabled = args[2].equalsIgnoreCase("on");
                    if (enabled && viewerSkinHook() == null) {
                        messages.send(sender, "viewer-skin-unavailable");
                        return true;
                    }
                    NpcDefinition changed = npc.withViewerSkin(enabled);
                    skinRefreshes.remove(id);
                    updated.put(id, changed);
                    commit(updated);
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (entity instanceof Mannequin mannequin) {
                        refreshViewerSkins(changed, mannequin, !enabled);
                    } else {
                        try {
                            spawnIfLoaded(changed);
                        } catch (RuntimeException exception) {
                            getLogger().log(Level.WARNING, "Unable to spawn NPC " + id + " after changing viewer skin mode", exception);
                            messages.send(sender, "changed-spawn-failed");
                            return true;
                        }
                    }
                    messages.send(sender, "viewer-skin-updated", "value", enabled ? "on" : "off");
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
                    skinRefreshes.remove(id);
                    updated.put(id, changed);
                    commit(updated);
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (entity instanceof Mannequin mannequin) {
                        applySkin(mannequin, changed);
                        if (npc.viewerSkin()) {
                            refreshViewerSkins(changed, mannequin, true);
                        }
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
                    skinRefreshes.remove(id);
                    updated.put(id, changed);
                    commit(updated);
                    UUID entityId = spawned.get(id);
                    Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
                    if (entity instanceof Mannequin mannequin) {
                        applySkin(mannequin, changed);
                        if (npc.viewerSkin()) {
                            refreshViewerSkins(changed, mannequin, true);
                        }
                    }
                    messages.send(sender, "skinfile-updated");
                } else if (args[0].equalsIgnoreCase("skinrefresh")) {
                    refreshSkin(sender, npc);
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
                        living.customName(visible ? messages.format(display) : null);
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

    private void guide(CommandSender sender, NpcDefinition npc, String[] args) throws IOException {
        List<NpcDefinition.Waypoint> points = npc.waypoints();
        UUID id = npc.id();
        String action = args[2].toLowerCase(Locale.ROOT);
        if (action.equals("list") && args.length == 3) {
            int count = 0;
            for (int i = 0; i < points.size(); i++) {
                for (int target : points.get(i).links()) {
                    if (target > i) {
                        count++;
                        messages.send(sender, "guide-link-entry", "from", Integer.toString(i + 1),
                                "to", Integer.toString(target + 1));
                    }
                }
            }
            messages.send(sender, "guide-list", "count", Integer.toString(count));
            return;
        }
        if (action.equals("stop") && args.length == 3) {
            if (!stopGuidedPatrol(id)) {
                messages.send(sender, "guide-not-running");
            } else {
                messages.send(sender, "guide-stopped");
            }
            return;
        }
        if (action.equals("clear") && args.length == 3) {
            List<NpcDefinition.Waypoint> cleared = points.stream().map(point -> point.withLinks(List.of())).toList();
            Map<UUID, NpcDefinition> updated = new LinkedHashMap<>(npcs);
            updated.put(id, npc.withWaypoints(cleared));
            commit(updated);
            stopGuidedPatrol(id);
            messages.send(sender, "guide-cleared");
            return;
        }
        if ((action.equals("connect") || action.equals("disconnect")) && args.length == 5) {
            int first = waypointIndex(args[3], points.size());
            int second = waypointIndex(args[4], points.size());
            if (first < 0 || second < 0 || first == second) {
                messages.send(sender, "route-invalid-index");
                return;
            }
            boolean connect = action.equals("connect");
            if (points.get(first).links().contains(second) == connect) {
                messages.send(sender, connect ? "guide-already-linked" : "guide-not-linked");
                return;
            }
            Map<UUID, NpcDefinition> updated = new LinkedHashMap<>(npcs);
            updated.put(id, npc.withWaypoints(NpcGuideGraph.link(points, first, second, connect)));
            commit(updated);
            stopGuidedPatrol(id);
            messages.send(sender, connect ? "guide-linked" : "guide-unlinked");
            return;
        }
        if (action.equals("go") && args.length == 4) {
            int goal = waypointIndex(args[3], points.size());
            if (goal < 0) {
                messages.send(sender, "route-invalid-index");
                return;
            }
            UUID entityId = spawned.get(id);
            Entity entity = entityId == null ? null : Bukkit.getEntity(entityId);
            if (!(entity instanceof LivingEntity living) || !living.isValid()
                    || !NpcDefinition.supportsNavigation(npc.type())
                    || !living.getWorld().equals(npc.location().getWorld())) {
                messages.send(sender, "npc-unavailable");
                return;
            }
            if (!living.getPassengers().isEmpty()) {
                messages.send(sender, "navigation-passengers");
                return;
            }
            int nearest = -1;
            double distance = Double.POSITIVE_INFINITY;
            for (int i = 0; i < points.size(); i++) {
                if (i != goal && points.get(i).links().isEmpty()) {
                    continue;
                }
                double candidate = living.getLocation().distanceSquared(points.get(i).location());
                if (candidate < distance) {
                    nearest = i;
                    distance = candidate;
                }
            }
            List<Integer> path = NpcGuideGraph.path(points, nearest, goal);
            if (path.isEmpty()) {
                messages.send(sender, "guide-unreachable");
                return;
            }
            for (int index : path) {
                Location location = points.get(index).location();
                if (!location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) {
                    messages.send(sender, "guide-unloaded");
                    return;
                }
            }
            wanderers.remove(id);
            patrols.remove(id);
            stopWalking(id);
            Patrol state = new Patrol();
            state.guidedPath = path;
            state.guideSender = sender;
            patrols.put(id, state);
            messages.send(sender, "guide-started");
            return;
        }
        messages.send(sender, "guide-usage");
    }

    private static int waypointIndex(String input, int count) {
        try {
            int index = Integer.parseInt(input) - 1;
            return index >= 0 && index < count ? index : -1;
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    private boolean stopGuidedPatrol(UUID id) {
        Patrol active = patrols.get(id);
        if (active == null || active.guidedPath == null) {
            return false;
        }
        patrols.remove(id);
        stopWalking(id);
        return true;
    }

    private void migrateCitizens(CommandSender sender, String[] args) {
        boolean preview = args.length == 3 && args[1].equalsIgnoreCase("citizens")
                && args[2].equalsIgnoreCase("preview");
        boolean importing = args.length == 4 && args[1].equalsIgnoreCase("citizens")
                && args[2].equalsIgnoreCase("import") && args[3].equalsIgnoreCase("--partial");
        if (!preview && !importing) {
            messages.send(sender, "migration-usage");
            return;
        }
        if (importing && getServer().getPluginManager().isPluginEnabled("Citizens")) {
            messages.send(sender, "migration-citizens-running");
            return;
        }
        Path directory = getDataFolder().toPath().resolve("citizens-import");
        Path source = directory.resolve("saves.yml");
        try {
            if (!Files.isRegularFile(source) || Files.size(source) > 32L * 1024 * 1024) {
                throw new IOException("Missing Citizens saves.yml or file exceeds 32 MiB: " + source);
            }
            byte[] snapshot = Files.readAllBytes(source);
            if (snapshot.length > 32L * 1024 * 1024) {
                throw new IOException("Citizens save exceeds 32 MiB: " + source);
            }
            CitizensImport.Plan plan = CitizensImport.plan(snapshot, npcs, Bukkit::getWorld);
            String run = UUID.randomUUID().toString();
            Path reports = directory.resolve("reports");
            Files.createDirectories(reports);
            Path report = reports.resolve(run + ".txt");
            Files.writeString(report, String.join(System.lineSeparator(), plan.report()) + System.lineSeparator(),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
            if (preview) {
                messages.send(sender, "migration-preview", "count", Integer.toString(plan.entries().size()),
                        "skipped", Integer.toString(plan.skipped()));
            } else if (plan.entries().isEmpty()) {
                messages.send(sender, "migration-empty");
            } else {
                Path backups = directory.resolve("backups");
                Files.createDirectories(backups);
                Path backup = backups.resolve(run + ".yml");
                Files.write(backup, snapshot, StandardOpenOption.CREATE_NEW);
                Map<UUID, NpcDefinition> updated = new LinkedHashMap<>(npcs);
                plan.entries().forEach(npc -> updated.put(npc.id(), npc));
                commit(updated);
                int failed = 0;
                for (NpcDefinition npc : plan.entries()) {
                    try {
                        spawnIfLoaded(npc);
                    } catch (RuntimeException exception) {
                        failed++;
                        getLogger().log(Level.WARNING, "Unable to spawn imported NPC " + npc.id(), exception);
                    }
                }
                messages.send(sender, "migration-imported", "count", Integer.toString(plan.entries().size()),
                        "skipped", Integer.toString(plan.skipped()), "failed", Integer.toString(failed));
                messages.send(sender, "migration-backup", "file", backup.toString());
            }
            messages.send(sender, "migration-report", "file", report.toString());
        } catch (IOException | InvalidConfigurationException exception) {
            getLogger().log(Level.WARNING, "Citizens migration failed; no further NPC data was changed.", exception);
            messages.send(sender, "migration-failed");
        }
    }

    private void refreshSkin(CommandSender sender, NpcDefinition npc) {
        if (npc.type() != EntityType.PLAYER) {
            messages.send(sender, "skin-player-only");
            return;
        }
        if (npc.viewerSkin()) {
            messages.send(sender, "viewer-skin-refresh");
            return;
        }
        UUID id = npc.id();
        if (!npc.skinTexture().isEmpty()) {
            try {
                SkinSources.prepareFile(getDataFolder().toPath(), npc.skinTexture() + ".png");
            } catch (IOException exception) {
                getLogger().log(Level.WARNING, "Unable to refresh skin file for NPC " + id, exception);
                messages.send(sender, "skinfile-failed");
                return;
            }
            messages.send(sender, "skin-refresh-file");
            return;
        }
        if (npc.signedSkin() != null || npc.skinUuid() == null && npc.skinName().isEmpty()) {
            messages.send(sender, "skin-refresh-no-source");
            return;
        }
        UUID entityId = spawned.get(id);
        if (entityId == null || !(Bukkit.getEntity(entityId) instanceof Mannequin)) {
            messages.send(sender, "npc-unavailable");
            return;
        }
        PlayerProfile profile = getServer().createProfileExact(npc.skinUuid(),
                npc.skinName().isEmpty() ? null : npc.skinName());
        UUID request = UUID.randomUUID();
        skinRefreshes.put(id, request);
        messages.send(sender, "skin-refreshing");
        profile.update().whenComplete((resolved, failure) -> {
            if (!isEnabled()) {
                return;
            }
            try {
                getServer().getScheduler().runTask(this, () -> {
                    if (!request.equals(skinRefreshes.get(id))) {
                        messages.send(sender, "skin-refresh-cancelled");
                        return;
                    }
                    skinRefreshes.remove(id);
                    if (failure != null || resolved == null || !resolved.isComplete()) {
                        if (failure != null) {
                            getLogger().log(Level.WARNING, "Unable to refresh skin for NPC " + id, failure);
                        }
                        messages.send(sender, "skin-refresh-failed");
                        return;
                    }
                    UUID currentEntityId = spawned.get(id);
                    Entity entity = currentEntityId == null ? null : Bukkit.getEntity(currentEntityId);
                    if (!(entity instanceof Mannequin mannequin) || !npcs.containsKey(id)) {
                        messages.send(sender, "npc-unavailable");
                        return;
                    }
                    mannequin.setProfile(ResolvableProfile.resolvableProfile(resolved));
                    messages.send(sender, "skin-refreshed");
                });
            } catch (IllegalPluginAccessException exception) {
                if (isEnabled()) {
                    getLogger().log(Level.WARNING, "Unable to schedule NPC skin refresh " + id, exception);
                }
            }
        });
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
        boolean noValue = List.of("walk", "spawn", "despawn", "tp", "tphere", "center", "remove", "skinrefresh", "looknear", "lookfar", "lookoff")
                .contains(subcommand);
        boolean look = subcommand.startsWith("look");
        boolean selectedCopy = subcommand.equals("copy") && sender instanceof Player player
                && selections.containsKey(player.getUniqueId());
        boolean selectedWanderHere = subcommand.equals("wander") && args.length == 3
                && args[1].equalsIgnoreCase("here") && sender instanceof Player player
                && selections.containsKey(player.getUniqueId())
                && !List.of("start", "stop").contains(args[2].toLowerCase(Locale.ROOT));
        boolean selectedGuideAction = subcommand.equals("guide") && args.length >= 3
                && List.of("go", "connect", "disconnect").contains(args[1].toLowerCase(Locale.ROOT))
                && args[2].matches("-?\\d+") && sender instanceof Player player
                && selections.containsKey(player.getUniqueId());
        boolean selectedProperty = subcommand.equals("property") && args.length == 3
                && isMobProperty(args[1]) && sender instanceof Player player
                && selections.containsKey(player.getUniqueId());
        boolean gearSlot = subcommand.equals("gear") && args.length == 3
                && List.of("hand", "offhand", "head", "chest", "legs", "feet")
                    .contains(args[1].toLowerCase(Locale.ROOT))
                && args[2].equalsIgnoreCase("clear");
        boolean explicit = args.length > 1 && !selectedCopy && !selectedWanderHere && !selectedGuideAction && !selectedProperty
                && !gearSlot && !(look && (args[1].equalsIgnoreCase("on")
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
        Set<String> options = new LinkedHashSet<>();
        String subcommand = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            options.addAll(List.of("create", "sel", "select", "list", "menu", "listmenu", "edit", "migrate", "walk", "route", "guide", "wander", "spawn", "despawn", "tp", "tphere", "center", "server", "flag", "property", "copy", "type", "remove", "action", "age",
                    "hologram", "skin", "viewerskin", "skinfile", "skinrefresh", "rename", "display", "namevisible", "looknear", "lookfar",
                    "lookoff", "gear"));
        } else if (subcommand.equals("migrate")) {
            if (args.length == 2) {
                options.add("citizens");
            } else if (args.length == 3 && args[1].equalsIgnoreCase("citizens")) {
                options.addAll(List.of("preview", "import"));
            } else if (args.length == 4 && args[1].equalsIgnoreCase("citizens")
                    && args[2].equalsIgnoreCase("import")) {
                options.add("--partial");
            }
        } else if (subcommand.equals("create") && args.length == 2) {
            addEntityTypes(options);
        } else if (List.of("sel", "select", "edit").contains(subcommand)) {
            String preceding = args.length == 2 ? ""
                    : String.join(" ", Arrays.copyOfRange(args, 1, args.length - 1)) + " ";
            String entered = preceding + args[args.length - 1];
            npcs.values().stream().map(NpcDefinition::name)
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(entered.toLowerCase(Locale.ROOT)))
                    .map(name -> name.substring(preceding.length())).forEach(options::add);
            if (args.length == 2 && !args[1].isEmpty()) {
                npcs.keySet().stream().map(UUID::toString).forEach(options::add);
            }
        } else if (List.of("walk", "route", "guide", "wander", "spawn", "despawn", "tp", "tphere", "center", "server", "flag", "property", "copy", "type",
                "remove", "action", "age", "hologram", "skin", "viewerskin", "skinfile", "skinrefresh", "rename", "display", "namevisible",
                "looknear", "lookfar", "lookoff", "gear").contains(subcommand)) {
            UUID selectedId = sender instanceof Player player ? selections.get(player.getUniqueId()) : null;
            NpcDefinition selected = selectedId == null ? null : npcs.get(selectedId);
            if (args.length == 2) {
                if (!subcommand.equals("copy") || selected == null) {
                    npcs.values().stream().map(NpcDefinition::name).filter(name -> !name.contains(" "))
                            .forEach(options::add);
                    if (!args[1].isEmpty()) {
                        npcs.keySet().stream().map(UUID::toString).forEach(options::add);
                    }
                }
                if (selected != null) {
                    addValueCompletions(options, subcommand, args, 1, selected);
                }
            } else {
                boolean selectedCopy = subcommand.equals("copy") && selected != null;
                boolean selectedWanderHere = subcommand.equals("wander") && selected != null
                        && args.length == 3 && args[1].equalsIgnoreCase("here")
                        && !List.of("start", "stop").contains(args[2].toLowerCase(Locale.ROOT));
                boolean selectedGuideAction = subcommand.equals("guide") && selected != null
                        && List.of("go", "connect", "disconnect").contains(args[1].toLowerCase(Locale.ROOT))
                        && args[2].matches("-?\\d*");
                boolean selectedProperty = subcommand.equals("property") && selected != null
                        && args.length == 3 && isMobProperty(args[1]);
                boolean gearClear = subcommand.equals("gear") && args.length == 3
                        && List.of("hand", "offhand", "head", "chest", "legs", "feet")
                            .contains(args[1].toLowerCase(Locale.ROOT))
                        && "clear".startsWith(args[2].toLowerCase(Locale.ROOT));
                boolean lookValue = subcommand.startsWith("look")
                        && List.of("on", "off").contains(args[1].toLowerCase(Locale.ROOT));
                List<NpcDefinition> targets = NpcSelection.matches(npcs, args[1]);
                if (!selectedCopy && !selectedWanderHere && !selectedGuideAction && !selectedProperty && !gearClear
                        && !lookValue && targets.size() == 1) {
                    addValueCompletions(options, subcommand, args, 2, targets.getFirst());
                } else if (selected != null) {
                    addValueCompletions(options, subcommand, args, 1, selected);
                    if (selectedWanderHere && targets.size() == 1) {
                        addValueCompletions(options, subcommand, args, 2, targets.getFirst());
                    }
                }
            }
        }
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
    }

    private static void addEntityTypes(Set<String> options) {
        Arrays.stream(EntityType.values())
                .filter(type -> type == EntityType.PLAYER || type.isAlive() && type.isSpawnable())
                .map(type -> type.name().toLowerCase(Locale.ROOT)).forEach(options::add);
    }

    private static boolean isMobProperty(String name) {
        return Arrays.stream(NpcMobProperty.values()).anyMatch(property -> property.name().equalsIgnoreCase(name));
    }

    private void addValueCompletions(Set<String> options, String subcommand, String[] args,
                                     int start, NpcDefinition npc) {
        int position = args.length - start - 1;
        if (position == 0) {
            switch (subcommand) {
                case "type" -> addEntityTypes(options);
                case "route" -> options.addAll(List.of("add", "list", "remove", "clear", "start", "stop", "mode"));
                case "guide" -> options.addAll(List.of("connect", "disconnect", "go", "list", "clear", "stop"));
                case "wander" -> options.addAll(List.of("here", "start", "stop"));
                case "flag" -> Arrays.stream(NpcDefinition.Flag.values()).filter(flag -> flag.supports(npc.type()))
                        .map(flag -> flag.name().toLowerCase(Locale.ROOT)).forEach(options::add);
                case "property" -> {
                    options.add("list");
                    Arrays.stream(NpcMobProperty.values()).filter(property -> property.supports(npc.type()))
                            .map(property -> property.name().toLowerCase(Locale.ROOT)).forEach(options::add);
                }
                case "gear" -> options.addAll(List.of("hand", "offhand", "head", "chest", "legs", "feet"));
                case "namevisible", "viewerskin", "looknear", "lookfar" -> options.addAll(List.of("on", "off"));
                case "age" -> options.addAll(List.of("clear", "0", "-24000"));
                case "action", "hologram", "skin", "server" -> {
                    options.add("clear");
                    if (subcommand.equals("skin")) {
                        getServer().getOnlinePlayers().stream().map(Player::getName).forEach(options::add);
                    }
                }
                case "display" -> options.add("reset");
                case "skinfile" -> addSkinFiles(options);
                default -> { }
            }
        } else if (position == 1) {
            String previous = args[start].toLowerCase(Locale.ROOT);
            switch (subcommand) {
                case "flag" -> {
                    if (Arrays.stream(NpcDefinition.Flag.values())
                            .anyMatch(flag -> flag.supports(npc.type()) && flag.name().equalsIgnoreCase(previous))) {
                        options.addAll(List.of("on", "off"));
                    }
                }
                case "property" -> Arrays.stream(NpcMobProperty.values())
                        .filter(property -> property.supports(npc.type()) && property.name().equalsIgnoreCase(previous))
                        .forEach(property -> {
                            options.add("clear");
                            options.addAll(property.choices());
                        });
                case "gear" -> {
                    if (List.of("hand", "offhand", "head", "chest", "legs", "feet").contains(previous)) {
                        options.add("clear");
                    }
                }
                case "skinfile" -> options.addAll(List.of("classic", "slim"));
                case "age" -> {
                    if (!previous.equals("clear")) {
                        options.addAll(List.of("locked", "unlocked"));
                    }
                }
                case "route" -> {
                    if (previous.equals("mode")) {
                        options.addAll(List.of("loop", "reverse"));
                    } else if (previous.equals("remove")) {
                        for (int i = 1; i <= npc.waypoints().size(); i++) {
                            options.add(Integer.toString(i));
                        }
                    } else if (previous.equals("add")) {
                        options.add("0");
                    }
                }
                case "wander" -> {
                    if (previous.equals("here")) {
                        options.add("5");
                    }
                }
                case "guide" -> {
                    if (List.of("go", "connect", "disconnect").contains(previous)) {
                        for (int i = 1; i <= npc.waypoints().size(); i++) {
                            options.add(Integer.toString(i));
                        }
                    }
                }
                default -> { }
            }
        } else if (position == 2 && subcommand.equals("guide")
                && List.of("connect", "disconnect").contains(args[start].toLowerCase(Locale.ROOT))) {
            for (int i = 1; i <= npc.waypoints().size(); i++) {
                if (!Integer.toString(i).equals(args[start + 1])) {
                    options.add(Integer.toString(i));
                }
            }
        }
    }

    private void addSkinFiles(Set<String> options) {
        Path skins = getDataFolder().toPath().resolve("skins");
        if (!Files.isDirectory(skins)) {
            return;
        }
        try (var files = Files.list(skins)) {
            files.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.matches("[a-z0-9_-]{1,64}\\.png"))
                    .sorted().forEach(options::add);
        } catch (IOException exception) {
            getLogger().log(Level.WARNING, "Unable to list NPC skin files for completion.", exception);
        }
    }
}
