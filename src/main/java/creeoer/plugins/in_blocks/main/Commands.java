package creeoer.plugins.in_blocks.main;

import com.sk89q.worldedit.EmptyClipboardException;
import com.sk89q.worldedit.IncompleteRegionException;
import com.sk89q.worldedit.WorldEditException;
import creeoer.plugins.in_blocks.objects.Lang;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import java.util.logging.Level;

final class Commands implements TabExecutor {
    private static final List<String> COMMANDS = List.of("create", "setdirection", "preview", "info",
        "list", "give", "delete", "reload");
    private static final List<String> REPLIES = List.of("yes", "rotate", "cancel");
    private static final List<String> RESTRICTED = List.of("preview", "info", "setdirection");
    private static final int PAGE_SIZE = 10;
    private final iN_Blocks plugin;

    Commands(iN_Blocks plugin) { this.plugin = plugin; }

    static int amount(String value) {
        try {
            int n = Integer.parseInt(value);
            if (n >= 1 && n <= 64) return n;
        } catch (NumberFormatException ignored) {}
        throw Lang.INVALID_AMOUNT.problem();
    }

    private boolean usage(CommandSender sender, Lang help) {
        Lang.SYNTAX.send(sender);
        help.send(sender);
        return true;
    }

    private static boolean allowed(CommandSender sender, String sub) {
        return COMMANDS.contains(sub) && sender.hasPermission("in." + (sub.equals("delete") ? "remove" : sub));
    }

    private boolean visible(CommandSender sender, String name) {
        return !(sender instanceof Player player) || plugin.permitted(player, name);
    }

    private List<String> names(CommandSender sender) throws IOException {
        return plugin.schematics.names().stream().filter(name -> visible(sender, name)).toList();
    }

    private static int pages(int size) { return Math.max(1, Math.ceilDiv(size, PAGE_SIZE)); }

    private static <T> List<T> page(CommandSender sender, List<T> items, String[] args, int index) {
        int pages = pages(items.size());
        int number = 1;
        if (args.length > index) {
            try {
                number = Integer.parseInt(args[index]);
            } catch (NumberFormatException e) {
                throw Lang.INVALID_PAGE.problem(pages);
            }
        }
        if (number < 1 || number > pages) throw Lang.INVALID_PAGE.problem(pages);
        if (pages > 1) Lang.PAGE.send(sender, number, pages);
        int start = (number - 1) * PAGE_SIZE;
        return items.subList(start, Math.min(start + PAGE_SIZE, items.size()));
    }

    private void info(CommandSender sender, String[] args) throws IOException {
        var schematic = plugin.schematics.load(args[1]);
        Lang.INFO.send(sender, plugin.schematics.filename(args[1]), schematic.sizeX, schematic.sizeY,
            schematic.sizeZ, schematic.blockCount(), schematic.direction());
        var costs = List.copyOf(schematic.requirements().entrySet());
        for (var cost : page(sender, costs, args, 2)) {
            Lang.INFO_MATERIAL.send(sender, cost.getValue(), cost.getKey());
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 0) return List.of();
        String prefix = args[args.length - 1];
        try {
            return suggestions(sender, args).stream()
                .filter(value -> value.regionMatches(true, 0, prefix, 0, prefix.length())).toList();
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Cannot list schematics", e);
            return List.of();
        }
    }

    private List<String> suggestions(CommandSender sender, String[] args) throws IOException {
        if (args.length == 1) {
            var result = new ArrayList<String>();
            for (String sub : COMMANDS) {
                if (!(sender instanceof Player) && (sub.equals("preview") || sub.equals("create"))) continue;
                if (allowed(sender, sub)) result.add(sub);
            }
            if (sender instanceof Player) result.addAll(REPLIES);
            return result;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (!allowed(sender, sub)) return List.of();
        if (args.length == 2) {
            if (RESTRICTED.contains(sub)) return names(sender);
            return switch (sub) {
                case "delete" -> plugin.schematics.names();
                case "give" -> plugin.getServer().getOnlinePlayers().stream()
                    .filter(p -> !(sender instanceof Player viewer) || viewer.canSee(p)).map(Player::getName).toList();
                case "list" -> IntStream.rangeClosed(1, pages(names(sender).size())).mapToObj(Integer::toString).toList();
                default -> List.of();
            };
        }
        if (args.length == 3) {
            return switch (sub) {
                case "give" -> plugin.schematics.names();
                case "create" -> List.of("clipboard", "selection");
                case "setdirection" -> List.of("north", "south", "east", "west");
                default -> List.of();
            };
        }
        if (args.length == 4 && sub.equals("give")) return List.of("1", "8", "16", "32", "64");
        return List.of();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            Lang.COMMANDS.send(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sender instanceof Player p && REPLIES.contains(sub)) {
            if (!plugin.previews.answer(p, sub) && !(sub.equals("cancel") && plugin.builds.cancel(p))) {
                Lang.NO_ACTIVE.send(p);
            }
            return true;
        }
        if (!COMMANDS.contains(sub)) return usage(sender, Lang.COMMANDS);
        if (!allowed(sender, sub) || (args.length >= 2 && RESTRICTED.contains(sub) && !visible(sender, args[1]))) {
            Lang.NO_PERM.send(sender);
            return true;
        }
        try {
            switch (sub) {
                case "list" -> {
                    if (args.length > 2) return usage(sender, Lang.LIST_USAGE);
                    var names = names(sender);
                    if (names.isEmpty()) Lang.LIST_EMPTY.send(sender);
                    else Lang.LIST.send(sender, String.join(", ", page(sender, names, args, 1)));
                }
                case "info" -> {
                    if (args.length < 2 || args.length > 3) return usage(sender, Lang.INFO_USAGE);
                    info(sender, args);
                }
                case "preview" -> {
                    if (args.length != 2) return usage(sender, Lang.PREVIEW_USAGE);
                    if (!(sender instanceof Player player)) throw Lang.CONSOLE.problem();
                    plugin.previews.preview(player, args[1]);
                }
                case "create" -> {
                    if (args.length < 2 || args.length > 3) return usage(sender, Lang.CREATE_USAGE);
                    if (!(sender instanceof Player player)) {
                        Lang.CONSOLE.send(sender);
                        return true;
                    }
                    var source = args.length == 2 ? SchematicManager.Source.AUTO : switch (args[2].toLowerCase(Locale.ROOT)) {
                        case "selection" -> SchematicManager.Source.SELECTION;
                        case "clipboard" -> SchematicManager.Source.CLIPBOARD;
                        default -> throw Lang.CREATE_USAGE.problem();
                    };
                    plugin.schematics.create(player, args[1], source);
                    Lang.CREATE.send(player, args[1], Facing.fromYaw(player.getLocation().getYaw()));
                }
                case "setdirection" -> {
                    if (args.length < 2 || args.length > 3) return usage(sender, Lang.DIRECTION_USAGE);
                    Facing direction;
                    if (args.length == 3) {
                        try {
                            direction = Facing.valueOf(args[2].toUpperCase(Locale.ROOT));
                        } catch (IllegalArgumentException e) {
                            throw Lang.INVALID_DIRECTION.problem();
                        }
                    } else if (sender instanceof Player player) {
                        direction = plugin.previews.reference(player, args[1]);
                    } else {
                        return usage(sender, Lang.DIRECTION_USAGE);
                    }
                    plugin.schematics.setDirection(args[1], direction);
                    if (sender instanceof Player player) plugin.previews.closeDisplay(player, args[1]);
                    Lang.DIRECTION_SAVED.send(sender, args[1], direction);
                }
                case "delete" -> {
                    if (args.length != 2) return usage(sender, Lang.DELETE_USAGE);
                    if (plugin.builds.uses(args[1]) || plugin.previews.uses(args[1])) {
                        throw Lang.IN_USE.problem(args[1]);
                    }
                    plugin.schematics.delete(args[1]);
                    Lang.DELETE.send(sender, args[1]);
                }
                case "give" -> {
                    if (args.length < 3 || args.length > 4) return usage(sender, Lang.GIVE_USAGE);
                    Player target = plugin.getServer().getPlayerExact(args[1]);
                    if (target == null) throw Lang.OFFLINE.problem(args[1]);
                    int count = args.length == 4 ? amount(args[3]) : 1;
                    var stack = plugin.schematics.item(args[2], count);
                    target.getInventory().addItem(stack).values().forEach(extra ->
                        target.getWorld().dropItemNaturally(target.getLocation(), extra));
                    Lang.GIVE.send(sender, count, args[2], target.getName());
                }
                case "reload" -> {
                    if (plugin.reloadSettings()) Lang.RELOAD.send(sender);
                    else Lang.RELOAD_FAILED.send(sender);
                }
            }
        } catch (IncompleteRegionException e) {
            Lang.NO_SELECTION.send(sender);
        } catch (EmptyClipboardException e) {
            Lang.EMPTY_CLIPBOARD.send(sender);
        } catch (Lang.Problem e) {
            e.send(sender);
        } catch (IOException | WorldEditException | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Could not " + sub, e);
            Lang.COMMAND_FAILED.send(sender);
        }
        return true;
    }
}
