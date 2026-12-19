package creeoer.plugins.in_blocks.main;

import creeoer.plugins.in_blocks.objects.Lang;
import org.bukkit.*;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.logging.Level;

final class Builds implements Listener {
    private final iN_Blocks plugin;
    private final NamespacedKey marker;
    private final Map<UUID, Job> jobs = new HashMap<>();
    private int ticks;

    private static final class Job {
        final String name, token;
        final Location anchor;
        final Facing facing;
        final boolean survival;
        final long started;
        final List<BuildSchematic.Step> steps;
        int next, credit;
        String waitReason;

        Job(String name, Location anchor, Facing facing, boolean survival, List<BuildSchematic.Step> steps,
                String token, long started, int next) {
            this.name = name;
            this.anchor = anchor;
            this.facing = facing;
            this.survival = survival;
            this.steps = steps;
            this.token = token;
            this.started = started;
            this.next = next;
        }

        void pause(Player p, String reason) {
            if (!reason.equals(waitReason)) p.sendMessage("Build paused. " + reason);
            waitReason = reason;
        }
    }

    Builds(iN_Blocks plugin) {
        this.plugin = plugin;
        marker = new NamespacedKey(plugin, "build");
    }

    boolean start(Player p, String name, Location anchor, Facing facing, List<BuildSchematic.Step> steps, boolean survival) {
        var job = new Job(name, anchor, facing, survival, steps, UUID.randomUUID().toString(),
            System.currentTimeMillis(), 0);
        var block = anchor.getBlock();
        block.setType(Material.CHEST, false);
        var chest = (Chest) block.getState();
        chest.getPersistentDataContainer().set(marker, PersistentDataType.STRING, job.token);
        jobs.put(p.getUniqueId(), job);
        if (!chest.update(false, false)) {
            jobs.remove(p.getUniqueId());
            block.setType(Material.AIR, false);
            p.sendMessage("Could not start build.");
            return false;
        }
        return true;
    }

    boolean has(Player p) { return jobs.containsKey(p.getUniqueId()); }
    boolean uses(String name) { return jobs.values().stream().anyMatch(j -> j.name.equals(name)); }

    boolean cancel(Player p) {
        if (jobs.remove(p.getUniqueId()) == null) return false;
        p.sendMessage("Build stopped. Placed blocks and unused materials are yours to keep.");
        return true;
    }

    void tick() {
        if (jobs.isEmpty()) return;
        ticks++;
        int speed = Math.clamp(plugin.getConfig().getInt("Options.blocksPerSecond", 7), 1, 200);
        long lifetime = plugin.getConfig().getInt("Options.expiry-time", 1200) * 60000L;
        for (var entry : List.copyOf(jobs.entrySet())) {
            Job job = entry.getValue();
            Player player = plugin.getServer().getPlayer(entry.getKey());
            if (lifetime > 0 && System.currentTimeMillis() - job.started >= lifetime) {
                jobs.remove(entry.getKey());
                if (player != null) player.sendMessage("Build expired.");
                continue;
            }
            if (player == null || !player.isOnline() || player.getWorld() != job.anchor.getWorld()) continue;
            if (job.waitReason != null && ticks % 20 != 0) continue;
            job.credit += speed;
            int budget = job.credit / 20;
            job.credit %= 20;
            if (budget == 0 && job.waitReason == null) continue;
            try {
                advance(player, job, Math.max(1, budget));
            } catch (RuntimeException | LinkageError e) {
                if (job.waitReason == null) plugin.getLogger().log(Level.SEVERE, "Build failed for " + job.name, e);
                job.pause(player, "Check the server log.");
            }
        }
    }

    private void advance(Player p, Job job, int budget) {
        if (!plugin.permitted(p, job.name) || !plugin.regions.allows(p, job.anchor, Material.CHEST)) {
            job.pause(p, "Return to the chest and check build permissions.");
            return;
        }
        if (!(job.anchor.getBlock().getState() instanceof Chest chest)
                || !job.token.equals(chest.getPersistentDataContainer().get(marker, PersistentDataType.STRING))) {
            cancel(p);
            return;
        }
        Inventory supplies = chest.getBlockInventory();
        var clearance = new BuildClearance(plugin, p);
        for (int i = 0; i < budget; i++) {
            var step = job.steps.get(job.next);
            Location at = step.at(job.anchor);
            if (!clearance.allows(at, step.data().getMaterial()) || !at.getBlock().getType().isAir()) {
                job.pause(p, "Check for obstacles, unloaded chunks or protected land near "
                    + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ() + ".");
                return;
            }
            ItemStack cost = step.count() == 0 ? null : new ItemStack(step.cost(), step.count());
            if (cost != null && !supplies.containsAtLeast(cost, step.count())) {
                job.pause(p, "Put " + step.count() + " " + step.cost() + " in the build chest.");
                return;
            }
            at.getBlock().setBlockData(step.data(), false);
            if (cost != null) supplies.removeItem(cost);
            job.waitReason = null;
            job.next++;
            if (job.next == job.steps.size()) {
                jobs.remove(p.getUniqueId());
                p.sendMessage(Lang.COMPLETE.toString());
                return;
            }
        }
        if (plugin.getConfig().getBoolean("Options.sound")) p.playSound(job.anchor, Sound.BLOCK_GLASS_STEP, 1, 1);
    }

    private UUID owner(Location at) {
        if (at == null) return null;
        for (var entry : jobs.entrySet()) {
            if (entry.getValue().anchor.equals(at)) return entry.getKey();
        }
        return null;
    }

    @EventHandler(ignoreCancelled = true)
    public void open(InventoryOpenEvent event) {
        UUID id = owner(event.getInventory().getLocation());
        if (id != null && !id.equals(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Lang.INTERACT_CHEST.toString());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void transfer(InventoryMoveItemEvent event) {
        if (owner(event.getSource().getLocation()) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void merge(BlockPlaceEvent event) {
        if (event.getBlockPlaced().getType() != Material.CHEST) return;
        var block = event.getBlockPlaced();
        for (var face : List.of(org.bukkit.block.BlockFace.NORTH, org.bukkit.block.BlockFace.SOUTH,
                org.bukkit.block.BlockFace.EAST, org.bukkit.block.BlockFace.WEST)) {
            if (owner(block.getRelative(face).getLocation()) != null) event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void protect(BlockBreakEvent event) {
        UUID id = owner(event.getBlock().getLocation());
        if (id != null && !id.equals(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Lang.BREAK_CHEST_OWNER.toString());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void broken(BlockBreakEvent event) {
        if (event.getPlayer().getUniqueId().equals(owner(event.getBlock().getLocation()))) cancel(event.getPlayer());
    }
}
