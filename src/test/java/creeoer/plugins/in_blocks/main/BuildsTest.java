package creeoer.plugins.in_blocks.main;

import creeoer.plugins.in_blocks.objects.Lang;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.persistence.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BuildsTest {
    @Test
    void restartResumesRotatedPlanWithoutReplayingOrBypassingNewClaim(@TempDir Path dir) throws Exception {
        var plugin = mock(iN_Blocks.class);
        var server = mock(Server.class);
        var world = mock(World.class);
        var player = mock(Player.class);
        var anchor = new Location(world, 2, 65, 3);
        var id = UUID.randomUUID();
        when(plugin.getName()).thenReturn("iN_Blocks");
        when(plugin.getDataFolder()).thenReturn(dir.toFile());
        when(plugin.getServer()).thenReturn(server);
        when(player.getUniqueId()).thenReturn(id);
        when(player.isOnline()).thenReturn(true);
        when(player.getWorld()).thenReturn(world);
        when(server.getPlayer(id)).thenReturn(player);
        when(world.getName()).thenReturn("test");
        when(plugin.permitted(player, "hut")).thenReturn(true);
        var config = new YamlConfiguration();
        config.set("Options.blocksPerSecond", 20);
        Lang.setFile(config);
        when(plugin.getConfig()).thenReturn(config);
        plugin.schematics = mock(SchematicManager.class);
        plugin.regions = mock(RegionManager.class);
        when(plugin.regions.snapshot()).thenReturn(plugin.regions::allows);
        when(plugin.regions.allows(any(), any(), any())).thenReturn(true);

        var data = mock(BlockData.class);
        when(data.getAsString()).thenReturn("minecraft:stone");
        when(data.getMaterial()).thenReturn(Material.STONE);
        when(data.clone()).thenReturn(data);
        var schematic = new BuildSchematic("hut", Facing.NORTH, 1, 1, List.of(
            new BuildSchematic.Cell(0, 1, 0, data), new BuildSchematic.Cell(0, 0, 0, data)));
        when(plugin.schematics.load("hut")).thenReturn(schematic);

        var base = mock(Block.class);
        var chest = mock(Chest.class);
        var container = mock(PersistentDataContainer.class);
        var token = new AtomicReference<String>();
        doAnswer(call -> {
            token.set(call.getArgument(2));
            return null;
        }).when(container).set(any(), eq(PersistentDataType.STRING), anyString());
        when(container.get(any(), eq(PersistentDataType.STRING))).thenAnswer(call -> token.get());
        when(chest.getPersistentDataContainer()).thenReturn(container);
        when(chest.update(false, false)).thenReturn(true);
        when(base.getState()).thenReturn(chest);
        when(world.getBlockAt(anchor)).thenReturn(base);
        var bottom = mock(Block.class);
        var top = mock(Block.class);
        var air = mock(Material.class);
        when(air.isAir()).thenReturn(true);
        when(bottom.getType()).thenReturn(air);
        when(top.getType()).thenReturn(air);
        var second = anchor.clone().add(1, 1, 0);
        when(world.getBlockAt(anchor.clone().add(1, 0, 0))).thenReturn(bottom);
        when(world.getBlockAt(second)).thenReturn(top);

        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld("test")).thenReturn(world);
            var builds = new Builds(plugin);
            assertTrue(builds.start(player, "hut", anchor, Facing.EAST, schematic.plan(Facing.EAST, false), false));
            builds.tick();
            verify(bottom).setBlockData(data, false);
            assertTrue(builds.save());

            var resumed = new Builds(plugin);
            assertTrue(resumed.has(player));
            when(plugin.regions.allows(player, second, Material.STONE)).thenReturn(false);
            resumed.tick();
            verify(top, never()).setBlockData(any(), anyBoolean());
            when(plugin.regions.allows(player, second, Material.STONE)).thenReturn(true);
            var nearby = second.clone().add(-5, 0, 5);
            when(plugin.regions.allows(player, nearby, Material.STONE)).thenReturn(false);
            for (int i = 0; i < 20; i++) resumed.tick();
            verify(top, never()).setBlockData(any(), anyBoolean());
            when(plugin.regions.allows(player, nearby, Material.STONE)).thenReturn(true);
            for (int i = 0; i < 20; i++) resumed.tick();
            verify(top).setBlockData(data, false);
            verify(bottom, times(1)).setBlockData(data, false);
            assertFalse(new Builds(plugin).has(player));
        }
    }
}
