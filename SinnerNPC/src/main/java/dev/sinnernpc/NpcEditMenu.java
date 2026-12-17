package dev.sinnernpc;

import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

final class NpcEditMenu implements Listener {
    private final SinnerNPCPlugin plugin;
    private final Map<UUID, NpcDefinition> npcs;
    private final NpcMessages messages;

    NpcEditMenu(SinnerNPCPlugin plugin, Map<UUID, NpcDefinition> npcs, NpcMessages messages) {
        this.plugin = plugin;
        this.npcs = npcs;
        this.messages = messages;
    }

    void open(Player player, UUID id) {
        NpcDefinition npc = npcs.get(id);
        if (npc == null) {
            messages.send(player, "menu-missing");
            return;
        }
        Holder holder = new Holder(id);
        Inventory inventory = Bukkit.createInventory(holder, 27,
                messages.component("edit-title", "name", npc.name()));
        holder.inventory = inventory;
        button(inventory, 0, Material.NAME_TAG, "edit-visibility", npc.nameVisible() ? "on" : "off");
        button(inventory, 1, Material.PLAYER_HEAD, "edit-spawn", npc.spawned() ? "on" : "off");
        button(inventory, 2, Material.ENDER_EYE, "edit-look", npc.lookMode().name().toLowerCase(java.util.Locale.ROOT));
        button(inventory, 3, Material.GLOWSTONE_DUST, "edit-glowing", flagState(npc, NpcDefinition.Flag.GLOWING));
        button(inventory, 4, Material.BELL, "edit-silent", flagState(npc, NpcDefinition.Flag.SILENT));
        button(inventory, 5, Material.IRON_BARS, "edit-collidable", flagState(npc, NpcDefinition.Flag.COLLIDABLE));
        button(inventory, 6, Material.ENDER_PEARL, "edit-teleport", "");
        button(inventory, 7, Material.SADDLE, "edit-ridable", flagState(npc, NpcDefinition.Flag.RIDABLE));
        button(inventory, 8, Material.CARROT_ON_A_STICK, "edit-steerable", flagState(npc, NpcDefinition.Flag.STEERABLE));
        button(inventory, 9, Material.IRON_SWORD, "edit-hand", "");
        button(inventory, 10, Material.SHIELD, "edit-offhand", "");
        button(inventory, 11, Material.IRON_HELMET, "edit-head", "");
        button(inventory, 12, Material.IRON_CHESTPLATE, "edit-chest", "");
        button(inventory, 13, Material.IRON_LEGGINGS, "edit-legs", "");
        button(inventory, 14, Material.IRON_BOOTS, "edit-feet", "");
        button(inventory, 18, Material.COMPASS, "edit-route-add", "");
        button(inventory, 19, Material.LIME_DYE, "edit-route-start", "");
        button(inventory, 20, Material.RED_DYE, "edit-route-stop", "");
        button(inventory, 26, Material.BARRIER, "edit-close", "");
        player.openInventory(inventory);
    }

    private String flagState(NpcDefinition npc, NpcDefinition.Flag flag) {
        Boolean value = npc.flags().get(flag);
        return value == null ? "default" : value ? "on" : "off";
    }

    private void button(Inventory inventory, int slot, Material material, String key, String state) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(messages.component(key, "state", state));
        item.setItemMeta(meta);
        inventory.setItem(slot, item);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Holder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !player.hasPermission("sinnernpc.admin")
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        if (event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT) {
            return;
        }
        NpcDefinition npc = npcs.get(holder.id);
        if (npc == null) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline() && player.getOpenInventory().getTopInventory().getHolder(false) == holder) {
                    messages.send(player, "menu-missing");
                    player.closeInventory();
                }
            });
            return;
        }
        String id = holder.id.toString();
        String[] command = switch (event.getRawSlot()) {
            case 0 -> new String[] {"namevisible", id, npc.nameVisible() ? "off" : "on"};
            case 1 -> new String[] {npc.spawned() ? "despawn" : "spawn", id};
            case 2 -> new String[] {switch (npc.lookMode()) {
                case OFF -> "looknear";
                case NEAR -> "lookfar";
                case FAR -> "lookoff";
            }, id};
            case 3 -> flag(id, "glowing", event.isRightClick());
            case 4 -> flag(id, "silent", event.isRightClick());
            case 5 -> flag(id, "collidable", event.isRightClick());
            case 6 -> new String[] {"tp", id};
            case 7 -> flag(id, "ridable", event.isRightClick());
            case 8 -> flag(id, "steerable", event.isRightClick());
            case 9 -> gear(id, "hand", event.isRightClick());
            case 10 -> gear(id, "offhand", event.isRightClick());
            case 11 -> gear(id, "head", event.isRightClick());
            case 12 -> gear(id, "chest", event.isRightClick());
            case 13 -> gear(id, "legs", event.isRightClick());
            case 14 -> gear(id, "feet", event.isRightClick());
            case 18 -> new String[] {"route", id, "add"};
            case 19 -> new String[] {"route", id, "start"};
            case 20 -> new String[] {"route", id, "stop"};
            default -> null;
        };
        int slot = event.getRawSlot();
        if (slot != 26 && command == null) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || !player.hasPermission("sinnernpc.admin")
                    || player.getOpenInventory().getTopInventory().getHolder(false) != holder) {
                return;
            }
            if (!npcs.containsKey(holder.id)) {
                messages.send(player, "menu-missing");
                player.closeInventory();
            } else if (slot == 26) {
                player.closeInventory();
            } else {
                if (slot == 6) {
                    player.closeInventory();
                }
                PluginCommand action = plugin.getCommand("sinnernpc");
                if (action == null) {
                    plugin.getLogger().severe("SinnerNPC command is unavailable for the editor.");
                    messages.send(player, "edit-command-unavailable");
                    return;
                }
                action.execute(player, "sinnernpc", command);
                if (slot != 6 && npcs.containsKey(holder.id)
                        && player.getOpenInventory().getTopInventory().getHolder(false) == holder) {
                    open(player, holder.id);
                }
            }
        });
    }

    private static String[] flag(String id, String flag, boolean rightClick) {
        return new String[] {"flag", id, flag, rightClick ? "off" : "on"};
    }

    private static String[] gear(String id, String slot, boolean rightClick) {
        return rightClick ? new String[] {"gear", id, slot, "clear"} : new String[] {"gear", id, slot};
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Holder) {
            event.setCancelled(true);
        }
    }

    private static final class Holder implements InventoryHolder {
        private final UUID id;
        private Inventory inventory;

        private Holder(UUID id) {
            this.id = id;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }
}
