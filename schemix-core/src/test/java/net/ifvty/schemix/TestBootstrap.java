package net.ifvty.schemix;

import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.event.platform.PlatformsRegisteredEvent;
import com.sk89q.worldedit.extension.platform.Capability;
import com.sk89q.worldedit.extension.platform.Platform;
import com.sk89q.worldedit.extension.platform.Preference;
import com.sk89q.worldedit.world.registry.BlockMaterial;
import com.sk89q.worldedit.world.registry.BlockRegistry;
import com.sk89q.worldedit.world.registry.Registries;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.*;

/**
 * Registers a minimal fake WorldEdit {@link Platform} so that WorldEdit's REAL clipboard, transform, copy and
 * schematic-IO code runs headlessly. Only the block registry is faked (ids without block-state properties).
 * It does not emulate a Minecraft server: world behaviour is tested against in-memory clipboards.
 */
final class TestBootstrap {
    private static boolean done;

    static final List<String> BLOCKS = List.of("minecraft:air", "minecraft:cave_air", "minecraft:void_air", "minecraft:__reserved__",
            "minecraft:stone", "minecraft:dirt", "minecraft:granite", "minecraft:oak_planks", "minecraft:glass", "minecraft:sand",
            "minecraft:gold_block", "minecraft:iron_block", "minecraft:bedrock", "minecraft:gravel", "minecraft:cobblestone", "minecraft:oak_log");

    private TestBootstrap() { }

    static synchronized void init() {
        if (done) return;
        BlockRegistry blocks = proxy(BlockRegistry.class, (p, m, a) -> {
            switch (m.getName()) {
                case "values": return BLOCKS;
                case "getAllProperties": case "getProperties": return Map.of();
                case "getInternalBlockStateId": return OptionalInt.empty();
                case "getMaterial": {
                    final boolean air = String.valueOf(a[0]).contains("air") || String.valueOf(a[0]).contains("__reserved__"); // FAWE uses id 0 as "empty"
                    return proxy(BlockMaterial.class, (pp, mm, aa) -> defaultFor(mm.getReturnType(), mm.getName().equals("isAir") && air, pp, mm.getName(), aa));
                }
                default: return defaultFor(m.getReturnType(), false, p, m.getName(), a);
            }
        });
        Registries registries = proxy(Registries.class, (p, m, a) -> {
            if (m.getName().equals("getBlockRegistry")) return blocks;
            if (m.getReturnType().isInterface()) {
                return proxy(m.getReturnType(), (p2, m2, a2) -> {
                    Class<?> r = m2.getReturnType();
                    if (r == Set.class || r == Collection.class) return new HashSet<>();
                    if (r == List.class) return new ArrayList<>();
                    if (r == Map.class) return new HashMap<>();
                    return defaultFor(r, false, p2, m2.getName(), a2);
                });
            }
            return defaultFor(m.getReturnType(), false, p, m.getName(), a);
        });
        Platform platform = proxy(Platform.class, (p, m, a) -> {
            switch (m.getName()) {
                case "getRegistries": return registries;
                case "getCapabilities": return Map.of(Capability.GAME_HOOKS, Preference.PREFERRED, Capability.WORLD_EDITING, Preference.PREFERRED);
                case "getDataVersion": return 3955;
                default: return defaultFor(m.getReturnType(), false, p, m.getName(), a);
            }
        });
        WorldEdit.getInstance().getPlatformManager().register(platform);
        WorldEdit.getInstance().getPlatformManager().handlePlatformsRegistered(new PlatformsRegisteredEvent());
        done = true;
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler h) {
        return (T) Proxy.newProxyInstance(TestBootstrap.class.getClassLoader(), new Class<?>[]{type}, h);
    }

    private static Object defaultFor(Class<?> r, boolean flag, Object self, String name, Object[] args) {
        if (name.equals("hashCode")) return System.identityHashCode(self);
        if (name.equals("equals")) return self == args[0];
        if (name.equals("toString")) return "fake";
        if (r == String.class) return "test";
        if (r == boolean.class) return flag;
        if (r == int.class) return 0;
        if (r == long.class) return 0L;
        if (r == double.class) return 0d;
        if (r == float.class) return 0f;
        return null;
    }
}
