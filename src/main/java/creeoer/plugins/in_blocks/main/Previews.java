package creeoer.plugins.in_blocks.main;

import creeoer.plugins.in_blocks.events.iNPlaceEvent;
import creeoer.plugins.in_blocks.objects.Lang;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

final class Previews implements Listener {
    private final iN_Blocks plugin;
    // Only the chat listener reads this map off the main thread.
    private final Map<UUID, Preview> active = new ConcurrentHashMap<>();

    private record Preview(Player player, BuildSchematic schematic, Location anchor, EquipmentSlot hand,
                           Facing facing, List<BuildSchematic.Step> steps, boolean survival, BukkitTask timeout) {
        boolean displayOnly() { return hand == null; }
    }

    Previews(iN_Blocks plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void place(BlockPlaceEvent event) {
        String name = plugin.schematics.identify(event.getItemInHand());
        if (name == null) return;
        event.setCancelled(true);
        if (!event.canBuild() || !event.getBlockReplacedState().getType().isAir()) return;
        Player p = event.getPlayer();
        var anchor = event.getBlockPlaced().getLocation();
        var hand = event.getHand();
        var facing = Facing.fromYaw(p.getLocation().getYaw());
        // Wait for Bukkit to roll back the cancelled chest before checking the anchor.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || p.getWorld() != anchor.getWorld()) return;
            if (active.containsKey(p.getUniqueId()) || plugin.builds.has(p)) {
                Lang.PREVIEW_ERROR.send(p);
                return;
            }
            if (!plugin.permitted(p, name)) {
                Lang.NO_PERM.send(p);
                return;
            }
            try {
                var schematic = plugin.schematics.load(name);
                if (!plugin.schematics.matches(p.getInventory().getItem(hand), schematic)) {
                    Lang.WRONG_CHEST.send(p);
                    return;
                }
                show(p, schematic, anchor, hand, facing);
            } catch (Lang.Problem e) {
                e.send(p);
            } catch (IOException | RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "Cannot preview " + name, e);
                Lang.PREVIEW_FAILED.send(p, name);
            }
        });
    }

    void preview(Player player, String name) throws IOException {
        if (active.containsKey(player.getUniqueId()) || plugin.builds.has(player)) throw Lang.PREVIEW_ERROR.problem();
        var location = player.getLocation();
        var anchor = new Location(player.getWorld(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
        show(player, plugin.schematics.load(name), anchor, null, Facing.fromYaw(location.getYaw()));
    }

    boolean displaying(Player player, String name) {
        var preview = active.get(player.getUniqueId());
        return preview != null && preview.displayOnly() && preview.schematic.getName().equals(name);
    }

    Facing reference(Player player, String name) {
        return displaying(player, name) ? active.get(player.getUniqueId()).schematic.direction()
            : Facing.fromYaw(player.getLocation().getYaw());
    }

    void closeDisplay(Player player, String name) {
        if (displaying(player, name)) close(player);
    }

    private boolean clear(Player p, Location anchor, List<BuildSchematic.Step> steps) {
        if (!plugin.regions.allows(p, anchor, Material.CHEST) || !anchor.getBlock().getType().isAir()) return false;
        for (var side : List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST)) {
            if (anchor.getBlock().getRelative(side).getType() == Material.CHEST) return false;
        }
        var clearance = new BuildClearance(plugin, p);
        for (var step : steps) {
            var at = step.at(anchor);
            if (!clearance.allows(at, step.data().getMaterial()) || !at.getBlock().getType().isAir()) return false;
        }
        return true;
    }

    private void show(Player p, BuildSchematic schematic, Location anchor, EquipmentSlot hand, Facing facing) {
        boolean survival = hand != null && plugin.survival();
        var steps = schematic.plan(facing, survival);
        if (!clear(p, anchor, steps)) {
            Lang.BAD_PLACE.send(p);
            return;
        }
        // Only replace the active preview after the candidate has passed every check.
        close(p);
        int seconds = Math.clamp(plugin.getConfig().getInt("Options.preview-time", 10), 1, 300);
        var timer = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            close(p);
            Lang.EXPIRED.send(p);
        }, seconds * 20L);
        active.put(p.getUniqueId(), new Preview(p, schematic, anchor, hand, facing, steps, survival, timer));
        for (var step : steps) p.sendBlockChange(step.at(anchor), step.data());
        if (hand == null) Lang.DISPLAY.send(p, schematic.getName(), schematic.direction(), seconds);
        else Lang.PREVIEW.send(p, seconds, facing);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void chat(AsyncPlayerChatEvent event) {
        var player = event.getPlayer();
        var preview = active.get(player.getUniqueId());
        String reply = event.getMessage().trim().toLowerCase(Locale.ROOT);
        if (preview == null || !Set.of("yes", "no", "rotate", "cancel").contains(reply)) return;
        event.setCancelled(true);
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (active.get(player.getUniqueId()) == preview) answer(player, reply);
        });
    }

    boolean answer(Player p, String reply) {
        Preview preview = active.get(p.getUniqueId());
        if (preview == null) return false;
        if (preview.displayOnly() && reply.equals("yes")) {
            Lang.DISPLAY_ONLY.send(p);
            return true;
        }
        if (!reply.equals("rotate")) close(p);
        if (reply.equals("rotate")) {
            try {
                if (preview.displayOnly()) {
                    if (!p.hasPermission("in.preview") || !plugin.permitted(p, preview.schematic.getName())) {
                        close(p);
                        throw Lang.NO_PERM.problem();
                    }
                    // Rotate the structure clockwise while keeping the site in front of the player.
                    var rotated = preview.schematic.withDirection(preview.schematic.direction().turn(-1));
                    show(p, rotated, preview.anchor, null, preview.facing);
                } else {
                    show(p, preview.schematic, preview.anchor, preview.hand, preview.facing.turn(1));
                }
            } catch (Lang.Problem e) {
                e.send(p);
            }
        } else if (reply.equals("yes")) {
            var anchor = preview.anchor;
            String name = preview.schematic.getName();
            if (plugin.builds.has(p) || !plugin.permitted(p, name) || !clear(p, anchor, preview.steps)) {
                Lang.BAD_PLACE.send(p);
                return true;
            }
            var event = new iNPlaceEvent(name, p, anchor.clone(), anchor.getBlock(), preview.schematic);
            plugin.getServer().getPluginManager().callEvent(event);
            var held = p.getInventory().getItem(preview.hand);
            if (event.isCancelled() || !plugin.schematics.matches(held, preview.schematic) || held.getAmount() < 1
                    || !plugin.regions.allows(p, anchor, Material.CHEST) || !anchor.getBlock().getType().isAir()) {
                Lang.BAD_PLACE.send(p);
                return true;
            }
            if (plugin.builds.start(p, preview.schematic, anchor, preview.facing, preview.steps, preview.survival)) {
                held.setAmount(held.getAmount() - 1);
                p.getInventory().setItem(preview.hand, held.getAmount() == 0 ? null : held);
                Lang.SUCCESS_PLACE.send(p);
            }
        } else {
            Lang.CANCEL.send(p);
        }
        return true;
    }

    private Preview close(Player p) {
        Preview preview = active.remove(p.getUniqueId());
        if (preview == null) return null;
        preview.timeout.cancel();
        if (p.isOnline() && p.getWorld() == preview.anchor.getWorld()) {
            for (var step : preview.steps) {
                var at = step.at(preview.anchor);
                if (at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) {
                    p.sendBlockChange(at, at.getBlock().getBlockData());
                }
            }
        }
        return preview;
    }

    @EventHandler public void quit(PlayerQuitEvent event) { close(event.getPlayer()); }
    @EventHandler public void changedWorld(PlayerChangedWorldEvent event) { close(event.getPlayer()); }

    void closeAll() { List.copyOf(active.values()).forEach(preview -> close(preview.player)); }
    boolean uses(String name) {
        return active.values().stream().anyMatch(preview -> preview.schematic.getName().equals(name));
    }
}
