package creeoer.plugins.in_blocks.main;

import creeoer.plugins.in_blocks.objects.Lang;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.ChatColor;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.io.IOException;

final class Shop implements Listener {
    private final iN_Blocks plugin;
    Shop(iN_Blocks plugin) { this.plugin = plugin; }

    private String label() { return plugin.getConfig().getString("Options.sign-name", "§b[§eiN_Blocks§b]"); }

    private boolean enabled() { return plugin.getConfig().getBoolean("Options.economy-enabled"); }

    private static int price(String line) {
        int price = Integer.parseInt(line);
        if (price < 0) throw new IllegalArgumentException();
        return price;
    }

    @EventHandler(ignoreCancelled = true)
    public void define(SignChangeEvent event) {
        if (!enabled() || event.getSide() != Side.FRONT || !ChatColor.stripColor(label()).equalsIgnoreCase(
                ChatColor.stripColor(event.getLine(0)))) return;
        try {
            if (!event.getPlayer().hasPermission("in.sign.define")) throw new IllegalArgumentException();
            price(event.getLine(1));
            plugin.schematics.load(event.getLine(2));
            event.setLine(0, label());
            event.getPlayer().sendMessage(Lang.VALID_SIGN.toString());
        } catch (IllegalArgumentException | IOException e) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Lang.INVALID_SIGN.toString());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void buy(PlayerInteractEvent event) {
        if (!enabled() || event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK
                || !(event.getClickedBlock().getState() instanceof Sign sign)) return;
        var front = sign.getSide(Side.FRONT);
        if (sign.getTargetSide(event.getPlayer()) != front || !label().equals(front.getLine(0))) return;
        event.setCancelled(true);
        var player = event.getPlayer();
        if (!player.hasPermission("in.sign.use")) {
            player.sendMessage(Lang.NO_PERM.toString());
            return;
        }
        var economy = plugin.getServer().getServicesManager().load(Economy.class);
        if (economy == null || player.getInventory().firstEmpty() == -1) {
            player.sendMessage("Shop unavailable or inventory full.");
            return;
        }
        try {
            int cost = price(front.getLine(1));
            String name = front.getLine(2);
            if (!plugin.permitted(player, name)) {
                player.sendMessage(Lang.NO_PERM.toString());
                return;
            }
            var item = plugin.schematics.item(name, 1);
            if (!economy.withdrawPlayer(player, cost).transactionSuccess()) {
                player.sendMessage(Lang.AFFORD.toString());
                return;
            }
            player.getInventory().addItem(item).values().forEach(extra ->
                player.getWorld().dropItemNaturally(player.getLocation(), extra));
            player.sendMessage(Lang.BUY.toString());
        } catch (IllegalArgumentException | IOException e) {
            player.sendMessage(Lang.INVALID_SIGN.toString());
        }
    }
}
