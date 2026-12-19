package creeoer.plugins.in_blocks.main;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FactionsTest {
    // Minimal public contracts resolved through the same reflection path as the live adapters.
    public record Board(int x) {
        public static Board get() { return new Board(0); }
        public static Board get(Object id) { return get(); }
        public static Board valueOf(Location at) { return new Board(at.getBlockX()); }
        public int getFactionAt(Board position) { return position.x; }
        public int getNone() { return 0; }
        public int getSafezone() { return 1; }
        public int getWarzone() { return 2; }
        public int getFaction() { return 3; }
    }

    public static class Listener {
        public static boolean playerCanBuildDestroyBlock(Player player, Location at, String action, boolean silent) {
            return silent && "build".equals(action) && at.getBlockX() == 3;
        }
    }

    private BuildProtection hook(boolean board) throws Exception {
        return ProtectionHooks.factions(null, null, new ClassLoader() {
            @Override public Class<?> loadClass(String name) throws ClassNotFoundException {
                if (name.endsWith(".FactionsBlockListener")) {
                    if (board) throw new ClassNotFoundException();
                    return Listener.class;
                }
                if (name.startsWith("com.massivecraft.")) return Board.class;
                throw new ClassNotFoundException(name);
            }
        });
    }

    @Test
    void boardAndListenerContractsDistinguishOwnedLandFromOtherClaims() throws Exception {
        var p = mock(Player.class);
        when(p.getUniqueId()).thenReturn(UUID.randomUUID());
        for (boolean board : new boolean[]{true, false}) {
            var protection = hook(board);
            for (int x = 0; x <= 4; x++) {
                assertEquals(x == 3 || (board && x == 0),
                    protection.canPlace(p, new Location(null, x, 70, 0), Material.STONE));
            }
        }
    }
}
