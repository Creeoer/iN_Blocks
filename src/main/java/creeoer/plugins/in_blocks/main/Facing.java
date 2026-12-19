package creeoer.plugins.in_blocks.main;

import org.bukkit.block.structure.StructureRotation;

enum Facing {
    SOUTH(0, 1), WEST(-1, 0), NORTH(0, -1), EAST(1, 0);

    private static final StructureRotation[] ROTATIONS = {
        StructureRotation.NONE, StructureRotation.CLOCKWISE_90,
        StructureRotation.CLOCKWISE_180, StructureRotation.COUNTERCLOCKWISE_90
    };
    private final int x, z;

    Facing(int x, int z) {
        this.x = x;
        this.z = z;
    }

    static Facing fromYaw(float yaw) {
        return values()[Math.floorMod(Math.round((yaw % 360) / 90f), 4)];
    }

    Facing turn(int quarters) {
        return values()[Math.floorMod(ordinal() + quarters, 4)];
    }

    StructureRotation rotationTo(Facing target) {
        return ROTATIONS[Math.floorMod(target.ordinal() - ordinal(), 4)];
    }

    record Offset(int x, int z) {}

    // Project onto the author's forward/right axes. Keep the near edge one
    // block beyond the chest, with an even-width extra column on the right.
    Offset offset(int column, int row, int width, int depth, Facing target) {
        int alongX = x < 0 ? width - 1 - column : column;
        int alongZ = z < 0 ? depth - 1 - row : row;
        int forward = 1 + (x == 0 ? alongZ : alongX);
        int right = x == 0
            ? (z > 0 ? width - 1 - column : column) - (width - 1) / 2
            : (x < 0 ? depth - 1 - row : row) - (depth - 1) / 2;
        return new Offset(forward * target.x - right * target.z,
                          forward * target.z + right * target.x);
    }
}
