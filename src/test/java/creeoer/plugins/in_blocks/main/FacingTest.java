package creeoer.plugins.in_blocks.main;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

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
    void invalidInput() {
        for (String name : List.of("..", "../base", "foo.bar", "folder\\file", "", "x".repeat(65))) {
            assertThrows(IllegalArgumentException.class, () -> SchematicManager.validateName(name));
        }
    }
}
