package creeoer.plugins.in_blocks.main;

import creeoer.plugins.in_blocks.objects.Lang;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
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

    void reloadSettings() {
        if (previews != null) previews.closeAll();
        reloadConfig();
        var lang = new File(getDataFolder(), "lang.yml");
        if (!lang.exists()) saveResource("lang.yml", false);
        Lang.setFile(YamlConfiguration.loadConfiguration(lang));
        regions = new RegionManager(this);
        if (getConfig().getBoolean("Options.economy-enabled") && !getServer().getPluginManager().isPluginEnabled("Vault")) {
            getLogger().warning("Shop signs disabled because Vault is missing.");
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
