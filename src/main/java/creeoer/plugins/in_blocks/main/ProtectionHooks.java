package creeoer.plugins.in_blocks.main;

import io.th0rgal.protectionlib.ProtectionCompatibility;
import io.th0rgal.protectionlib.compatibilities.*;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.UUID;

final class ProtectionHooks {
    private ProtectionHooks() {}

    // Resolve optional APIs once through their owning plugin's class loader.
    static BuildProtection create(iN_Blocks owner, Plugin plugin) throws ReflectiveOperationException {
        var loader = plugin.getClass().getClassLoader();
        return switch (plugin.getName()) {
            case "FactionsUUID" -> factionsUUID(loader);
            case "Factions", "SaberFactions" -> factions(owner, plugin, loader);
            case "Towny" -> towny(loader);
            case "Lands" -> lands(owner, loader);
            case "RedProtect" -> redProtect(plugin);
            case "PreciousStones" -> preciousStones(plugin);
            case "PlotSquared" -> plots(owner, plugin, loader);
            default -> {
                // Use the adapters directly. ProtectionLib.canBuild returns true on errors.
                ProtectionCompatibility hook = switch (plugin.getName()) {
                    case "WorldGuard" -> new WorldGuardCompat(owner, plugin);
                    case "GriefPrevention" -> new GriefPreventionCompat(owner, plugin);
                    case "BentoBox" -> new BentoBoxCompat(owner, plugin);
                    case "CrashClaim" -> new CrashClaimCompat(owner, plugin);
                    case "Residence" -> new ResidenceCompat(owner, plugin);
                    case "HuskClaims" -> new HuskClaimCompat(owner, plugin);
                    case "HuskTowns" -> new HuskTownsCompat(owner, plugin);
                    case "NoBuildPlus" -> new NoBuildPlusCompat(owner, plugin);
                    default -> throw new IllegalArgumentException("Missing adapter for " + plugin.getName());
                };
                yield (p, at, material) -> hook.canBuild(p, at);
            }
        };
    }

    private static BuildProtection factionsUUID(ClassLoader loader) throws ReflectiveOperationException {
        String root = "dev.kitteh.factions.";
        var enabled = loader.loadClass(root + "util.WorldUtil").getMethod("isEnabled", Location.class);
        var action = loader.loadClass(root + "permissible.PermissibleAction");
        var build = loader.loadClass(root + "permissible.PermissibleActions").getField("BUILD").get(null);
        var deny = loader.loadClass(root + "protection.Protection").getMethod(
            "denyBuildOrDestroyBlock", Player.class, Location.class, action, boolean.class);
        return (p, at, material) -> !(boolean) invoke(enabled, null, at)
            || !(boolean) invoke(deny, null, p, at, build, false);
    }

    static BuildProtection factions(iN_Blocks owner, Plugin plugin, ClassLoader loader)
            throws ReflectiveOperationException {
        Class<?> listener;
        try {
            listener = loader.loadClass("com.massivecraft.factions.listeners.FactionsBlockListener");
        } catch (ClassNotFoundException missing) {
            return massiveCore(loader);
        }
        try {
            var check = listener.getMethod("playerCanBuildDestroyBlock", Player.class, Location.class,
                String.class, boolean.class);
            return (p, at, material) -> (boolean) invoke(check, null, p, at, "build", true);
        } catch (NoSuchMethodException legacyUUID) {
            var adapter = new FactionsUuidCompat(owner, plugin);
            return (p, at, material) -> adapter.canBuild(p, at);
        }
    }

    // The MassiveCore fork exposes a board instead of FactionsBlockListener.
    private static BuildProtection massiveCore(ClassLoader loader) throws ReflectiveOperationException {
        String root = "com.massivecraft.factions.entity.";
        var position = loader.loadClass("com.massivecraft.massivecore.ps.PS");
        var from = position.getMethod("valueOf", Location.class);
        var board = loader.loadClass(root + "BoardColl");
        var instance = board.getMethod("get").invoke(null);
        var find = board.getMethod("getFactionAt", position);
        var factions = loader.loadClass(root + "FactionColl");
        var all = factions.getMethod("get").invoke(null);
        var wilderness = factions.getMethod("getNone").invoke(all);
        var safe = factions.getMethod("getSafezone").invoke(all);
        var war = factions.getMethod("getWarzone").invoke(all);
        var member = loader.loadClass(root + "MPlayer");
        var lookup = java.util.Arrays.stream(member.getMethods())
            .filter(m -> m.getName().equals("get") && m.getParameterCount() == 1
                && m.getParameterTypes()[0].isAssignableFrom(UUID.class)
                && java.lang.reflect.Modifier.isStatic(m.getModifiers()))
            .findFirst().orElseThrow(NoSuchMethodException::new);
        var faction = member.getMethod("getFaction");
        return (p, at, material) -> {
            var owner = invoke(find, instance, invoke(from, null, at));
            if (owner == null || owner.equals(safe) || owner.equals(war)) return false;
            if (owner.equals(wilderness)) return true;
            var player = invoke(lookup, null, p.getUniqueId());
            return player != null && owner.equals(invoke(faction, player));
        };
    }

    private static BuildProtection towny(ClassLoader loader) throws ReflectiveOperationException {
        String root = "com.palmergames.bukkit.towny.";
        var action = loader.loadClass(root + "object.TownyPermission$ActionType");
        var build = action.getField("BUILD").get(null);
        var check = loader.loadClass(root + "utils.PlayerCacheUtil").getMethod("getCachePermission",
            Player.class, Location.class, Material.class, action);
        return (p, at, material) -> (boolean) invoke(check, null, p, at, material, build);
    }

    private static BuildProtection lands(iN_Blocks owner, ClassLoader loader) throws ReflectiveOperationException {
        String root = "me.angeschossen.lands.api.";
        var api = loader.loadClass(root + "LandsIntegration");
        var integration = api.getMethod("of", Plugin.class).invoke(null, owner);
        var areaAt = api.getMethod("getArea", Location.class);
        var flag = loader.loadClass(root + "flags.type.Flags").getField("BLOCK_PLACE").get(null);
        var player = api.getMethod("getLandPlayer", UUID.class);
        var hasFlag = loader.loadClass(root + "land.Area").getMethod("hasRoleFlag",
            loader.loadClass(root + "player.LandPlayer"), loader.loadClass(root + "flags.type.RoleFlag"),
            Material.class, boolean.class);
        return (p, at, material) -> {
            var area = invoke(areaAt, integration, at);
            if (area == null) return true;
            var member = invoke(player, integration, p.getUniqueId());
            return member != null && (boolean) invoke(hasFlag, area, member, flag, material, false);
        };
    }

    private static BuildProtection plots(iN_Blocks owner, Plugin plugin, ClassLoader loader)
            throws ReflectiveOperationException {
        var adapter = new PlotSquaredCompat(owner, plugin);
        var location = loader.loadClass("com.plotsquared.core.location.Location");
        var of = location.getMethod("at", String.class, int.class, int.class, int.class);
        var road = location.getMethod("isPlotRoad");
        return (p, at, material) -> {
            var pos = invoke(of, null, at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
            return !(boolean) invoke(road, pos) && adapter.canBuild(p, at);
        };
    }

    private static BuildProtection redProtect(Plugin plugin) throws ReflectiveOperationException {
        var api = plugin.getClass().getMethod("getAPI").invoke(plugin);
        var find = api.getClass().getMethod("getRegion", Location.class);
        var build = find.getReturnType().getMethod("canBuild", Player.class);
        return (p, at, material) -> {
            var region = invoke(find, api, at);
            return region == null || (boolean) invoke(build, region, p);
        };
    }

    private static BuildProtection preciousStones(Plugin plugin) throws ReflectiveOperationException {
        var api = plugin.getClass().getMethod("API").invoke(null);
        var check = api.getClass().getMethod("canPlace", Player.class, Location.class);
        return (p, at, material) -> (boolean) invoke(check, api, p, at);
    }

    private static Object invoke(java.lang.reflect.Method method, Object target, Object... args) {
        try {
            return method.invoke(target, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Protection check failed: " + method, e);
        }
    }
}
