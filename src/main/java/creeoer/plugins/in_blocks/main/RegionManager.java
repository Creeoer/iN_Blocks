package creeoer.plugins.in_blocks.main;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.*;
import java.util.logging.Level;

final class RegionManager {
    private final iN_Blocks plugin;
    private final Map<String, BuildProtection> checks = new LinkedHashMap<>();
    private boolean failed;

    RegionManager(iN_Blocks plugin) {
        this.plugin = plugin;
        int radius = plugin.getConfig().getInt("Options.check-radius", 5);
        if (radius < 0 || radius > 32) {
            failed = true;
            plugin.getLogger().severe("Options.check-radius must be 0 through 32. Fix the value and run /in reload.");
        }
        var manager = plugin.getServer().getPluginManager();
        for (String name : plugin.getDescription().getSoftDepend()) {
            if (name.equals("Vault")) continue;
            Plugin provider = manager.getPlugin(name);
            if (provider == null) continue;
            try {
                var hook = ProtectionHooks.create(plugin, provider);
                checks.put(name, (p, at, type) -> provider.isEnabled() && hook.canPlace(p, at, type));
                plugin.getLogger().info("Checking builds with " + name);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                fail(name, e);
            }
        }
    }

    private void fail(String name, Throwable t) {
        failed = true;
        plugin.getLogger().log(Level.SEVERE, "Builds blocked. Check " + name + " and /in reload.", t);
    }

    boolean allows(Player p, Location at, Material type) {
        return snapshot().canPlace(p, at, type);
    }

    // A pass runs synchronously. Refresh service registrations for the next
    // preview, confirmation or tick, but still query live claims at every point.
    BuildProtection snapshot() {
        try {
            var providers = new ArrayList<>(checks.entrySet());
            var required = new HashSet<>(plugin.getConfig().getStringList("Options.required-protections"));
            required.removeAll(checks.keySet());
            for (var service : plugin.getServer().getServicesManager().getRegistrations(BuildProtection.class)) {
                String name = service.getPlugin().getName();
                providers.add(Map.entry(name, service.getProvider()));
                required.remove(name);
            }
            if (required.isEmpty()) return (p, at, type) -> allows(p, at, type, providers);
        } catch (RuntimeException | LinkageError e) {
            fail("BuildProtection", e);
        }
        return (p, at, type) -> false;
    }

    private boolean allows(Player p, Location at, Material type, List<Map.Entry<String, BuildProtection>> providers) {
        if (failed || p.getWorld() != at.getWorld()) return false;
        var world = at.getWorld();
        if (at.getBlockY() < world.getMinHeight() || at.getBlockY() >= world.getMaxHeight()
                || !world.getWorldBorder().isInside(at) || !world.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) {
            return false;
        }
        int radius = plugin.getServer().getSpawnRadius();
        if (radius > 0 && world == plugin.getServer().getWorlds().getFirst() && !p.isOp()) {
            var spawn = world.getSpawnLocation();
            if (Math.max(Math.abs(spawn.getBlockX() - at.getBlockX()),
                    Math.abs(spawn.getBlockZ() - at.getBlockZ())) <= radius) return false;
        }
        String current = "BuildProtection";
        try {
            for (var entry : providers) {
                current = entry.getKey();
                if (!entry.getValue().canPlace(p, at.clone(), type)) return false;
            }
            return true;
        } catch (RuntimeException | LinkageError e) {
            fail(current, e);
            return false;
        }
    }
}
