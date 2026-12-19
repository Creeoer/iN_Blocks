package creeoer.plugins.in_blocks.main;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;

/** One protection pass for a preview, confirmation or construction tick. */
final class BuildClearance {
    private record Probe(long x, long z, Material material) {}

    private final RegionManager regions;
    private final Player player;
    private final int radius;
    private final Set<Probe> checked = new HashSet<>();
    private int layer;

    BuildClearance(iN_Blocks plugin, Player player) {
        this.regions = plugin.regions;
        this.player = player;
        this.radius = Math.max(0, plugin.getConfig().getInt("Options.check-radius", 5));
    }

    boolean allows(Location target, Material material) {
        if (radius == 0) return regions.allows(player, target, material);

        // Plans run bottom to top. Neighbouring squares overlap heavily, but
        // claims may differ by height and some providers check the material.
        if (layer != target.getBlockY()) {
            checked.clear();
            layer = target.getBlockY();
        }
        for (long dx = -radius; dx <= radius; dx++) {
            for (long dz = -radius; dz <= radius; dz++) {
                var probe = new Probe(target.getBlockX() + dx, target.getBlockZ() + dz, material);
                if (!checked.add(probe)) continue;
                if (!regions.allows(player, target.clone().add(dx, 0, dz), material)) {
                    checked.remove(probe);
                    return false;
                }
            }
        }
        return true;
    }
}
