package creeoer.plugins.in_blocks.main;

enum Facing {
    SOUTH, WEST, NORTH, EAST;

    static Facing fromYaw(float yaw) {
        return values()[Math.floorMod(Math.round((yaw % 360) / 90f), 4)];
    }

    Facing turn(int quarters) {
        return values()[Math.floorMod(ordinal() + quarters, 4)];
    }
}
