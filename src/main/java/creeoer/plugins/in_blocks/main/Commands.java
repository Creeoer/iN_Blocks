package creeoer.plugins.in_blocks.main;

import com.sk89q.worldedit.EmptyClipboardException;
import com.sk89q.worldedit.IncompleteRegionException;
import com.sk89q.worldedit.WorldEditException;
import creeoer.plugins.in_blocks.objects.Lang;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;

final class Commands implements CommandExecutor {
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

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            Lang.COMMANDS.send(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sender instanceof Player p && Set.of("yes", "rotate", "cancel").contains(sub)) {
            if (!plugin.previews.answer(p, sub) && !(sub.equals("cancel") && plugin.builds.cancel(p))) {
                Lang.NO_ACTIVE.send(p);
            }
            return true;
        }
        if (!Set.of("list", "reload", "create", "setdirection", "delete", "give").contains(sub)) return usage(sender, Lang.COMMANDS);
        if (!sender.hasPermission("in." + (sub.equals("delete") ? "remove" : sub))) {
            Lang.NO_PERM.send(sender);
            return true;
        }
        try {
            switch (sub) {
                case "list" -> {
                    var names = plugin.schematics.names();
                    if (names.isEmpty()) Lang.LIST_EMPTY.send(sender);
                    else Lang.LIST.send(sender, String.join(", ", names));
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
                        direction = Facing.fromYaw(player.getLocation().getYaw());
                    } else {
                        return usage(sender, Lang.DIRECTION_USAGE);
                    }
                    plugin.schematics.setDirection(args[1], direction);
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
