package creeoer.plugins.in_blocks.main;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Register via Bukkit's ServicesManager. All registered providers must allow each block. */
@FunctionalInterface
public interface BuildProtection {
    boolean canPlace(Player player, Location at, Material proposed);
}
