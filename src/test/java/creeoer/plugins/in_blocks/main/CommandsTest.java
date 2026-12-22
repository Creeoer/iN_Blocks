package creeoer.plugins.in_blocks.main;

import creeoer.plugins.in_blocks.objects.Lang;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommandsTest {
    private final iN_Blocks plugin = mock(iN_Blocks.class);
    private final Player player = mock(Player.class);
    private final Commands commands = new Commands(plugin);

    @BeforeEach
    void setup() {
        Lang.setFile(new YamlConfiguration());
        plugin.schematics = mock(SchematicManager.class);
        plugin.previews = mock(Previews.class);
    }

    private List<String> complete(String... args) {
        return commands.onTabComplete(player, null, "in", args);
    }

    @Test
    void permissionsApplyToCommandsAndCompletionsBeforeLoadingFiles() throws Exception {
        when(plugin.schematics.names()).thenReturn(List.of("Cabin", "Castle"));
        when(plugin.permitted(player, "Cabin")).thenReturn(true);
        for (var sub : List.of("preview", "info", "setdirection")) {
            assertFalse(complete("").contains(sub));
            assertTrue(complete(sub, "").isEmpty());
            commands.onCommand(player, null, "in", new String[]{sub, "Cabin"});
            when(player.hasPermission("in." + sub)).thenReturn(true);
            commands.onCommand(player, null, "in", new String[]{sub, "Castle"});
            assertEquals(List.of("Cabin"), complete(sub, "c"));
        }
        verify(player, times(6)).sendMessage(Lang.NO_PERM.format());
        verifyNoInteractions(plugin.previews);
        verify(plugin.schematics, never()).load(any());
        verify(plugin.schematics, never()).setDirection(any(), any());
        assertEquals(List.of("north"), complete("SETDIRECTION", "Cabin", "N"));
        assertTrue(complete("del").isEmpty());
        when(player.hasPermission("in.remove")).thenReturn(true);
        assertEquals(List.of("delete"), complete("del"));
    }

    @Test
    void filterBeforePaginatingAndRejectBadPages() throws Exception {
        when(player.hasPermission("in.list")).thenReturn(true);
        when(plugin.schematics.names()).thenReturn(IntStream.range(0, 12).mapToObj(i -> "hut" + i).toList());
        when(plugin.permitted(eq(player), anyString())).thenReturn(true);
        when(plugin.permitted(player, "hut0")).thenReturn(false);
        assertEquals(List.of("1", "2"), complete("list", ""));
        commands.onCommand(player, null, "in", new String[]{"list", "2"});
        verify(player).sendMessage(Lang.PAGE.format(2, 2));
        verify(player).sendMessage(Lang.LIST.format("hut11"));
        for (String invalid : List.of("0", "-1", "3", "9999999999999", "foo")) {
            commands.onCommand(player, null, "in", new String[]{"list", invalid});
        }
        verify(player, times(5)).sendMessage(Lang.INVALID_PAGE.format(2));
    }
}
