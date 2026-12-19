package creeoer.plugins.in_blocks.main;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.*;

/** One synchronous protection pass. No decisions are cached across passes. */
final class BuildClearance {
    private record Row(int x, Material material) {}

    private final BuildProtection checks;
    private final Player player;
    private final int radius;
    private final Map<Row, NavigableMap<Integer, Integer>> rows = new HashMap<>();
    private int layer;

    BuildClearance(iN_Blocks plugin, Player player) {
        this.checks = plugin.regions.snapshot();
        this.player = player;
        radius = plugin.getConfig().getInt("Options.check-radius", 5);
    }

    boolean allows(Location target, Material material) {
        if (radius < 0 || radius > 32) return false;
        if (radius == 0) return checks.canPlace(player, target, material);
        if (layer != target.getBlockY()) {
            rows.clear();
            layer = target.getBlockY();
        }
        int x = target.getBlockX(), z = target.getBlockZ();
        for (int dx = -radius; dx <= radius; dx++) {
            var row = rows.computeIfAbsent(new Row(x + dx, material), key -> new TreeMap<>());
            if (!checkRange(row, target, dx, material, z - radius, z + radius)) return false;
        }
        return true;
    }

    // Skip overlapping horizontal spans in one jump, even when rotation
    // reverses traversal. Cache only completely approved ranges.
    private boolean checkRange(NavigableMap<Integer, Integer> spans, Location at, int dx,
                               Material material, int start, int end) {
        var previous = spans.floorEntry(start);
        if (previous != null && previous.getValue() >= end) return true;
        if (previous != null && previous.getValue() >= start - 1) start = previous.getKey();

        int z = start;
        while (z <= end) {
            Integer covered = spans.get(z);
            if (covered != null) {
                end = Math.max(end, covered);
                z = covered + 1;
            } else {
                if (!checks.canPlace(player, at.clone().add(dx, 0, z - at.getBlockZ()), material)) return false;
                z++;
            }
        }
        spans.subMap(start, true, end, true).clear();
        spans.put(start, end);
        return true;
    }
}
