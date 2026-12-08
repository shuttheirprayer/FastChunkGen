package com.misanthropy.fastchunkgen.base.common.compat;

import com.misanthropy.fastchunkgen.base.common.util.ModUtil;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ModCompat {

    private static final Logger LOGGER = LoggerFactory.getLogger("FastChunkGen Compat");

    private static final String[] LITHIUM_FAMILY = {"lithium", "radium", "canary"};

    private static Boolean lithiumFamily;

    private static Properties modernFixMixins;

    public static final String MODERNFIX_RELEASE_PROTOCHUNKS = "mixin.perf.release_protochunks";
    public static final String MODERNFIX_WORLDGEN_ALLOCATION = "mixin.perf.worldgen_allocation";

    private static final Set<String> modernFixDisabled = ConcurrentHashMap.newKeySet();

    public static boolean isLithiumFamilyPresent() {
        if (lithiumFamily == null) {
            boolean present = false;
            for (String id : LITHIUM_FAMILY) {
                if (ModUtil.isModLoaded(id)) {
                    present = true;
                    break;
                }
            }
            lithiumFamily = present;
        }
        return lithiumFamily;
    }

    public static boolean isModernFixPresent() {
        return ModUtil.isModLoaded("modernfix");
    }

    public static boolean isCanaryPresent() {
        return ModUtil.isModLoaded("canary");
    }

    private static Properties modernFixMixins() {
        if (modernFixMixins == null) {
            final Properties properties = new Properties();
            try {
                final Path path = FMLPaths.CONFIGDIR.get().resolve("modernfix-mixins.properties");
                if (Files.isRegularFile(path)) {
                    try (InputStream in = Files.newInputStream(path)) {
                        properties.load(in);
                    }
                }
            } catch (Throwable t) {
                LOGGER.warn("Could not read modernfix-mixins.properties, assuming ModernFix defaults", t);
            }
            modernFixMixins = properties;
        }
        return modernFixMixins;
    }

    public static void disableModernFixOption(String key) {
        if (!isModernFixPresent() || !isModernFixFeatureEnabled(key)) return;
        try {
            System.setProperty("modernfix.config." + key, "false");
            final Class<?> plugin = Class.forName("org.embeddedt.modernfix.core.ModernFixMixinPlugin", false, ModCompat.class.getClassLoader());
            final Object instance = plugin.getField("instance").get(null);
            if (instance != null) {
                final Object config = plugin.getField("config").get(instance);
                final Object option = ((Map<?, ?>) config.getClass().getMethod("getOptionMap").invoke(config)).get(key);
                option.getClass().getMethod("addModOverride", Object.class, String.class).invoke(option, false, "fastchunkgen");
            }
            modernFixDisabled.add(key);
        } catch (Throwable t) {
            LOGGER.warn("Could not disable ModernFix {}", key, t);
        }
    }

    public static boolean isModernFixOptionDisabled(String key) {
        return modernFixDisabled.contains(key);
    }

    public static final String CHUNKY_MAX_WORKING_COUNT = "chunky.maxWorkingCount";

    // Chunky keeps only 50 chunks in flight by default, which starves our workers. Read once in GenerationTask's static init.
    public static boolean raiseChunkyWorkingCount() {
        if (System.getProperty(CHUNKY_MAX_WORKING_COUNT) != null) return false;
        System.setProperty(CHUNKY_MAX_WORKING_COUNT, "1000");
        return true;
    }

    public static boolean isBetterChunkLoadingPresent() {
        return ModUtil.isModLoaded("betterchunkloading");
    }

    public static void dropStaleBetterChunkLoadingQueue(ServerAboutToStartEvent event) {
        try {
            final Class<?> handler = Class.forName("com.betterchunkloading.event.EventHandler", true, ModCompat.class.getClassLoader());
            int dropped = 0;
            for (String name : new String[]{"toadd", "delayedLoading", "delayedLoadingMap"}) {
                final Field field = handler.getDeclaredField(name);
                field.setAccessible(true);
                final Object value = field.get(null);
                if (value instanceof Collection<?> collection) {
                    dropped += collection.size();
                    collection.clear();
                } else if (value instanceof Map<?, ?> map) {
                    map.clear();
                }
            }
            if (dropped > 0) {
                LOGGER.info("Dropped {} Better Chunk Loading entries left over from the previous world", dropped);
            }
        } catch (Throwable t) {
            LOGGER.warn("Could not clear Better Chunk Loading's chunk queue", t);
        }
    }

    public static boolean isModernFixFeatureEnabled(String key) {
        if (!isModernFixPresent()) return false;
        if (modernFixDisabled.contains(key)) return false;
        final String value = modernFixMixins().getProperty(key);
        return value == null || !value.equalsIgnoreCase("false");
    }
}
