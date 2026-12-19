package creeoer.plugins.in_blocks.main;

import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.*;
import org.bukkit.block.structure.StructureRotation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FacingTest {
    @ParameterizedTest
    @CsvSource({"0,SOUTH", "90,WEST", "180,NORTH", "-90,EAST", "-180,NORTH", "270,EAST",
        "45,WEST", "44.99,SOUTH", "-45,SOUTH", "-45.01,EAST", "405,WEST", "-450,EAST"})
    void minecraftYaw(float yaw, Facing expected) {
        assertEquals(expected, Facing.fromYaw(yaw));
    }

    @Test
    void legacyDirectionIsCorrectedOnlyOnce() {
        assertEquals(Facing.SOUTH, SchematicManager.direction("NORTH", true));
        assertEquals(Facing.EAST, SchematicManager.direction("WEST", true));
        assertEquals(Facing.WEST, SchematicManager.direction("WEST", false));
        assertEquals(Facing.NORTH, SchematicManager.direction(null, true));
    }

    @Test
    void asymmetricFootprintAndBlockDataRotateTogether() {
        var order = List.of(Facing.NORTH, Facing.EAST, Facing.SOUTH, Facing.WEST);
        var rotations = List.of(StructureRotation.NONE, StructureRotation.CLOCKWISE_90,
            StructureRotation.CLOCKWISE_180, StructureRotation.COUNTERCLOCKWISE_90);
        for (var source : order) {
            for (var target : order) {
                int turns = Math.floorMod(order.indexOf(target) - order.indexOf(source), 4);
                Set<Facing.Offset> occupied = new HashSet<>();
                for (int x = 0; x < 4; x++) {
                    for (int z = 0; z < 3; z++) {
                        var orig = source.offset(x, z, 4, 3, source);
                        var result = source.offset(x, z, 4, 3, target);
                        for (int i = 0; i < turns; i++) orig = new Facing.Offset(-orig.z(), orig.x());
                        assertEquals(orig, result);
                        assertTrue(occupied.add(result));
                        assertTrue(switch (target) {
                            case NORTH -> result.z() < 0;
                            case EAST -> result.x() > 0;
                            case SOUTH -> result.z() > 0;
                            case WEST -> result.x() < 0;
                        });
                    }
                }
                BlockData original = mock(BlockData.class);
                BlockData copy = mock(BlockData.class);
                when(original.clone()).thenReturn(copy);
                var schematic = new BuildSchematic("test", source, 4, 3,
                    List.of(new BuildSchematic.Cell(2, 1, 1, original)));
                var step = schematic.plan(target, false).getFirst();
                assertEquals(source.offset(2, 1, 4, 3, target), new Facing.Offset(step.x(), step.z()));
                assertSame(copy, step.data());
                verify(copy).rotate(rotations.get(turns));
                verify(original, never()).rotate(any());
            }
        }
    }

    @Test
    void exampleDoorAndRightCorner() {
        assertEquals(new Facing.Offset(0, -1), Facing.NORTH.offset(1, 1, 3, 2, Facing.NORTH));
        assertEquals(new Facing.Offset(1, 0), Facing.NORTH.offset(1, 1, 3, 2, Facing.EAST));
        assertEquals(new Facing.Offset(2, 1), Facing.NORTH.offset(2, 0, 3, 2, Facing.EAST));
    }

    @Test
    void multiBlockCosts() {
        var door = mock(Door.class);
        when(door.getHalf()).thenReturn(Door.Half.TOP, Door.Half.BOTTOM);
        assertEquals(0, BuildSchematic.costCount(door));
        assertEquals(1, BuildSchematic.costCount(door));
        var stairs = mock(Stairs.class);
        when(stairs.getHalf()).thenReturn(Stairs.Half.TOP);
        assertEquals(1, BuildSchematic.costCount(stairs));
        var slab = mock(Slab.class);
        when(slab.getType()).thenReturn(Slab.Type.DOUBLE);
        assertEquals(2, BuildSchematic.costCount(slab));
    }

    @Test
    void invalidInput() {
        for (String name : List.of("..", "../base", "foo.bar", "folder\\file", "", "x".repeat(65))) {
            assertThrows(IllegalArgumentException.class, () -> SchematicManager.validateName(name));
        }
        for (String amount : List.of("0", "-2", "65", "oops", "100000000000")) {
            assertThrows(IllegalArgumentException.class, () -> Commands.amount(amount));
        }
        assertEquals(64, Commands.amount("64"));
    }
}
