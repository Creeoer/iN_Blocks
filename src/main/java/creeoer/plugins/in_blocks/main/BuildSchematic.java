package creeoer.plugins.in_blocks.main;

import org.bukkit.block.data.BlockData;

import java.util.*;

public final class BuildSchematic {
    record Cell(int x, int y, int z, BlockData data) {}
    private final String name;
    private final Facing author;
    private final int width, depth;
    private final List<Cell> cells;

    BuildSchematic(String name, Facing author, int width, int depth, List<Cell> cells) {
        if (cells.isEmpty()) throw new IllegalArgumentException("Empty schematic.");
        this.name = name;
        this.author = author;
        this.width = width;
        this.depth = depth;
        this.cells = cells.stream().sorted(Comparator.comparingInt(Cell::y)
            .thenComparingInt(Cell::x).thenComparingInt(Cell::z)).toList();
    }

    public String getName() { return name; }
}
