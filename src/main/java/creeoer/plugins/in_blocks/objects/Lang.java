package creeoer.plugins.in_blocks.objects;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public enum Lang {
    COMMANDS("commands"), SYNTAX("syntax-error"),
    CREATE_USAGE("create-usage"), DELETE_USAGE("delete-usage"), GIVE_USAGE("give-usage"),
    DIRECTION_USAGE("direction-usage"), INVALID_DIRECTION("invalid-direction"),
    DIRECTION_SAVED("direction-saved", "sd"), NO_SELECTION("no-selection"), UNAVAILABLE("unavailable"),
    NO_PERM("no-perm"), CONSOLE("console"),
    CREATE("create", "sd"), DELETE("delete", "s"), GIVE("give", "nsp"),
    PREVIEW_USAGE("preview-usage"), DISPLAY("display", "sdn"), DISPLAY_ONLY("display-only"),
    INFO_USAGE("info-usage"), INFO("info", "sxyznd"), INFO_MATERIAL("info-material", "nm"),
    LIST_USAGE("list-usage"), PAGE("page", "nt"), INVALID_PAGE("invalid-page", "t"),
    LIST("list", "l"), LIST_EMPTY("list-empty"), INVALID_AMOUNT("invalid-amount"),
    OFFLINE("offline", "p"), RELOAD("reload"), RELOAD_FAILED("reload-failed"),
    COMMAND_FAILED("command-failed"),

    EMPTY_CLIPBOARD("empty-clipboard"), EMPTY_SCHEMATIC("empty-schematic"),
    INVALID_NAME("invalid-name"), AMBIGUOUS_NAME("ambiguous-name", "s"),
    UNKNOWN("exists", "s"), ALREADY_EXISTS("already-exists", "s"), IN_USE("in-use", "s"),
    TOO_LARGE("too-large"), TRANSFORMED_TOO_LARGE("transformed-too-large"),
    NO_SURVIVAL_ITEM("no-survival-item", "m"), MISMATCHED_HALF("mismatched-half", "m"),
    UNPAIRED_HALF("unpaired-half"),

    PREVIEW("preview", "nd"), PREVIEW_ERROR("preview-error"), EXPIRED("preview-expired"),
    PREVIEW_FAILED("preview-failed", "s"), WRONG_CHEST("wrong-chest"), NO_ACTIVE("no-active"),
    BAD_PLACE("no-place"), CANCEL("build-cancel"), SUCCESS_PLACE("place"),

    START_FAILED("start-failed"), STOPPED("build-stopped"), BUILD_EXPIRED("build-expired"),
    COMPLETE("building-completed"), PAUSE_ERROR("pause-error"), PAUSE_PERMISSION("pause-permission"),
    PAUSE_OBSTACLE("pause-obstacle", "xyz"), PAUSE_MATERIALS("pause-materials", "nm"),
    INTERACT_CHEST("interact-chest"), BREAK_CHEST_OWNER("break-chest-owner"),
    REFUND("break-chest"), SUSPENDED("build-suspended"), ROLLBACK_FAILED("rollback-failed"),
    ROLLBACK_CHEST("rollback-chest"), ROLLBACK_BLOCKED("rollback-blocked"),
    ROLLBACK_CHANGED("rollback-changed"), ROLLBACK_SAVE("rollback-save"),

    INVALID_SIGN("invalid-sign"), VALID_SIGN("valid-sign"), SHOP_UNAVAILABLE("shop-unavailable"),
    INVENTORY_FULL("inventory-full"), BUY("buy", "s"), AFFORD("afford", "s"),
    LABEL("items.label", "s"), MATERIAL("items.material", "nm");

    private static final Pattern SLOT = Pattern.compile("%([a-z])");
    private static final FileConfiguration DEFAULTS = YamlConfiguration.loadConfiguration(
        new InputStreamReader(Objects.requireNonNull(Lang.class.getResourceAsStream("/lang.yml")),
            StandardCharsets.UTF_8));
    private static FileConfiguration messages = DEFAULTS;
    private final String path;
    private final String slots;

    Lang(String key) { this(key, ""); }

    Lang(String key, String slots) {
        this.path = key.contains(".") ? key : "messages." + key;
        this.slots = slots;
    }

    public static void setFile(FileConfiguration file) {
        messages = file;
    }

    public static String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    @Override
    public String toString() { return format(); }

    // Preserve translations, explicit colors and intentionally empty strings.
    public static void upgrade(FileConfiguration file) {
        boolean legacy = !file.contains("prefix") && !file.contains("items.label");
        for (String key : DEFAULTS.getKeys(true)) {
            if (DEFAULTS.isConfigurationSection(key)) continue;
            String original = DEFAULTS.getString(key);
            if (!file.contains(key) || isOutdatedDefault(key, file.getString(key))) {
                file.set(key, original);
            } else if (legacy && key.startsWith("messages.")) {
                String value = file.getString(key, "");
                if (!value.isEmpty() && !color(value).startsWith("§")) {
                    file.set(key, original.substring(0, 2) + value);
                }
            }
        }
    }

    private static boolean isOutdatedDefault(String key, String value) {
        if (key.equals(CREATE_USAGE.path)) return "&bUsage: /in create <name>".equals(value);
        if (key.equals(COMMANDS.path)) return "Commands: /in [give/create/delete]".equals(value)
            || "&c/in create <name> | give <player> <name> [1-64] | delete <name> | list | reload | rotate | yes | cancel".equals(value);
        if (!key.equals(PREVIEW.path)) return false;
        return "Now in preview mode! Type yes in %n seconds to place or anything else to cancel!".equals(value)
            || "Keep the chest in hand. Type yes, rotate or cancel within %n seconds.".equals(value);
    }

    // Color trusted templates before inserting values. Do not reinterpret
    // user input as color codes or additional placeholders.
    public String format(Object... args) {
        String template = color(messages.getString(path, DEFAULTS.getString(path)));
        if (template.isEmpty()) return "";
        String text = SLOT.matcher(template).replaceAll(match -> {
            int index = slots.indexOf(match.group(1));
            if (index < 0 || index >= args.length) return match.group();
            String value = String.valueOf(args[index]);
            if (slots.charAt(index) == 'd') value = color(messages.getString("directions." + value, value));
            if (slots.charAt(index) == 'm') value = color(messages.getString("materials." + value, value));
            return Matcher.quoteReplacement(value);
        });
        if (path.startsWith("items.")) return text;
        String prefix = messages.getString("prefix", "");
        return prefix.isEmpty() ? text : color(prefix) + ChatColor.RESET + text;
    }

    public void send(CommandSender recipient, Object... args) {
        String text = format(args);
        if (!text.isEmpty()) recipient.sendMessage(text);
    }

    public Problem problem(Object... args) {
        return new Problem(format(args));
    }

    /** Only explicitly translated validation failures may be shown to players. */
    public static final class Problem extends IllegalArgumentException {
        private Problem(String message) { super(message); }

        public void send(CommandSender recipient) {
            if (!getMessage().isEmpty()) recipient.sendMessage(getMessage());
        }
    }
}
