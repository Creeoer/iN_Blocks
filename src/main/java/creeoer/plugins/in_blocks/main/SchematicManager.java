package creeoer.plugins.in_blocks.main;

import creeoer.plugins.in_blocks.objects.Lang;
import com.sk89q.worldedit.*;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.function.operation.ForwardExtentCopy;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.session.ClipboardHolder;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.io.*;
import java.nio.file.*;
import java.util.*;

final class SchematicManager {
    private final iN_Blocks plugin;
    private final Path dir, index;
    private final NamespacedKey key, revision;

    SchematicManager(iN_Blocks plugin) throws IOException {
        this.plugin = plugin;
        Path root = plugin.getDataFolder().toPath();
        dir = Files.createDirectories(root.resolve("schematics"));
        index = root.resolve("schematics.yml");
        key = new NamespacedKey(plugin, "schematic");
        revision = new NamespacedKey(plugin, "revision");
    }

    static void validateName(String name) {
        if (name == null || !name.matches("[a-zA-Z0-9_-]{1,64}")) {
            throw Lang.INVALID_NAME.problem();
        }
    }

    private List<Path> files() throws IOException {
        try (var files = Files.list(dir)) {
            return files.filter(Files::isRegularFile)
                .filter(p -> p.getFileName().toString().matches("[a-zA-Z0-9_-]{1,64}[.](schem|schematic)"))
                .toList();
        }
    }

    private static String stem(Path path) {
        String name = path.getFileName().toString();
        return name.substring(0, name.indexOf('.'));
    }

    List<String> names() throws IOException {
        return files().stream().map(SchematicManager::stem).distinct().sorted().toList();
    }

    private Path file(String name) throws IOException {
        validateName(name);
        var matches = files().stream().filter(p -> name.equalsIgnoreCase(stem(p))).toList();
        if (matches.size() > 1) {
            throw Lang.AMBIGUOUS_NAME.problem(name);
        }
        if (matches.isEmpty() || !name.equals(stem(matches.getFirst()))) {
            throw Lang.UNKNOWN.problem(name);
        }
        return matches.getFirst();
    }

    private YamlConfiguration directions() throws IOException {
        var yaml = new YamlConfiguration();
        try {
            if (Files.exists(index)) yaml.load(index.toFile());
        } catch (InvalidConfigurationException e) {
            throw new IOException("Invalid schematics.yml", e);
        }
        return yaml;
    }

    static Facing direction(String value, boolean legacy) {
        if (value == null) return Facing.NORTH;
        Facing facing = Facing.valueOf(value.toUpperCase(Locale.ROOT));
        // 1.6 recorded yaw zero as NORTH instead of SOUTH.
        return legacy ? facing.turn(2) : facing;
    }

    String filename(String name) throws IOException {
        return file(name).getFileName().toString();
    }

    BuildSchematic load(String name) throws IOException {
        Path path = file(name);
        var format = ClipboardFormats.findByPath(path);
        if (format == null) throw new IOException("Unknown schematic format: " + name);
        var yaml = directions();
        var facing = direction(yaml.getString("Schematics." + name), path.toString().endsWith(".schematic"));
        var override = yaml.getString("Directions." + name);
        try (var input = new BufferedInputStream(Files.newInputStream(path));
             var reader = format.getReader(input)) {
            Clipboard clipboard = reader.read();
            checkSize(clipboard);
            var min = clipboard.getMinimumPoint();
            var size = clipboard.getDimensions();
            List<BuildSchematic.Cell> cells = new ArrayList<>();
            for (var point : clipboard.getRegion()) {
                var state = clipboard.getBlock(point);
                if (state.getBlockType().getMaterial().isAir()) continue;
                var local = point.subtract(min);
                cells.add(new BuildSchematic.Cell(local.x(), local.y(), local.z(), BukkitAdapter.adapt(state)));
            }
            var schematic = new BuildSchematic(name, facing, size.x(), size.z(), cells, clipboard);
            return override == null ? schematic : schematic.withDirection(direction(override, false));
        }
    }

    private void checkSize(Clipboard clipboard) {
        var size = clipboard.getDimensions();
        if ((long) size.x() * size.y() * size.z() > plugin.getConfig().getInt("Options.max-volume", 32768)) {
            throw Lang.TOO_LARGE.problem();
        }
    }

    private Clipboard transformed(ClipboardHolder holder) throws WorldEditException {
        Clipboard source = holder.getClipboard();
        checkSize(source);
        var transform = holder.getTransform();
        if (transform.isIdentity()) return source;

        // Bake WorldEdit //rotate and //flip into a new clipboard, leaving the session alone.
        BlockVector3 min = null, max = null;
        for (var point : source.getRegion()) {
            var dest = transform.apply(point.subtract(source.getOrigin()).toVector3()).round().toBlockPoint();
            min = min == null ? dest : min.getMinimum(dest);
            max = max == null ? dest : max.getMaximum(dest);
        }
        var region = new CuboidRegion(min, max);
        if (region.getVolume() > plugin.getConfig().getInt("Options.max-volume", 32768)) {
            throw Lang.TRANSFORMED_TOO_LARGE.problem();
        }
        var result = new BlockArrayClipboard(region);
        result.setOrigin(BlockVector3.ZERO);
        Operations.complete(holder.createPaste(result).to(BlockVector3.ZERO)
            .copyEntities(false).copyBiomes(false).build());
        return result;
    }

    void setDirection(String name, Facing facing) throws IOException {
        file(name);
        var yaml = directions();
        // Preserve the original Schematics entry used by 2.0.0 items and jobs.
        yaml.set("Directions." + name, facing.name());
        save(yaml, index);
    }

    enum Source { AUTO, CLIPBOARD, SELECTION }

    private Clipboard capture(Player player, Source source) throws WorldEditException {
        var actor = BukkitAdapter.adapt(player);
        var session = WorldEdit.getInstance().getSessionManager().get(actor);
        if (source != Source.SELECTION) {
            try {
                return transformed(session.getClipboard());
            } catch (EmptyClipboardException e) {
                if (source == Source.CLIPBOARD) throw e;
            }
        }

        if (!player.hasPermission("worldedit.clipboard.copy")) throw Lang.NO_PERM.problem();
        var region = session.getSelection(actor.getWorld());
        var min = region.getMinimumPoint();
        var max = region.getMaximumPoint();
        long limit = plugin.getConfig().getInt("Options.max-volume", 32768);
        // Bound the backing array even for non-cuboid selections.
        long area = (1L + max.x() - min.x()) * (1L + max.z() - min.z());
        if (area > limit || area * (1L + max.y() - min.y()) > limit) throw Lang.TOO_LARGE.problem();
        var world = player.getWorld();
        if (min.y() < world.getMinHeight() || max.y() >= world.getMaxHeight()) throw Lang.UNAVAILABLE.problem();
        for (int x = min.x() >> 4; x <= max.x() >> 4; x++) {
            for (int z = min.z() >> 4; z <= max.z() >> 4; z++) {
                if (!world.isChunkLoaded(x, z)) throw Lang.UNAVAILABLE.problem();
            }
        }
        var result = new BlockArrayClipboard(region);
        var copy = new ForwardExtentCopy(actor.getWorld(), region, result, min);
        copy.setCopyingEntities(false);
        Operations.complete(copy);
        return result;
    }

    void create(Player player, String name, Source source) throws IOException, WorldEditException {
        validateName(name);
        if (names().stream().anyMatch(name::equalsIgnoreCase)) {
            throw Lang.ALREADY_EXISTS.problem(name);
        }
        var clipboard = capture(player, source);
        boolean empty = true;
        for (var point : clipboard.getRegion()) {
            if (!clipboard.getBlock(point).getBlockType().getMaterial().isAir()) {
                empty = false;
                break;
            }
        }
        if (empty) throw Lang.EMPTY_SCHEMATIC.problem();
        var yaml = directions();
        yaml.set("Directions." + name, null);
        yaml.set("Schematics." + name, Facing.fromYaw(player.getLocation().getYaw()).name());
        Path out = dir.resolve(name + ".schem");
        Path temp = Files.createTempFile(dir, "saving-", ".tmp");
        try {
            try (var stream = new BufferedOutputStream(Files.newOutputStream(temp));
                 var writer = BuiltInClipboardFormat.SPONGE_V3_SCHEMATIC.getWriter(stream)) {
                writer.write(clipboard);
            }
            Files.move(temp, out);
            try {
                save(yaml, index);
            } catch (IOException e) {
                Files.delete(out);
                throw e;
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static void save(YamlConfiguration data, Path path) throws IOException {
        Path temp = Files.createTempFile(path.getParent(), "saving-", ".tmp");
        try {
            data.save(temp.toFile());
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    void delete(String name) throws IOException {
        Path path = file(name);
        var yaml = directions();
        Files.delete(path);
        yaml.set("Directions." + name, null);
        yaml.set("Schematics." + name, null);
        save(yaml, index);
    }

    ItemStack item(String name, int amount) throws IOException {
        return item(load(name), amount, plugin.survival());
    }

    ItemStack item(BuildSchematic schematic, int amount, boolean survival) {
        String name = schematic.getName();
        var stack = new ItemStack(Material.CHEST, amount);
        var meta = stack.getItemMeta();
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, name);
        meta.getPersistentDataContainer().set(revision, PersistentDataType.STRING, schematic.revision());
        var label = Lang.LABEL.format(name);
        List<String> lore = new ArrayList<>();
        if (plugin.getConfig().getBoolean("Options.use-lore")) lore.add(label);
        else meta.setDisplayName(label);
        if (survival) schematic.requirements().forEach((m, n) -> lore.add(Lang.MATERIAL.format(n, m)));
        meta.setLore(lore);
        stack.setItemMeta(meta);
        return stack;
    }

    String identify(ItemStack stack) {
        if (stack == null || stack.getType() != Material.CHEST || !stack.hasItemMeta()) return null;
        return stack.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    boolean matches(ItemStack stack, BuildSchematic schematic) {
        return schematic.getName().equals(identify(stack)) && schematic.revision().equals(
            stack.getItemMeta().getPersistentDataContainer().get(revision, PersistentDataType.STRING));
    }
}
