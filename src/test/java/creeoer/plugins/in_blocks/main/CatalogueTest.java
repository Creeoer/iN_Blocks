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
}
