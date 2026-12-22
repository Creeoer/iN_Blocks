package creeoer.plugins.in_blocks.main;

import creeoer.plugins.in_blocks.objects.Lang;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LangTest {
    private final YamlConfiguration language = new YamlConfiguration();

    @BeforeEach
    void setup() { Lang.setFile(language); }

    @AfterEach
    void reset() { Lang.setFile(new YamlConfiguration()); }

    @Test
    void bundledDefaultsCoverEveryMessageAndRetainOriginalColors() {
        for (var key : Lang.values()) assertTrue(key.format().startsWith("§"), key.name());
        for (var key : new Lang[]{Lang.PREVIEW, Lang.COMPLETE, Lang.RELOAD, Lang.VALID_SIGN})
            assertTrue(key.format().startsWith("§a"), key.name());
        for (var key : new Lang[]{Lang.SUCCESS_PLACE, Lang.REFUND, Lang.LIST, Lang.LABEL})
            assertTrue(key.format().startsWith("§e"), key.name());
        for (var key : new Lang[]{Lang.CREATE, Lang.DELETE, Lang.BUY, Lang.GIVE_USAGE})
            assertTrue(key.format().startsWith("§b"), key.name());
        for (var key : new Lang[]{Lang.NO_PERM, Lang.BAD_PLACE, Lang.CANCEL, Lang.INVALID_SIGN, Lang.AFFORD})
            assertTrue(key.format().startsWith("§c"), key.name());
        assertEquals("§62 STONE", Lang.MATERIAL.format(2, "STONE"));
        assertEquals("§bSaved hut facing NORTH.", Lang.CREATE.format("hut", Facing.NORTH));
    }

    @Test
    void explicitDirectionAcceptsMixedCaseAndRejectsInvalidInput() throws Exception {
        var plugin = mock(iN_Blocks.class);
        plugin.schematics = mock(SchematicManager.class);
        var sender = mock(CommandSender.class);
        var commands = new Commands(plugin);
        var args = new String[]{"setdirection", "hut", "weST"};
        commands.onCommand(sender, null, "in", args);
        verify(sender).sendMessage(Lang.NO_PERM.format());
        when(sender.hasPermission("in.setdirection")).thenReturn(true);
        commands.onCommand(sender, null, "in", args);
        verify(plugin.schematics).setDirection("hut", Facing.WEST);
        args[2] = "up";
        commands.onCommand(sender, null, "in", args);
        verify(sender).sendMessage(Lang.INVALID_DIRECTION.format());
        verifyNoMoreInteractions(plugin.schematics);
    }

    @Test
    void prefixResetsFormattingAndValuesAreSubstitutedLiterallyOnce() {
        language.set("prefix", "&8[&bBlocks&8] ");
        language.set("messages.give", "&l%p %s %n %s&r");
        assertEquals("§8[§bBlocks§8] §r§lAlex $1\\&a%n 2 $1\\&a%n§r",
            Lang.GIVE.format(2, "$1\\&a%n", "Alex"));
        language.set("materials.STONE", "&7Stone");
        language.set("items.label", "&2%s");
        assertEquals("§2hut", Lang.LABEL.format("hut"));
        assertEquals("§61 §7Stone", Lang.MATERIAL.format(1, "STONE"));
        language.set("messages.pause-obstacle", "%z %y %x");
        assertEquals("§8[§bBlocks§8] §r3 2 -1", Lang.PAUSE_OBSTACLE.format(-1, 2, 3));
    }

    @Test
    void blankMessagesSuppressEvenThePrefixAndValidationErrors() {
        var sender = mock(CommandSender.class);
        language.set("prefix", "Blocks ");
        language.set("messages.place", "");
        language.set("messages.invalid-name", "");
        Lang.SUCCESS_PLACE.send(sender);
        Lang.INVALID_NAME.problem().send(sender);
        verifyNoInteractions(sender);
    }

    private iN_Blocks loader() {
        var plugin = mock(iN_Blocks.class);
        when(plugin.getLogger()).thenReturn(mock(Logger.class));
        doCallRealMethod().when(plugin).loadLanguage(any(File.class));
        return plugin;
    }

    @Test
    void upgradesOldTemplatesOnceAndKeepsTranslationsAndBackup(@TempDir Path dir) throws Exception {
        var file = dir.resolve("lang.yml");
        String original = """
            messages:
              preview: 'Now in preview mode! Type yes in %n seconds to place or anything else to cancel!'
              no-perm: 'Denied'
              place: '&dStarting'
              buy: '§2Paid'
              delete: ''
              create: '%d - %s'
            """;
        Files.writeString(file, original);
        var plugin = loader();
        assertTrue(plugin.loadLanguage(file.toFile()));
        assertEquals("§cDenied", Lang.NO_PERM.format());
        assertEquals("§dStarting", Lang.SUCCESS_PLACE.format());
        assertEquals("§2Paid", Lang.BUY.format());
        assertEquals("", Lang.DELETE.format("hut"));
        assertEquals("§bWEST - hut", Lang.CREATE.format("hut", Facing.WEST));
        assertTrue(Lang.PREVIEW.format(5, Facing.EAST).endsWith("5 seconds. (EAST)"));
        var upgraded = YamlConfiguration.loadConfiguration(file.toFile());
        assertTrue(upgraded.contains("messages.pause-materials"));
        upgraded.set("messages.no-perm", "No color");
        upgraded.save(file.toFile());
        assertTrue(plugin.loadLanguage(file.toFile()));
        assertEquals("No color", Lang.NO_PERM.format());
        assertEquals(original, Files.readString(dir.resolve("lang.yml.bak")));
    }

    @Test
    void reloadUsesNewMessagesAndKeepsLastGoodLanguageOnFailure(@TempDir Path dir) throws Exception {
        var plugin = loader();
        var file = dir.resolve("lang.yml");
        when(plugin.reloadSettings()).thenAnswer(call -> plugin.loadLanguage(file.toFile()));
        var sender = mock(CommandSender.class);
        when(sender.hasPermission("in.reload")).thenReturn(true);
        var commands = new Commands(plugin);
        Files.writeString(file, "prefix: ''\nmessages:\n  reload: '&aOK'\n  reload-failed: '&cOops'\n");
        assertTrue(commands.onCommand(sender, null, "in", new String[]{"reload"}));
        verify(sender).sendMessage("§aOK");
        Files.writeString(file, "messages: [");
        assertTrue(commands.onCommand(sender, null, "in", new String[]{"reload"}));
        verify(sender).sendMessage("§cOops");
        assertEquals("messages: [", Files.readString(file));
    }

    @Test
    void commandUsageAndPermissionErrorsUseCustomText() {
        var sender = mock(CommandSender.class);
        var commands = new Commands(mock(iN_Blocks.class));
        language.set("messages.no-perm", "&4Denied");
        language.set("messages.syntax-error", "");
        language.set("messages.give-usage", "&3Give help");
        when(sender.hasPermission("in.give")).thenReturn(false, true);
        for (int i = 0; i < 2; i++) assertTrue(commands.onCommand(sender, null, "in", new String[]{"give"}));
        verify(sender).sendMessage("§4Denied");
        verify(sender).sendMessage("§3Give help");
    }
}
