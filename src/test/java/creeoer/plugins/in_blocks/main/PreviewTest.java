package creeoer.plugins.in_blocks.main;

import creeoer.plugins.in_blocks.events.iNPlaceEvent;
import creeoer.plugins.in_blocks.objects.Lang;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.*;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.*;
import org.junit.jupiter.api.*;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PreviewTest {
    private final iN_Blocks plugin = mock(iN_Blocks.class);
    private final Server server = mock(Server.class);
    private final World world = mock(World.class);
    private final PluginManager manager = mock(PluginManager.class);
    private final BlockData data = mock(BlockData.class);
    private final Material air = mock(Material.class);
    private final ItemStack held = mock(ItemStack.class);
    private Previews previews;

    @BeforeEach
    void setup() throws Exception {
        Lang.setFile(new YamlConfiguration());
        when(air.isAir()).thenReturn(true);
        plugin.schematics = mock(SchematicManager.class);
        plugin.builds = mock(Builds.class);
        plugin.regions = mock(RegionManager.class);
        when(plugin.regions.snapshot()).thenReturn(plugin.regions::allows);
        when(plugin.getServer()).thenReturn(server);
        when(server.getPluginManager()).thenReturn(manager);
        var scheduler = mock(BukkitScheduler.class);
        when(server.getScheduler()).thenReturn(scheduler);
        var task = mock(BukkitTask.class);
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(call -> {
            ((Runnable) call.getArgument(1)).run();
            return task;
        });
        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), anyLong())).thenReturn(task);
        when(plugin.getConfig()).thenReturn(new YamlConfiguration());
        when(plugin.permitted(any(), any())).thenReturn(true);
        when(plugin.regions.allows(any(), any(), any())).thenReturn(true);
        when(held.getAmount()).thenReturn(2);
        when(plugin.schematics.identify(held)).thenReturn("tower");
        when(data.clone()).thenReturn(data);
        when(data.getMaterial()).thenReturn(Material.STONE);
        var plan = new BuildSchematic("tower", Facing.NORTH, 1, 1,
            List.of(new BuildSchematic.Cell(0, 0, 0, data)));
        when(plugin.schematics.load("tower")).thenReturn(plan);
        when(plugin.schematics.matches(held, plan)).thenReturn(true);
        var block = mock(Block.class);
        when(world.getBlockAt(any(Location.class))).thenReturn(block);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        when(block.getType()).thenReturn(air);
        when(block.getRelative(any())).thenReturn(block);
        when(block.getBlockData()).thenReturn(data);
        previews = new Previews(plugin);
    }

    private Player preview(int x) {
        Player p = mock(Player.class);
        var inventory = mock(PlayerInventory.class);
        when(inventory.getItem(EquipmentSlot.HAND)).thenReturn(held);
        when(p.getInventory()).thenReturn(inventory);
        when(p.getUniqueId()).thenReturn(UUID.randomUUID());
        when(p.getWorld()).thenReturn(world);
        when(p.isOnline()).thenReturn(true);
        when(p.getLocation()).thenReturn(new Location(world, x, 65, 0));
        var anchor = mock(Block.class);
        when(anchor.getLocation()).thenReturn(new Location(world, x, 64, 1));
        var before = mock(BlockState.class);
        when(before.getType()).thenReturn(air);
        var event = new BlockPlaceEvent(anchor, before, anchor, held, p, true, EquipmentSlot.HAND);
        previews.place(event);
        assertTrue(event.isCancelled());
        verify(p).sendBlockChange(new Location(world, x, 64, 2), data);
        return p;
    }

    @Test
    void displayOnlyPreviewCanSaveRotationButCanNeverStartConstruction() throws Exception {
        var player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getLocation()).thenReturn(new Location(world, 1.5, 65, 0.5));
        when(player.getWorld()).thenReturn(world);
        when(player.hasPermission("in.preview")).thenReturn(true);
        plugin.previews = previews;
        var commands = new Commands(plugin);
        commands.onCommand(player, null, "in", new String[]{"preview", "tower"});
        verify(player).sendBlockChange(new Location(world, 1, 65, 1), data);
        assertTrue(previews.answer(player, "yes"));
        verify(player).sendMessage(Lang.DISPLAY_ONLY.format());
        verify(player, never()).getInventory();
        verify(plugin.builds, never()).start(any(), any(), any(), any(), any(), anyBoolean());
        assertTrue(previews.answer(player, "rotate"));
        commands.onCommand(player, null, "in", new String[]{"setdirection", "tower"});
        verify(plugin.schematics, never()).setDirection(any(), any());
        when(player.hasPermission("in.setdirection")).thenReturn(true);
        commands.onCommand(player, null, "in", new String[]{"setdirection", "tower"});
        verify(plugin.schematics).setDirection("tower", Facing.WEST);
        assertFalse(previews.uses("tower"));
    }

    @Test
    void savingAnExplicitDirectionLeavesChestPreviewIntact() throws Exception {
        var player = preview(10);
        plugin.previews = previews;
        when(player.hasPermission("in.setdirection")).thenReturn(true);
        new Commands(plugin).onCommand(player, null, "in", new String[]{"setdirection", "tower", "east"});
        verify(plugin.schematics).setDirection("tower", Facing.EAST);
        assertTrue(previews.answer(player, "yes"));
        verify(plugin.builds).start(eq(player), argThat(s -> s.direction() == Facing.NORTH),
            any(), eq(Facing.SOUTH), any(), anyBoolean());
    }

    @Test
    void playersKeepSeparatePlansAndRotateBeforeConfirmation() {
        Player first = preview(10);
        Player second = preview(20);
        assertTrue(previews.answer(first, "rotate"));
        verify(first).sendBlockChange(new Location(world, 9, 64, 1), data);
        assertTrue(previews.answer(second, "cancel"));
        assertFalse(previews.answer(second, "yes"));
        assertTrue(previews.answer(first, "yes"));
        verify(plugin.builds).start(eq(first), argThat(s -> s.getName().equals("tower")), eq(new Location(world, 10, 64, 1)),
            eq(Facing.WEST), argThat(steps -> steps.getFirst().x() == -1 && steps.getFirst().z() == 0), eq(false));
    }

    @Test
    void blockedTurnKeepsPreviousPreviewAndTimeout() {
        Player p = preview(10);
        when(plugin.regions.allows(p, new Location(world, 9, 64, 1), Material.STONE)).thenReturn(false);
        assertTrue(previews.answer(p, "rotate"));
        verify(p, never()).sendBlockChange(new Location(world, 9, 64, 1), data);
        assertTrue(previews.uses("tower"));
        var timeout = org.mockito.ArgumentCaptor.forClass(Runnable.class);
        verify(server.getScheduler()).runTaskLater(eq(plugin), timeout.capture(), anyLong());
        timeout.getValue().run();
        assertFalse(previews.uses("tower"));
        assertFalse(previews.answer(p, "cancel"));
    }

    @Test
    void quitAndWorldChangeReleaseOnlyTheirOwnSessions() {
        Player first = preview(10);
        Player second = preview(20);
        var quit = mock(org.bukkit.event.player.PlayerQuitEvent.class);
        when(quit.getPlayer()).thenReturn(first);
        previews.quit(quit);
        assertFalse(previews.answer(first, "cancel"));
        assertTrue(previews.uses("tower"));
        var changed = mock(org.bukkit.event.player.PlayerChangedWorldEvent.class);
        when(changed.getPlayer()).thenReturn(second);
        previews.changedWorld(changed);
        assertFalse(previews.uses("tower"));
    }

    @Test
    void rotationRechecksBufferEvenWhenTheNewTargetItselfIsAllowed() {
        Player p = preview(10);
        // South preview starts at X 10. Rotating west moves the edge to X 9.
        when(plugin.regions.allows(p, new Location(world, 4, 64, 1), Material.STONE)).thenReturn(false);
        assertTrue(previews.answer(p, "rotate"));
        assertTrue(previews.answer(p, "cancel"));
        assertFalse(previews.answer(p, "yes"));
        verify(plugin.builds, never()).start(any(), any(), any(), any(), any(), anyBoolean());
        verify(held, never()).setAmount(anyInt());
    }

    @Test
    void newClaimInBufferStopsConfirmation() {
        Player p = preview(10);
        when(plugin.regions.allows(p, new Location(world, 15, 64, 7), Material.STONE)).thenReturn(false);
        assertTrue(previews.answer(p, "yes"));
        verify(plugin.builds, never()).start(any(), any(), any(), any(), any(), anyBoolean());
        verify(held, never()).setAmount(anyInt());
    }

    @Test
    void permissionRevokedOnFarBlockBetweenPreviewAndConfirmation() {
        Player p = preview(-8);
        when(plugin.regions.allows(p, new Location(world, -8, 64, 2), Material.STONE)).thenReturn(false);
        assertTrue(previews.answer(p, "yes"));
        verify(plugin.builds, never()).start(any(), any(), any(), any(), any(), anyBoolean());
        verify(held, never()).setAmount(anyInt());
    }

    @Test
    void switchedItemCannotConfirm() {
        Player p = preview(0);
        when(p.getInventory().getItem(EquipmentSlot.HAND)).thenReturn(null);
        assertTrue(previews.answer(p, "yes"));
        verify(plugin.builds, never()).start(any(), any(), any(), any(), any(), anyBoolean());
        verify(held, never()).setAmount(anyInt());
    }

    @Test
    void eventCancellationConsumesNothing() {
        Player p = preview(0);
        doAnswer(call -> {
            ((iNPlaceEvent) call.getArgument(0)).setCancelled(true);
            return null;
        }).when(manager).callEvent(any(iNPlaceEvent.class));
        assertTrue(previews.answer(p, "yes"));
        verify(plugin.builds, never()).start(any(), any(), any(), any(), any(), anyBoolean());
        verify(held, never()).setAmount(anyInt());
    }

    @Test
    void previewUsesConfiguredTimeAndDirectionText() {
        var language = new YamlConfiguration();
        language.set("messages.preview", "&a%d / %n");
        language.set("directions.SOUTH", "South");
        Lang.setFile(language);
        Player player = preview(10);
        verify(player).sendMessage("§aSouth / 10");
    }
}
