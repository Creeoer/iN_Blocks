package creeoer.plugins.in_blocks.objects;

import org.bukkit.configuration.file.FileConfiguration;

public enum Lang {
    NO_PERM("no-perm", "You do not have permission."),
    CREATE("create", "Saved %s facing %d."),
    DELETE("delete", "Deleted %s."),
    CONSOLE("console", "Run this command in game."),
    EMPTY_CLIPBOARD("empty-clipboard", "Your WorldEdit clipboard is empty.");

    private static FileConfiguration messages;
    private final String path;
    private final String fallback;

    Lang(String key, String fallback) {
        this.path = "messages." + key;
        this.fallback = fallback;
    }

    public static void setFile(FileConfiguration file) {
        messages = file;
    }

    @Override
    public String toString() {
        return messages.getString(path, fallback);
    }
}
