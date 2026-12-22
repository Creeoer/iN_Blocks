package creeoer.plugins.in_blocks.main;

import creeoer.plugins.in_blocks.objects.Lang;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Candle;
import org.bukkit.block.data.type.FlowerBed;
import org.bukkit.block.data.type.LeafLitter;
import org.bukkit.block.data.type.PinkPetals;
import org.bukkit.block.data.type.SeaPickle;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Snow;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.block.data.type.TurtleEgg;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

public final class BuildSchematic {
    record Cell(int x, int y, int z, BlockData data) {}
    public final int sizeX, sizeY, sizeZ;
    private final Clipboard region;
    record Step(int x, int y, int z, BlockData data, Material cost, int count) {
        boolean paired() {
            return data instanceof Bed || (data instanceof Bisected && !(data instanceof Stairs || data instanceof TrapDoor));
        }

        boolean secondary() {
            return data instanceof Bed bed ? bed.getPart() == Bed.Part.HEAD
                : paired() && ((Bisected) data).getHalf() == Bisected.Half.TOP;
        }

        Location at(Location anchor) {
            return anchor.clone().add(x, y, z);
        }
    }

    private final String name;
    private final Facing original, author;
    private final int width, depth;
    private final List<Cell> cells;

    BuildSchematic(String name, Facing author, int width, int depth, List<Cell> cells) {
        this(name, author, width, depth, cells, null);
    }

    BuildSchematic(String name, Facing author, int width, int depth, List<Cell> cells, Clipboard region) {
        if (cells.isEmpty()) throw Lang.EMPTY_SCHEMATIC.problem();
        this.region = region;
        sizeX = width;
        sizeZ = depth;
        sizeY = region == null ? cells.stream().mapToInt(Cell::y).max().orElseThrow() + 1
            : region.getDimensions().y();
        this.name = name;
        this.original = this.author = author;
        this.width = width;
        this.depth = depth;
        this.cells = cells.stream().sorted(Comparator.comparingInt(Cell::y)
            .thenComparingInt(Cell::x).thenComparingInt(Cell::z)).toList();
    }

    private BuildSchematic(BuildSchematic source, Facing direction) {
        name = source.name;
        region = source.region;
        width = sizeX = source.sizeX;
        sizeY = source.sizeY;
        depth = sizeZ = source.sizeZ;
        cells = source.cells;
        original = source.original;
        author = direction;
    }

    int blockCount() { return cells.size(); }
    Facing direction() { return author; }
    Facing originalDirection() { return original; }

    BuildSchematic withDirection(Facing direction) {
        return direction == author ? this : new BuildSchematic(this, direction);
    }

    /** WorldEdit 7 source clipboard. Changes to it do not change the placement plan. */
    public Clipboard getRegion() { return region; }

    /** Legacy list of non-air block types, including repeated entries. */
    public List<String> getBlockRequirements() {
        return cells.stream().map(c -> c.data.getMaterial().name()).sorted().toList();
    }

    // Keep the 2.0.0 item fingerprint even when an admin corrects the direction.
    String revision() {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update((original + ":" + sizeX + ":" + sizeY + ":" + sizeZ + "\n").getBytes(StandardCharsets.UTF_8));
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

    List<Step> plan(Facing target, boolean survival) {
        List<Step> result = new ArrayList<>(cells.size());
        var rotation = author.rotationTo(target);
        for (Cell cell : cells) {
            var pos = author.offset(cell.x, cell.z, width, depth, target);
            BlockData data = cell.data.clone();
            data.rotate(rotation);
            int count = survival ? costCount(data) : 0;
            Material cost = count == 0 ? null : data.getPlacementMaterial();
            if (count > 0 && (cost == null || !cost.isItem() || cost.isAir())) {
                throw Lang.NO_SURVIVAL_ITEM.problem(data.getMaterial());
            }
            result.add(new Step(pos.x(), cell.y, pos.z(), data, cost, count));
        }
        return groupPairs(result);
    }

    private record Position(int x, int y, int z) {}

    // The scheduler advances over a whole pair at once, always paid half first.
    private static List<Step> groupPairs(List<Step> steps) {
        Map<Position, Step> halves = new HashMap<>();
        for (var step : steps) {
            if (step.secondary()) halves.put(new Position(step.x, step.y, step.z), step);
        }
        List<Step> ordered = new ArrayList<>(steps.size());
        for (var first : steps) {
            if (first.secondary()) continue;
            ordered.add(first);
            if (!first.paired()) continue;

            Position other = new Position(first.x, first.y + 1, first.z);
            if (first.data instanceof Bed bed) {
                var face = bed.getFacing();
                other = new Position(first.x + face.getModX(), first.y, first.z + face.getModZ());
            }
            Step second = halves.remove(other);
            if (second == null || first.data.getMaterial() != second.data.getMaterial()
                    || (first.data instanceof Bed bed && (!(second.data instanceof Bed head)
                        || bed.getFacing() != head.getFacing()))) {
                throw Lang.MISMATCHED_HALF.problem(first.data.getMaterial());
            }
            ordered.add(second);
        }
        if (!halves.isEmpty()) throw Lang.UNPAIRED_HALF.problem();
        return List.copyOf(ordered);
    }

    // In 1.21.4 only pink petals existed. Resolve the newer interfaces once,
    // before checking any block, so old servers never execute those instanceof checks.
    private static final boolean HAS_FLOWER_BEDS = hasFlowerBeds();

    private static boolean hasFlowerBeds() {
        try {
            Class.forName("org.bukkit.block.data.type.FlowerBed");
            Class.forName("org.bukkit.block.data.type.LeafLitter");
            return true;
        } catch (ClassNotFoundException absent) {
            return false;
        }
    }

    static int costCount(BlockData data) {
        if (data instanceof Bed bed && bed.getPart() == Bed.Part.HEAD) return 0;
        if (data instanceof Bisected half && half.getHalf() == Bisected.Half.TOP
                && !(data instanceof Stairs || data instanceof TrapDoor)) {
            return 0;
        }
        if (data instanceof Candle candle) return candle.getCandles();
        if (data instanceof SeaPickle pickles) return pickles.getPickles();
        if (data instanceof TurtleEgg eggs) return eggs.getEggs();
        if (HAS_FLOWER_BEDS) {
            if (data instanceof FlowerBed flowers) return flowers.getFlowerAmount();
            if (data instanceof LeafLitter leaves) return leaves.getSegmentAmount();
        } else if (data instanceof PinkPetals petals) {
            return petals.getFlowerAmount();
        }
        if (data instanceof Snow snow) return snow.getLayers();
        if (data instanceof Slab slab && slab.getType() == Slab.Type.DOUBLE) return 2;
        return 1;
    }

    Map<Material, Integer> requirements() {
        Map<Material, Integer> totals = new TreeMap<>(Comparator.comparing(Material::name));
        for (Step step : plan(author, true)) {
            if (step.count > 0) totals.merge(step.cost, step.count, Integer::sum);
        }
        return totals;
    }
}
