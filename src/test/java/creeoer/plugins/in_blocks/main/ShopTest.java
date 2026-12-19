package creeoer.plugins.in_blocks.main;

import creeoer.plugins.in_blocks.objects.Lang;
import net.milkbowl.vault.economy.*;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.sign.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ShopTest {
    iN_Blocks plugin = mock(iN_Blocks.class);
    Player player = mock(Player.class);
    PlayerInventory inventory = mock(PlayerInventory.class);
    PlayerInteractEvent event = mock(PlayerInteractEvent.class);
    Economy economy = mock(Economy.class);
    ItemStack item = mock(ItemStack.class);
    Shop shop = new Shop(plugin);

    @BeforeEach
    void setup() throws Exception {
        var config = new YamlConfiguration();
        config.set("Options.economy-enabled", true);
        config.set("Options.sign-name", "[iN_Blocks]");
        Lang.setFile(config);
        when(plugin.getConfig()).thenReturn(config);
        var server = mock(Server.class);
        var services = mock(ServicesManager.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getServicesManager()).thenReturn(services);
        when(services.load(Economy.class)).thenReturn(economy);
        when(event.getHand()).thenReturn(EquipmentSlot.HAND);
        when(event.getAction()).thenReturn(Action.RIGHT_CLICK_BLOCK);
        when(event.getPlayer()).thenReturn(player);
        var block = mock(Block.class);
        var sign = mock(Sign.class);
        var front = mock(SignSide.class);
        when(event.getClickedBlock()).thenReturn(block);
        when(block.getState()).thenReturn(sign);
        when(sign.getSide(Side.FRONT)).thenReturn(front);
        when(sign.getTargetSide(player)).thenReturn(front);
        when(plugin.permitted(player, "kiosk")).thenReturn(true);
        when(front.getLine(0)).thenReturn("[iN_Blocks]");
        when(front.getLine(1)).thenReturn("25");
        when(front.getLine(2)).thenReturn("kiosk");
        when(player.getInventory()).thenReturn(inventory);
        when(player.hasPermission("in.sign.use")).thenReturn(true);
        plugin.schematics = mock(SchematicManager.class);
        when(plugin.schematics.item("kiosk", 1)).thenReturn(item);
        when(inventory.addItem(item)).thenReturn(new HashMap<>());
        when(economy.withdrawPlayer(player, 25)).thenReturn(new EconomyResponse(25, 25, EconomyResponse.ResponseType.SUCCESS, null));
    }

    @Test
    void backOfSignCannotCharge() {
        var sign = (Sign)event.getClickedBlock().getState();
        var blank = mock(SignSide.class);
        when(sign.getSide(Side.BACK)).thenReturn(blank);
        when(sign.getTargetSide(player)).thenReturn(blank);
        when(blank.getLine(0)).thenReturn("");
        shop.buy(event);
        verifyNoInteractions(economy);
        verify(event, never()).setCancelled(true);
    }

    @Test
    void disabledShopLeavesSignAlone() {
        plugin.getConfig().set("Options.economy-enabled", false);
        shop.buy(event);
        var edit  =  mock(org.bukkit.event.block.SignChangeEvent.class);
        shop.define(edit);
        verifyNoInteractions(edit);
        verify(event, never()).setCancelled(true);
        verifyNoInteractions(economy);
    }

    @Test
    void chargesOnceAndDeliversOne() {
        plugin.getConfig().set("messages.buy", "&bBought %s!");
        shop.buy(event);
        verify(player).sendMessage("§bBought kiosk!");
        verify(economy).withdrawPlayer(player, 25);
        verify(inventory).addItem(item);
    }

    @Test
    void noItemOnFailedPayment() {
        when(economy.withdrawPlayer(player, 25)).thenReturn(new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "insufficient"));
        shop.buy(event);
        verify(inventory, never()).addItem(any(ItemStack[].class));
    }

    @Test
    void fullInventoryNoCharge() {
        when(inventory.firstEmpty()).thenReturn(-1);
        shop.buy(event);
        verifyNoInteractions(economy);
    }

    @Test
    void missingPermissionNoCharge() {
        when(player.hasPermission("in.sign.use")).thenReturn(false);
        shop.buy(event);
        verifyNoInteractions(economy);
    }

    @Test
    void deletedSchematicNoCharge() throws Exception {
        when(plugin.schematics.item("kiosk", 1)).thenThrow(new IllegalArgumentException());
        shop.buy(event);
        verifyNoInteractions(economy);
    }

    @Test
    void deniedSchematicCannotChargeBuyer() {
        when(plugin.permitted(player, "kiosk")).thenReturn(false);
        shop.buy(event);
        verifyNoInteractions(economy);
    }
}
