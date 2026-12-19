package creeoer.plugins.in_blocks.main;

import com.sk89q.worldedit.EmptyClipboardException;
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

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) return false;
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (!Set.of("list", "reload", "create", "delete").contains(sub)) return false;
        if (!sender.hasPermission("in." + (sub.equals("delete") ? "remove" : sub))) {
            sender.sendMessage(Lang.NO_PERM.toString());
            return true;
        }
        try {
            switch (sub) {
                case "list" -> {
                    var names = plugin.schematics.names();
                    sender.sendMessage(names.isEmpty() ? "No schematics." : String.join(", ", names));
                }
                case "create" -> {
                    if (args.length != 2) return false;
                    if (!(sender instanceof Player player)) {
                        sender.sendMessage(Lang.CONSOLE.toString());
                        return true;
                    }
                    plugin.schematics.create(player, args[1]);
                    player.sendMessage(Lang.CREATE.toString().replace("%s", args[1])
                        .replace("%d", Facing.fromYaw(player.getLocation().getYaw()).name()));
                }
                case "delete" -> {
                    if (args.length != 2) return false;
                    plugin.schematics.delete(args[1]);
                    sender.sendMessage(Lang.DELETE.toString().replace("%s", args[1]));
                }
                case "reload" -> {
                    plugin.reloadSettings();
                    sender.sendMessage("Reloaded settings.");
                }
            }
        } catch (EmptyClipboardException e) {
            sender.sendMessage(Lang.EMPTY_CLIPBOARD.toString());
        } catch (IllegalArgumentException e) {
            sender.sendMessage("§c" + e.getMessage());
        } catch (IOException | WorldEditException | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Could not " + sub, e);
            sender.sendMessage("§cCommand failed. See server log.");
        }
        return true;
    }
}
