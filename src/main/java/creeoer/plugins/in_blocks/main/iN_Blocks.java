package creeoer.plugins.in_blocks.main;

import creeoer.plugins.in_blocks.objects.Lang;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.logging.Level;

public final class iN_Blocks extends JavaPlugin {
    SchematicManager schematics;
    RegionManager regions;
    Builds builds;
    Previews previews;

    @Override
    public void onEnable() {
        try {
            saveDefaultConfig();
            schematics = new SchematicManager(this);
            reloadSettings();
            builds = new Builds(this);
            previews = new Previews(this);
            var pm = getServer().getPluginManager();
            pm.registerEvents(builds, this);
            pm.registerEvents(previews, this);
            if (pm.isPluginEnabled("Vault")) pm.registerEvents(new Shop(this), this);
            getCommand("in").setExecutor(new Commands(this));
            getServer().getScheduler().runTaskTimer(this, builds::tick, 1L, 1L);
        } catch (IOException | RuntimeException | LinkageError e) {
            getLogger().log(Level.SEVERE, "Initialization failed", e);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    boolean reloadSettings() {
        if (previews != null) previews.closeAll();
        reloadConfig();
        var lang = new File(getDataFolder(), "lang.yml");
        if (!lang.exists()) saveResource("lang.yml", false);
        boolean loaded = loadLanguage(lang);
        regions = new RegionManager(this);
        if (getConfig().getBoolean("Options.economy-enabled") && !getServer().getPluginManager().isPluginEnabled("Vault")) {
            getLogger().warning("Shop signs disabled because Vault is missing.");
        }
        return loaded;
    }

    boolean loadLanguage(File file) {
        var language = new YamlConfiguration();
        try {
            language.load(file);
            if (language.contains("messages") && !language.isConfigurationSection("messages")) {
                throw new InvalidConfigurationException("messages must contain YAML keys");
            }
            if (!language.contains("messages.direction-usage") || !language.contains("messages.preview-usage")) {
                var original = file.toPath();
                var backup = original.resolveSibling("lang.yml.bak");
                if (!Files.exists(backup)) Files.copy(original, backup);
                Lang.upgrade(language);
                SchematicManager.save(language, original);
            }
            Lang.setFile(language);
            return true;
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().log(Level.SEVERE, "Could not load lang.yml. Keeping previous messages or defaults.", e);
            return false;
        }
    }

    boolean survival() { return getConfig().getBoolean("Options.survival-mode", true); }

    boolean permitted(Player player, String name) {
        return !getConfig().getStringList("Options.permissions").contains(name) || player.hasPermission("in." + name);
    }

    @Override
    public void onDisable() {
        if (previews != null) previews.closeAll();
        if (builds != null) builds.save();
    }
}
