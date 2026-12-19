package creeoer.plugins.in_blocks.main;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;

final class RegionManager {
    private final iN_Blocks plugin;

    RegionManager(iN_Blocks plugin) {
        this.plugin = plugin;
    }

    boolean allows(Player p, Location at, Material type) {
        if (p.getWorld() != at.getWorld()) return false;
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
        return true;
    }
}
