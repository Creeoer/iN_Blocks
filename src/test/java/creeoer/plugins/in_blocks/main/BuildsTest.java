package creeoer.plugins.in_blocks.main;

import creeoer.plugins.in_blocks.objects.Lang;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.event.block.BlockBreakEvent;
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
    private iN_Blocks plugin;
    private Server server;
    private World world;
    private Player player;
    private Location anchor;
    private UUID id;
    private YamlConfiguration config;
    private BlockData data;
    private BuildSchematic schematic;
    private Block base;
    private Chest chest;
    private Block bottom;
    private Block top;
    private Material air;
    private Location second;
    private org.mockito.MockedStatic<Bukkit> bukkit;

    @org.junit.jupiter.api.BeforeEach
    void setup(@TempDir Path dir) throws Exception {
        plugin = mock(iN_Blocks.class);
        server = mock(Server.class);
        world = mock(World.class);
        player = mock(Player.class);
        anchor = new Location(world, 2, 65, 3);
        id = UUID.randomUUID();
        when(plugin.getName()).thenReturn("iN_Blocks");
        when(plugin.getDataFolder()).thenReturn(dir.toFile());
        when(plugin.getServer()).thenReturn(server);
        when(player.getUniqueId()).thenReturn(id);
        when(player.isOnline()).thenReturn(true);
        when(player.getWorld()).thenReturn(world);
        when(server.getPlayer(id)).thenReturn(player);
        when(world.getName()).thenReturn("test");
        when(plugin.permitted(player, "hut")).thenReturn(true);
        config = new YamlConfiguration();
        config.set("Options.blocksPerSecond", 20);
        Lang.setFile(config);
        when(plugin.getConfig()).thenReturn(config);
        plugin.schematics = mock(SchematicManager.class);
        plugin.regions = mock(RegionManager.class);
        when(plugin.regions.snapshot()).thenReturn(plugin.regions::allows);
        when(plugin.regions.allows(any(), any(), any())).thenReturn(true);

        data = mock(BlockData.class);
        when(data.getAsString()).thenReturn("minecraft:stone");
        when(data.getMaterial()).thenReturn(Material.STONE);
        when(data.clone()).thenReturn(data);
        schematic = new BuildSchematic("hut", Facing.NORTH, 1, 1, List.of(
            new BuildSchematic.Cell(0, 1, 0, data), new BuildSchematic.Cell(0, 0, 0, data)));
        when(plugin.schematics.load("hut")).thenReturn(schematic);

        base = mock(Block.class);
        chest = mock(Chest.class);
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
        when(base.getLocation()).thenReturn(anchor);

        when(world.getBlockAt(anchor)).thenReturn(base);
        bottom = mock(Block.class);
        top = mock(Block.class);
        air = mock(Material.class);
        when(air.isAir()).thenReturn(true);
        when(base.getType()).thenReturn(air);
        when(bottom.getType()).thenReturn(air);
        when(bottom.getBlockData()).thenReturn(data);
        when(top.getType()).thenReturn(air);
        second = anchor.clone().add(1, 1, 0);
        when(world.getBlockAt(anchor.clone().add(1, 0, 0))).thenReturn(bottom);
        when(world.getBlockAt(second)).thenReturn(top);

        when(plugin.getLogger()).thenReturn(mock(java.util.logging.Logger.class));
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(() -> Bukkit.getWorld("test")).thenReturn(world);
    }

    @org.junit.jupiter.api.AfterEach
    void cleanup() {
        if (bukkit != null) bukkit.close();
    }

    @Test
    void restartResumesRotatedPlanWithoutReplayingOrBypassingNewClaim() throws Exception {
        var builds = new Builds(plugin);
        assertTrue(builds.start(player, schematic, anchor, Facing.EAST, schematic.plan(Facing.EAST, false), false));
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

    @Test
    void directionChangesPreserveIssuedItemsAndPinnedPlansAcrossRestart() throws Exception {
        var corrected = schematic.withDirection(Facing.WEST);
        assertEquals(schematic.revision(), corrected.revision());
        var builds = new Builds(plugin);
        var steps = corrected.plan(Facing.EAST, false);
        assertTrue(builds.start(player, corrected, anchor, Facing.EAST, steps, false));
        when(plugin.schematics.load("hut")).thenReturn(schematic.withDirection(Facing.SOUTH));
        clearInvocations(data);
        var resumed = new Builds(plugin);
        verify(data, atLeastOnce()).rotate(Facing.WEST.rotationTo(Facing.EAST));
        assertTrue(resumed.cancel(player));
    }

    @Test
    void failedLastCancellationRetriesEvenWhileIdle() throws Exception {
        var builds = new Builds(plugin);
        assertTrue(builds.start(player, schematic, anchor, Facing.EAST, schematic.plan(Facing.EAST, false), false));
        try (var files = mockStatic(SchematicManager.class)) {
            files.when(() -> SchematicManager.save(any(), any())).thenThrow(new java.io.IOException("full disk"));
            assertTrue(builds.cancel(player));
        }
        assertTrue(new Builds(plugin).has(player));
        for (int i = 0; i < 101; i++) builds.tick();
        assertFalse(new Builds(plugin).has(player));
    }

    @Test
    void oneMissingPlanIsPreservedWhileOtherPlayersCanStartAndSave() throws Exception {
        var builds = new Builds(plugin);
        assertTrue(builds.start(player, schematic, anchor, Facing.EAST, schematic.plan(Facing.EAST, false), false));
        when(plugin.schematics.load("hut")).thenThrow(new java.io.IOException("missing"));
        var resumed = new Builds(plugin);
        assertTrue(resumed.has(player));
        assertTrue(resumed.uses("hut"));
        var otherPlan = new BuildSchematic("other", Facing.NORTH, 1, 1,
            List.of(new BuildSchematic.Cell(0, 0, 0, data)));
        assertFalse(resumed.start(player, otherPlan, anchor, Facing.EAST, otherPlan.plan(Facing.EAST, false), false));
        var other = mock(Player.class);
        when(other.getUniqueId()).thenReturn(UUID.randomUUID());
        var another = anchor.clone().add(10, 0, 0);
        when(world.getBlockAt(another)).thenReturn(base);
        assertTrue(resumed.start(other, otherPlan, another, Facing.EAST, otherPlan.plan(Facing.EAST, false), false));
        assertTrue(resumed.cancel(other));
        doReturn(schematic).when(plugin.schematics).load("hut");
        var repaired = new Builds(plugin);
        assertTrue(repaired.has(player));
        assertTrue(repaired.cancel(player));
    }

    @Test
    void westFacingBedRequiresPaymentAndBothPermissionsBeforeEitherWrite() throws Exception {
        var supplies = mock(org.bukkit.inventory.Inventory.class);
        when(chest.getBlockInventory()).thenReturn(supplies);
        var head = mock(Bed.class);
        var foot = mock(Bed.class);
        var material = mock(Material.class);
        when(material.isItem()).thenReturn(true);
        when(foot.getPlacementMaterial()).thenReturn(material);
        when(foot.getMaterial()).thenReturn(material);
        when(head.getMaterial()).thenReturn(material);
        when(head.clone()).thenReturn(head);
        when(foot.clone()).thenReturn(foot);
        when(head.getPart()).thenReturn(Bed.Part.HEAD);
        when(foot.getPart()).thenReturn(Bed.Part.FOOT);
        var bed = new BuildSchematic("bed", Facing.WEST, 2, 1, List.of(
            new BuildSchematic.Cell(0, 0, 0, head), new BuildSchematic.Cell(1, 0, 0, foot)));
        when(head.getFacing()).thenReturn(org.bukkit.block.BlockFace.WEST);
        when(foot.getFacing()).thenReturn(org.bukkit.block.BlockFace.WEST);
        var steps = bed.plan(Facing.WEST, true);
        assertSame(foot, steps.getFirst().data());
        assertEquals(1, steps.getFirst().count());
        assertEquals(0, steps.getLast().count());
        var firstAt = steps.getFirst().at(anchor);
        var lastAt = steps.getLast().at(anchor);
        when(world.getBlockAt(firstAt)).thenReturn(bottom);
        when(world.getBlockAt(lastAt)).thenReturn(top);
        var builds = new Builds(plugin);
        assertTrue(builds.start(player, schematic, anchor, Facing.WEST, steps, true));
        try (var items = mockConstruction(ItemStack.class)) {
            builds.tick();
            verify(bottom, never()).setBlockData(any(), anyBoolean());
            verify(top, never()).setBlockData(any(), anyBoolean());
            when(supplies.containsAtLeast(any(), eq(1))).thenReturn(true);
            when(plugin.regions.allows(player, lastAt, material)).thenReturn(false);
            for (int i = 0; i < 20; i++) builds.tick();
            verify(bottom, never()).setBlockData(any(), anyBoolean());
            verify(supplies, never()).removeItem(any(ItemStack[].class));
            when(plugin.regions.allows(player, lastAt, material)).thenReturn(true);
            for (int i = 0; i < 20; i++) builds.tick();
            verify(bottom).setBlockData(foot, false);
            verify(top).setBlockData(head, false);
            verify(supplies).removeItem(any(ItemStack[].class));
            assertFalse(builds.has(player));
        }
    }

    @Test
    void emptyChestPausesThenSpendsOneSupplyPerPlacedBlock() throws Exception {
        config.set("messages.pause-materials", "&dSupply %m x%n");
        var supplies = mock(Inventory.class);
        when(chest.getBlockInventory()).thenReturn(supplies);
        var builds = new Builds(plugin);
        var steps = List.of(new BuildSchematic.Step(1, 0, 0, data, Material.STONE, 1),
            new BuildSchematic.Step(1, 1, 0, data, Material.STONE, 1));
        assertTrue(builds.start(player, schematic, anchor, Facing.EAST, steps, true));
        try (var items = mockConstruction(ItemStack.class)) {
            builds.tick();
            verify(bottom, never()).setBlockData(any(), anyBoolean());
            verify(player).sendMessage("§dSupply STONE x1");
            verify(supplies, never()).removeItem(any(ItemStack[].class));
            when(supplies.containsAtLeast(any(), eq(1))).thenReturn(true);
            for (int i = 0; i < 22; i++) builds.tick();
            verify(bottom).setBlockData(data, false);
            verify(top).setBlockData(data, false);
            verify(supplies, times(2)).removeItem(any(ItemStack[].class));
            assertFalse(builds.has(player));
        }
    }

    private BlockBreakEvent breaking(Player actor) {
        var event = mock(BlockBreakEvent.class);
        when(event.getPlayer()).thenReturn(actor);
        when(event.getBlock()).thenReturn(base);
        return event;
    }

    @Test
    void ownerBreakAfterRestartRestoresAirAndReturnsOnlySpentAndUnusedItemsOnce() throws Exception {
        var inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        var supplies = mock(Inventory.class);
        when(chest.getBlockInventory()).thenReturn(supplies);
        var token = mock(ItemStack.class);
        var unused = mock(ItemStack.class);
        when(unused.clone()).thenReturn(unused);
        when(supplies.getContents()).thenReturn(new ItemStack[]{null, unused});
        when(supplies.containsAtLeast(any(), eq(1))).thenReturn(true);
        when(plugin.schematics.item(schematic, 1, true)).thenReturn(token);
        var cost = mock(Material.class);
        when(cost.name()).thenReturn("STONE");
        when(cost.isItem()).thenReturn(true);
        when(cost.getMaxStackSize()).thenReturn(64);
        when(data.getPlacementMaterial()).thenReturn(cost);
        var builds = new Builds(plugin);
        assertTrue(builds.start(player, schematic, anchor, Facing.EAST, schematic.plan(Facing.EAST, true), true));
        try (var items = mockConstruction(ItemStack.class)) {
            builds.tick();
            verify(bottom).setBlockData(data, false);
            assertTrue(builds.save());
            var resumed = new Builds(plugin);
            var event = breaking(player);
            resumed.protect(event);
            verify(event).setCancelled(true);
            verify(bottom).setType(Material.AIR, false);
            verify(top, never()).setType(any(), anyBoolean());
            verify(base).setType(Material.AIR, false);
            verify(supplies).clear();
            verify(inventory).addItem(token);
            verify(inventory).addItem(unused);
            assertEquals(2, items.constructed().size());
            verify(inventory).addItem(items.constructed().getLast());
            resumed.protect(breaking(player));
            verify(inventory, times(3)).addItem(any(ItemStack[].class));
            assertFalse(new Builds(plugin).has(player));
        }
    }

    @Test
    void changedBlockClaimOrOtherPlayerCannotTriggerRefund() throws Exception {
        var builds = new Builds(plugin);
        assertTrue(builds.start(player, schematic, anchor, Facing.EAST, schematic.plan(Facing.EAST, false), false));
        builds.tick();
        var other = mock(Player.class);
        when(other.getUniqueId()).thenReturn(UUID.randomUUID());
        var denied = breaking(other);
        builds.protect(denied);
        verify(denied).setCancelled(true);
        var blocked = breaking(player);
        when(blocked.isCancelled()).thenReturn(true);
        builds.protect(blocked);
        var first = anchor.clone().add(1, 0, 0);
        when(plugin.regions.allows(player, first, Material.STONE)).thenReturn(false);
        builds.protect(breaking(player));
        when(plugin.regions.allows(player, first, Material.STONE)).thenReturn(true);
        var changed = mock(BlockData.class);
        when(changed.getAsString()).thenReturn("minecraft:diamond_block");
        when(bottom.getBlockData()).thenReturn(changed);
        builds.protect(breaking(player));
        verify(base, never()).setType(Material.AIR, false);
        verify(bottom, never()).setType(any(), anyBoolean());
        verify(player, never()).getInventory();
        assertTrue(builds.has(player));
    }

    @Test
    void failedRollbackSaveKeepsTheChestAndAllowsRetryWithoutDuplicatingItems() throws Exception {
        var supplies = mock(Inventory.class);
        when(supplies.getContents()).thenReturn(new ItemStack[0]);
        when(chest.getBlockInventory()).thenReturn(supplies);
        var token = mock(ItemStack.class);
        when(plugin.schematics.item(schematic, 1, false)).thenReturn(token);
        var inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        var dropped = new HashMap<Integer, ItemStack>();
        dropped.put(0, token);
        when(inventory.addItem(token)).thenReturn(dropped);
        when(player.getLocation()).thenReturn(anchor);
        var builds = new Builds(plugin);
        assertTrue(builds.start(player, schematic, anchor, Facing.EAST, schematic.plan(Facing.EAST, false), false));
        try (var files = mockStatic(SchematicManager.class)) {
            files.when(() -> SchematicManager.save(any(), any())).thenThrow(new java.io.IOException("full disk"));
            builds.protect(breaking(player));
        }
        assertTrue(builds.has(player));
        verify(base, never()).setType(Material.AIR, false);
        verifyNoInteractions(inventory);
        builds.protect(breaking(player));
        verify(world).dropItemNaturally(anchor, token);
        verify(base).setType(Material.AIR, false);
        assertFalse(builds.has(player));
    }
}
