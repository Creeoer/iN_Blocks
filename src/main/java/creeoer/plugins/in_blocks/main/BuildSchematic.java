package creeoer.plugins.in_blocks.main;

import com.sk89q.worldedit.extent.clipboard.Clipboard;
import org.bukkit.Location;
import org.bukkit.block.data.BlockData;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

public final class BuildSchematic {
    record Cell(int x, int y, int z, BlockData data) {}
    public final int sizeX, sizeY, sizeZ;
    private final Clipboard region;
    record Step(int x, int y, int z, BlockData data) {
        Location at(Location anchor) {
            return anchor.clone().add(x, y, z);
        }
    }

    private final String name;
    private final Facing author;
    private final int width, depth;
    private final List<Cell> cells;

    BuildSchematic(String name, Facing author, int width, int depth, List<Cell> cells) {
        this(name, author, width, depth, cells, null);
    }

    BuildSchematic(String name, Facing author, int width, int depth, List<Cell> cells, Clipboard region) {
        if (cells.isEmpty()) throw new IllegalArgumentException("Empty schematic.");
        this.region = region;
        sizeX = width;
        sizeZ = depth;
        sizeY = region == null ? cells.stream().mapToInt(Cell::y).max().orElseThrow() + 1
            : region.getDimensions().y();
        this.name = name;
        this.author = author;
        this.width = width;
        this.depth = depth;
        this.cells = cells.stream().sorted(Comparator.comparingInt(Cell::y)
            .thenComparingInt(Cell::x).thenComparingInt(Cell::z)).toList();
    }

    /** WorldEdit 7 source clipboard. Changes to it do not change the placement plan. */
    public Clipboard getRegion() { return region; }

    /** Legacy list of non-air block types, including repeated entries. */
    public List<String> getBlockRequirements() {
        return cells.stream().map(c -> c.data.getMaterial().name()).sorted().toList();
    }

    // Bind issued items to the actual layout, independent of the file encoding.
    String revision() {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update((author + ":" + sizeX + ":" + sizeY + ":" + sizeZ + "\n").getBytes(StandardCharsets.UTF_8));
            for (Cell cell : cells) {
                String entry = cell.x + ":" + cell.y + ":" + cell.z + ":" + cell.data.getAsString() + "\n";
                digest.update(entry.getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public String getName() { return name; }

    List<Step> plan(Facing target) {
        List<Step> result = new ArrayList<>(cells.size());
        var rotation = author.rotationTo(target);
        for (Cell cell : cells) {
            var pos = author.offset(cell.x, cell.z, width, depth, target);
            BlockData data = cell.data.clone();
            data.rotate(rotation);
            result.add(new Step(pos.x(), cell.y, pos.z(), data));
        }
        return List.copyOf(result);
    }
}
