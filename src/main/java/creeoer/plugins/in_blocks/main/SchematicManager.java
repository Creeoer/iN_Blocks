package creeoer.plugins.in_blocks.main;

import com.sk89q.worldedit.*;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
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
            throw new IllegalArgumentException("Use 1-64 letters, digits, underscores or hyphens.");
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
            throw new IllegalArgumentException("Ambiguous schematic " + name
                + ". Rename the duplicate files before loading or deleting.");
        }
        if (matches.isEmpty() || !name.equals(stem(matches.getFirst()))) {
            throw new IllegalArgumentException("Unknown schematic: " + name);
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

    BuildSchematic load(String name) throws IOException {
        Path path = file(name);
        var format = ClipboardFormats.findByPath(path);
        if (format == null) throw new IOException("Unknown schematic format: " + name);
        var facing = direction(directions().getString("Schematics." + name), path.toString().endsWith(".schematic"));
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
            return new BuildSchematic(name, facing, size.x(), size.z(), cells, clipboard);
        }
    }

    private void checkSize(Clipboard clipboard) {
        var size = clipboard.getDimensions();
        if ((long) size.x() * size.y() * size.z() > plugin.getConfig().getInt("Options.max-volume", 32768)) {
            throw new IllegalArgumentException("Schematic exceeds Options.max-volume.");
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
            throw new IllegalArgumentException("Transformed selection is too large.");
        }
        var result = new BlockArrayClipboard(region);
        result.setOrigin(BlockVector3.ZERO);
        Operations.complete(holder.createPaste(result).to(BlockVector3.ZERO)
            .copyEntities(false).copyBiomes(false).build());
        return result;
    }

    void create(Player player, String name) throws IOException, WorldEditException {
        validateName(name);
        if (names().stream().anyMatch(name::equalsIgnoreCase)) {
            throw new IllegalArgumentException("Schematic already exists.");
        }
        var session = WorldEdit.getInstance().getSessionManager().get(BukkitAdapter.adapt(player));
        var clipboard = transformed(session.getClipboard());
        var yaml = directions();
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
        var label = "§e" + name + " schematic";
        List<String> lore = new ArrayList<>();
        if (plugin.getConfig().getBoolean("Options.use-lore")) lore.add(label);
        else meta.setDisplayName(label);
        if (survival) schematic.requirements().forEach((m, n) -> lore.add("§6" + n + " " + m));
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
