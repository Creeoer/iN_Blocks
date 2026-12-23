package creeoer.plugins.in_blocks.main;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CatalogueTest {
    @Test
    void ambiguousNameCannotLoadOrDeleteEitherFormat(@TempDir Path dir) throws Exception {
        var plugin = mock(iN_Blocks.class);
        when(plugin.getName()).thenReturn("iN_Blocks");
        when(plugin.getDataFolder()).thenReturn(dir.toFile());
        var manager = new SchematicManager(plugin);
        var modern = Files.createFile(dir.resolve("schematics/a.schem"));
        var legacy = Files.createFile(dir.resolve("schematics/a.schematic"));
        var index = Files.writeString(dir.resolve("schematics.yml"), "Schematics:\n  a: EAST\n");
        assertThrows(IllegalArgumentException.class, () -> manager.load("a"));
        assertThrows(IllegalArgumentException.class, () -> manager.delete("a"));
        assertTrue(Files.exists(modern) && Files.exists(legacy));
        assertTrue(Files.readString(index).contains("EAST"));
        Files.delete(modern);
        manager.delete("a");
        assertEquals(List.of(), manager.names());
        assertFalse(Files.readString(index).contains("EAST"));
    }

    @Test
    void correctionsPreserveLegacyMetadataAndAreRemovedOnDelete(@TempDir Path dir) throws Exception {
        var plugin = mock(iN_Blocks.class);
        when(plugin.getName()).thenReturn("iN_Blocks");
        when(plugin.getDataFolder()).thenReturn(dir.toFile());
        var manager = new SchematicManager(plugin);
        Files.createFile(dir.resolve("schematics/hut.schematic"));
        var index = Files.writeString(dir.resolve("schematics.yml"), "Schematics:\n  hut: EAST\n");
        manager.setDirection("hut", Facing.NORTH);
        var yaml = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(index.toFile());
        assertEquals("EAST", yaml.getString("Schematics.hut"));
        assertEquals("NORTH", yaml.getString("Directions.hut"));
        assertThrows(IllegalArgumentException.class, () -> manager.setDirection("missing", Facing.NORTH));
        manager.delete("hut");
        assertFalse(Files.readString(index).contains("hut"));
    }

    @Test
    void eventAccessorsPreserveSourceDimensionsIncludingAir() {
        var clipboard = mock(com.sk89q.worldedit.extent.clipboard.Clipboard.class);
        var size = com.sk89q.worldedit.math.BlockVector3.at(3, 9, 2);
        when(clipboard.getDimensions()).thenReturn(size);
        var data = mock(org.bukkit.block.data.BlockData.class);
        when(data.getMaterial()).thenReturn(org.bukkit.Material.STONE);
        var cell = new BuildSchematic.Cell(0, 0, 0, data);
        var schematic = new BuildSchematic("hut", Facing.WEST, 3, 2, List.of(cell), clipboard);
        assertSame(clipboard, schematic.getRegion());
        assertEquals(List.of(3, 9, 2), List.of(schematic.sizeX, schematic.sizeY, schematic.sizeZ));
        assertEquals(List.of("STONE"), schematic.getBlockRequirements());
    }

    @Test
    void sourceRevisionChangesWhenSameNameIsReused() {
        var data = mock(org.bukkit.block.data.BlockData.class);
        var cell = new BuildSchematic.Cell(0, 0, 0, data);
        var north = new BuildSchematic("hut", Facing.NORTH, 1, 1, List.of(cell));
        var south = new BuildSchematic("hut", Facing.SOUTH, 1, 1, List.of(cell));
        when(data.getAsString()).thenReturn("minecraft:stone");
        var original = north.revision();
        assertNotEquals(original, south.revision());
        when(data.getAsString()).thenReturn("minecraft:sand");
        assertNotEquals(original, north.revision());
    }
}
