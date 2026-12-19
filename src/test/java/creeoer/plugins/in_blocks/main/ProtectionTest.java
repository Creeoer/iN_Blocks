package creeoer.plugins.in_blocks.main;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.*;
import org.junit.jupiter.api.*;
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
}
