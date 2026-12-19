package creeoer.plugins.in_blocks.main;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.*;
import java.util.logging.Logger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProtectionTest {
    private final iN_Blocks plugin = mock(iN_Blocks.class);
    private final Server server = mock(Server.class);
    private final Player player = mock(Player.class);
    private final World world = mock(World.class);
    private final Location at = new Location(world, -4, 70, 8);
    private final SimpleServicesManager services = new SimpleServicesManager();
    private final YamlConfiguration config = new YamlConfiguration();
    private RegionManager regions;

    @BeforeEach
    void setup() throws Exception {
        var descriptor = new PluginDescriptionFile(getClass().getResourceAsStream("/plugin.yml"));
        assertEquals(iN_Blocks.class.getName(), descriptor.getMain());
        assertEquals(List.of("WorldEdit"), descriptor.getDepend());
        assertTrue(descriptor.getSoftDepend().containsAll(List.of("WorldGuard", "FactionsUUID", "Lands")));
        when(plugin.getDescription()).thenReturn(descriptor);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(server.getServicesManager()).thenReturn(services);
        var manager = mock(PluginManager.class);
        when(server.getPluginManager()).thenReturn(manager);
        when(player.getWorld()).thenReturn(world);
        when(player.isOp()).thenReturn(true);
        when(world.getMaxHeight()).thenReturn(320);
        when(world.isChunkLoaded(-1, 0)).thenReturn(true);
        var border = mock(WorldBorder.class);
        when(world.getWorldBorder()).thenReturn(border);
        when(border.isInside(any())).thenReturn(true);
        regions = new RegionManager(plugin);
    }

    private void register(String name, BuildProtection hook) {
        var provider = mock(Plugin.class);
        when(provider.getName()).thenReturn(name);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            services.register(BuildProtection.class, hook, provider, ServicePriority.Normal);
        }
    }

    @Test
    void requiredProtectionsAndLiveDenialsEvenForOperators() {
        assertTrue(regions.allows(player, at, Material.CHEST));
        config.set("Options.required-protections", List.of("Claims"));
        assertFalse(regions.allows(player, at, Material.CHEST));
        register("Claims", (p, pos, type) -> true);
        assertTrue(regions.allows(player, at, Material.CHEST));
        register("Border", (p, pos, type) -> type == Material.CHEST || pos.getBlockX() > -4);
        assertTrue(regions.allows(player, at, Material.CHEST));
        assertFalse(regions.allows(player, at, Material.STONE));
        assertTrue(regions.allows(player, at.clone().add(1, 0, 0), Material.STONE));
    }

    @Test
    void brokenProviderBlocksFurtherChanges() {
        register("Broken", (p, pos, type) -> { throw new NoSuchMethodError(); });
        assertFalse(regions.allows(player, at, Material.CHEST));
        assertFalse(regions.allows(player, at, Material.STONE));
    }

    @Test
    void noUnloadedOrOutOfBoundsWrites() {
        assertFalse(regions.allows(player, at.clone().add(0, 250, 0), Material.STONE));
        assertFalse(regions.allows(player, at.clone().add(16, 0, 0), Material.STONE));
        when(world.getWorldBorder().isInside(any())).thenReturn(false);
        assertFalse(regions.allows(player, at, Material.STONE));
    }

    @ParameterizedTest
    @CsvSource({"1,0","-1,0","0,1","0,-1","1,1","1,-1","-1,1","-1,-1"})
    void fiveClearBlocksRequiredOnEverySideAndCorner(int dx, int dz) {
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        plugin.regions = regions;
        var claim = at.clone().add(dx * 5, 0, dz * 5);
        register("Claim", (p, pos, type) -> !pos.equals(claim));
        assertFalse(new BuildClearance(plugin, player).allows(at, Material.STONE));
        claim.add(dx, 0, dz);
        assertTrue(new BuildClearance(plugin, player).allows(at, Material.STONE));
    }

    @Test
    void disabledBufferStillChecksTargetAndChangingRadiusTakesEffectOnNextPass() {
        plugin.regions = regions;
        var claim = at.clone().add(1, 0, 0);
        register("Claim", (p, pos, type) -> !pos.equals(claim));
        config.set("Options.check-radius", 0);
        assertTrue(new BuildClearance(plugin, player).allows(at, Material.STONE));
        assertFalse(new BuildClearance(plugin, player).allows(claim, Material.STONE));
        config.set("Options.check-radius", 1);
        assertFalse(new BuildClearance(plugin, player).allows(at, Material.STONE));
    }

    @Test
    void overlappingSquaresDeduplicateWithoutSkippingOtherMaterialsOrElevations() {
        plugin.regions = regions;
        config.set("Options.check-radius", 1);
        List<Location> calls = new ArrayList<>();
        register("Claim", (p, pos, type) -> {
            calls.add(pos);
            return type != Material.CHEST && pos.getBlockY() == at.getBlockY();
        });
        var pass = new BuildClearance(plugin, player);
        assertTrue(pass.allows(at, Material.STONE));
        assertTrue(pass.allows(at.clone().add(1, 0, 0), Material.STONE));
        assertEquals(12, calls.size());
        assertEquals(12, new HashSet<>(calls).size());
        assertFalse(pass.allows(at, Material.CHEST));
        assertFalse(pass.allows(at.clone().add(0, 1, 0), Material.STONE));
    }

    @Test
    void mixedOrderRangesVisitEachLocationOnceAndSnapshotProvidersOnce() {
        plugin.regions = regions;
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        Set<Location> visited = new HashSet<>();
        register("Claim", (p, pos, type) -> visited.add(pos));
        clearInvocations(server);
        var pass = new BuildClearance(plugin, player);
        for (int z : List.of(0, 19, 9, 8, -2, 12, -1, 5)) {
            assertTrue(pass.allows(at.clone().add(0, 0, z), Material.STONE));
        }
        assertEquals(11 * 32, visited.size());
        verify(server).getServicesManager();
    }

    @Test
    void invalidRadiusNeverWeakensProtection() {
        plugin.regions = regions;
        for (int invalid : List.of(-1, 33, Integer.MAX_VALUE)) {
            config.set("Options.check-radius", invalid);
            assertFalse(new BuildClearance(plugin, player).allows(at, Material.STONE));
        }
    }
}
