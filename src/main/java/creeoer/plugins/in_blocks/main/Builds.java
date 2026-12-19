package creeoer.plugins.in_blocks.main;

import creeoer.plugins.in_blocks.objects.Lang;
import org.bukkit.*;
import org.bukkit.block.Chest;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Level;

final class Builds implements Listener {
    private final iN_Blocks plugin;
    private final NamespacedKey marker;
    private final Path file;
    private final Map<UUID, Job> jobs = new HashMap<>();
    // Preserve unreadable records verbatim at the configuration level. Never
    // overwrite a suspended owner's record when saving unrelated builds.
    private final Map<String, Object> suspended = new HashMap<>();
    private int ticks;
    private boolean dirty;

    private static final class Job {
        final String name, token, planHash;
        final Location anchor;
        final Facing facing;
        final boolean survival;
        final long started;
        final List<BuildSchematic.Step> steps;
        final Map<Integer, Material> originalAir = new HashMap<>();
        int next, credit;
        String waitReason;

        Job(String name, Location anchor, Facing facing, boolean survival, List<BuildSchematic.Step> steps,
                String token, long started, int next) {
            this.name = name;
            this.anchor = anchor;
            this.facing = facing;
            this.survival = survival;
            this.steps = steps;
            this.planHash = fingerprint(steps);
            this.token = token;
            this.started = started;
            this.next = next;
        }

        void pause(Player p, String reason) {
            if (!reason.equals(waitReason)) p.sendMessage("Build paused. " + reason);
            waitReason = reason;
        }
    }

    Builds(iN_Blocks plugin) throws IOException {
        this.plugin = plugin;
        marker = new NamespacedKey(plugin, "build");
        file = plugin.getDataFolder().toPath().resolve("builds.yml");
        if (!Files.exists(file)) return;
        var yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
            for (String id : yaml.getKeys(false)) {
                try {
                    var data = Objects.requireNonNull(yaml.getConfigurationSection(id));
                    String name = data.getString("name");
                    var facing = Facing.valueOf(data.getString("facing"));
                    var anchor = Objects.requireNonNull(data.getLocation("anchor"));
                    boolean survival = data.getBoolean("survival");
                    var steps = plugin.schematics.load(name).plan(facing, survival);
                    int next = data.getInt("next", -1);
                    if (next < 0 || next >= steps.size() || steps.get(next).secondary()
                            || !fingerprint(steps).equals(data.getString("plan"))) {
                        throw new IOException("Saved build no longer matches " + name + ". Restore its original schematic.");
                    }
                    var job = new Job(name, anchor, facing, survival, steps,
                        Objects.requireNonNull(data.getString("token")), data.getLong("started"), next);
                    var air = data.getConfigurationSection("air");
                    if (air != null) {
                        for (String key : air.getKeys(false)) {
                            var type = Material.valueOf(air.getString(key));
                            if (!type.isAir()) throw new IOException("Invalid rollback material.");
                            job.originalAir.put(Integer.valueOf(key), type);
                        }
                    }
                    jobs.put(UUID.fromString(id), job);
                } catch (IOException | RuntimeException e) {
                    suspended.put(id, yaml.get(id));
                    plugin.getLogger().log(Level.SEVERE, "Suspended build " + id
                        + ". Repair its data or schematic and restart to resume.", e);
                }
            }
        } catch (InvalidConfigurationException e) {
            throw new IOException("Invalid builds.yml", e);
        }
    }

    private static String fingerprint(List<BuildSchematic.Step> steps) {
        // Detect changed block states or ordering before applying a saved cursor.
        int hash = 1;
        for (var step : steps) {
            hash = 31 * hash + Objects.hash(step.x(), step.y(), step.z(), step.data().getAsString(),
                step.cost() == null ? "" : step.cost().name(), step.count());
        }
        return Integer.toHexString(hash);
    }

    boolean save() {
        if (!dirty) return true;
        var yaml = new YamlConfiguration();
        suspended.forEach(yaml::set);
        jobs.forEach((id, job) -> {
            var data = yaml.createSection(id.toString());
            data.set("name", job.name);
            data.set("anchor", job.anchor);
            data.set("facing", job.facing.name());
            data.set("survival", job.survival);
            data.set("token", job.token);
            data.set("started", job.started);
            data.set("next", job.next);
            data.set("plan", job.planHash);
            job.originalAir.forEach((index, type) -> data.set("air." + index, type.name()));
        });
        try {
            SchematicManager.save(yaml, file);
            dirty = false;
            return true;
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Cannot save builds. Retrying while dirty.", e);
            return false;
        }
    }

    boolean start(Player p, String name, Location anchor, Facing facing, List<BuildSchematic.Step> steps, boolean survival) {
        if (has(p)) return false;
        var job = new Job(name, anchor, facing, survival, steps, UUID.randomUUID().toString(),
            System.currentTimeMillis(), 0);
        var block = anchor.getBlock();
        rememberAir(job, -1, block.getType());
        block.setType(Material.CHEST, false);
        var chest = (Chest) block.getState();
        chest.getPersistentDataContainer().set(marker, PersistentDataType.STRING, job.token);
        jobs.put(p.getUniqueId(), job);
        dirty = true;
        if (!chest.update(false, false) || !save()) {
            jobs.remove(p.getUniqueId());
            block.setType(job.originalAir.getOrDefault(-1, Material.AIR), false);
            p.sendMessage("Could not start build.");
            return false;
        }
        return true;
    }

    boolean has(Player p) {
        return jobs.containsKey(p.getUniqueId()) || suspended.containsKey(p.getUniqueId().toString());
    }

    boolean uses(String name) {
        return jobs.values().stream().anyMatch(j -> j.name.equals(name))
            || suspended.values().stream().anyMatch(data -> data instanceof org.bukkit.configuration.ConfigurationSection s
                && name.equals(s.getString("name")));
    }

    boolean cancel(Player p) {
        if (jobs.remove(p.getUniqueId()) == null) return false;
        dirty = true;
        save();
        p.sendMessage("Build stopped. Placed blocks and unused materials are yours to keep.");
        return true;
    }

    void tick() {
        if (jobs.isEmpty() && !dirty) return;
        ticks++;
        if (ticks % 100 == 0 && dirty) save();
        if (jobs.isEmpty()) return;
        int speed = Math.clamp(plugin.getConfig().getInt("Options.blocksPerSecond", 7), 1, 200);
        long lifetime = plugin.getConfig().getInt("Options.expiry-time", 1200) * 60000L;
        for (var entry : List.copyOf(jobs.entrySet())) {
            Job job = entry.getValue();
            Player player = plugin.getServer().getPlayer(entry.getKey());
            if (lifetime > 0 && System.currentTimeMillis() - job.started >= lifetime) {
                jobs.remove(entry.getKey());
                if (player != null) player.sendMessage("Build expired.");
                dirty = true;
                save();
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

    private static void rememberAir(Job job, int index, Material type) {
        if (type == Material.CAVE_AIR || type == Material.VOID_AIR) job.originalAir.put(index, type);
        else job.originalAir.remove(index);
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
            int end = job.next + (step.paired() ? 2 : 1);
            for (int j = job.next; j < end; j++) {
                var part = job.steps.get(j);
                Location at = part.at(job.anchor);
                if (!clearance.allows(at, part.data().getMaterial()) || !at.getBlock().getType().isAir()) {
                    job.pause(p, "Check for obstacles, unloaded chunks or protected land near "
                        + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ() + ".");
                    return;
                }
            }
            ItemStack cost = step.count() == 0 ? null : new ItemStack(step.cost(), step.count());
            if (cost != null && !supplies.containsAtLeast(cost, step.count())) {
                job.pause(p, "Put " + step.count() + " " + step.cost() + " in the build chest.");
                return;
            }
            int written = job.next;
            try {
                for (; written < end; written++) {
                    var part = job.steps.get(written);
                    var target = part.at(job.anchor).getBlock();
                    rememberAir(job, written, target.getType());
                    target.setBlockData(part.data(), false);
                }
                if (cost != null) supplies.removeItem(cost);
            } catch (RuntimeException | LinkageError failure) {
                // Every target was air immediately before this synchronous batch.
                while (written > job.next) {
                    job.steps.get(--written).at(job.anchor).getBlock()
                        .setType(job.originalAir.getOrDefault(written, Material.AIR), false);
                }
                throw failure;
            }
            job.waitReason = null;
            dirty = true;
            job.next = end;
            if (job.next == job.steps.size()) {
                jobs.remove(p.getUniqueId());
                save();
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
        for (var entry : suspended.entrySet()) {
            if (entry.getValue() instanceof org.bukkit.configuration.ConfigurationSection data
                    && at.equals(data.getLocation("anchor"))) {
                try {
                    return UUID.fromString(entry.getKey());
                } catch (IllegalArgumentException ignored) {
                    return new UUID(0, 0);
                }
            }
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
        if (event.isCancelled()) return;
        UUID id = owner(event.getBlock().getLocation());
        if (id == null) return;
        // Handle this break ourselves. Vanilla must not drop an extra chest or
        // duplicate the supplies we return to the owner.
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!id.equals(player.getUniqueId())) {
            player.sendMessage(Lang.BREAK_CHEST_OWNER.toString());
            return;
        }
        Job job = jobs.get(id);
        if (job == null) {
            player.sendMessage("This build is suspended. Ask an administrator to restore its saved plan.");
            return;
        }
        try {
            rollback(player, job);
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not roll back " + job.name, e);
            player.sendMessage("Rollback failed. Ask an administrator to check the server log.");
        }
    }

    private void rollback(Player player, Job job) throws IOException {
        var protection = plugin.regions.snapshot();
        if (!protection.canPlace(player, job.anchor, Material.CHEST)
                || !(job.anchor.getBlock().getState() instanceof Chest chest)
                || !job.token.equals(chest.getPersistentDataContainer().get(marker, PersistentDataType.STRING))) {
            player.sendMessage("Cannot refund a missing, replaced or protected build chest.");
            return;
        }

        // Validate every written block before changing anything. Never erase a
        // replacement, someone else's inventory or a newly protected block.
        Map<Material, Integer> spent = new LinkedHashMap<>();
        for (int i = 0; i < job.next; i++) {
            var step = job.steps.get(i);
            var at = step.at(job.anchor);
            if (!protection.canPlace(player, at, step.data().getMaterial())
                    || !at.getBlock().getBlockData().getAsString().equals(step.data().getAsString())
                    || (at.getBlock().getState() instanceof InventoryHolder holder && !holder.getInventory().isEmpty())) {
                player.sendMessage("Rollback blocked. Check changed blocks, inventories, loaded chunks and claims.");
                return;
            }
            if (job.survival && step.count() > 0) spent.merge(step.cost(), step.count(), Integer::sum);
        }

        var source = plugin.schematics.load(job.name);
        if (!job.planHash.equals(fingerprint(source.plan(job.facing, job.survival)))) {
            player.sendMessage("Restore the original schematic before requesting a refund.");
            return;
        }
        var returns = new ArrayList<ItemStack>();
        returns.add(plugin.schematics.item(source, 1, job.survival));
        var supplies = chest.getBlockInventory();
        for (var item : supplies.getContents()) {
            if (item != null) returns.add(item.clone());
        }
        spent.forEach((material, amount) -> {
            int limit = Math.max(1, material.getMaxStackSize());
            for (int left = amount; left > 0; left -= limit) {
                returns.add(new ItemStack(material, Math.min(limit, left)));
            }
        });

        // Commit the removal before issuing transferable items. A failed save
        // must leave both the job and its chest intact for a later retry.
        UUID id = player.getUniqueId();
        jobs.remove(id);
        dirty = true;
        if (!save()) {
            jobs.put(id, job);
            player.sendMessage("Cannot save rollback. The chest is intact. Try again later.");
            return;
        }
        for (int i = job.next - 1; i >= 0; i--) {
            job.steps.get(i).at(job.anchor).getBlock().setType(job.originalAir.getOrDefault(i, Material.AIR), false);
        }
        supplies.clear();
        job.anchor.getBlock().setType(job.originalAir.getOrDefault(-1, Material.AIR), false);
        for (var item : returns) {
            player.getInventory().addItem(item).values().forEach(extra ->
                player.getWorld().dropItemNaturally(player.getLocation(), extra));
        }
        player.sendMessage(Lang.REFUND.toString());
    }

    @EventHandler public void quit(PlayerQuitEvent event) { if (has(event.getPlayer())) save(); }
}
