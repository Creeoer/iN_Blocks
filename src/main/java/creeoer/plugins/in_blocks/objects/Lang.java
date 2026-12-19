package creeoer.plugins.in_blocks.objects;

import org.bukkit.configuration.file.FileConfiguration;

public enum Lang {
    BAD_PLACE("no-place", "Cannot build here."),
    SUCCESS_PLACE("place", "Construction started."),
    NO_PERM("no-perm", "You do not have permission."),
    INVALID_SIGN("invalid-sign", "Invalid shop sign."),
    VALID_SIGN("valid-sign", "Shop sign created."),
    COMPLETE("building-completed", "Building completed!"),
    BUY("buy", "Build chest purchased."),
    AFFORD("afford", "You cannot afford this build chest."),
    CREATE("create", "Saved %s facing %d."),
    DELETE("delete", "Deleted %s."),
    CONSOLE("console", "Run this command in game."),
    PREVIEW("preview", "Type yes, rotate or cancel within %n seconds."),
    CANCEL("build-cancel", "Placement cancelled."),
    REFUND("break-chest", "Build rolled back. Chest and materials returned."),
    BREAK_CHEST_OWNER("break-chest-owner", "Only the owner can break this build chest."),
    INTERACT_CHEST("interact-chest", "Only the owner can use this build chest."),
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
