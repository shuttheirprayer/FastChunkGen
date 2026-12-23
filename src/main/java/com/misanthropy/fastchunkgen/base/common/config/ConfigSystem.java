package com.misanthropy.fastchunkgen.base.common.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.misanthropy.fastchunkgen.base.common.util.ModUtil;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.forgespi.language.IModInfo;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.VersionRange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

public class ConfigSystem {

    public static final Logger LOGGER = LoggerFactory.getLogger("FastChunkGen Config System");

    private static final long CURRENT_CONFIG_VERSION = 3;
    private static final String VERSION_KEY = "version";
    private static final String DEFAULT = "default";

    private static final Map<String, Option<?>> OPTIONS = new ConcurrentHashMap<>();
    private static final Map<String, String> DISABLED_BY_MODS = findOptionsDisabledByMods();
    private static final CommentedFileConfig CONFIG = open(FMLPaths.CONFIGDIR.get().resolve("fastchunkgen.toml"));

    private static boolean keepUnknownKeys = false;

    private static CommentedFileConfig open(Path path) {
        final CommentedFileConfig config = CommentedFileConfig.builder(path)
                .preserveInsertionOrder()
                .sync()
                .build();
        String problem = null;
        try {
            config.load();
            final long version = config.getLongOrElse(VERSION_KEY, CURRENT_CONFIG_VERSION);
            if (version != CURRENT_CONFIG_VERSION) {
                problem = "its version is " + version + ", expected " + CURRENT_CONFIG_VERSION;
            }
        } catch (Throwable t) {
            problem = t.toString();
        }
        if (problem != null) {
            LOGGER.error("Cannot use {}, starting with default settings: {}", path, problem);
            backUp(path);
            config.clear();
        }
        config.set(VERSION_KEY, CURRENT_CONFIG_VERSION);
        return config;
    }

    private static void backUp(Path path) {
        final Path backup = path.resolveSibling(path.getFileName() + ".bak");
        try {
            Files.copy(path, backup, StandardCopyOption.REPLACE_EXISTING);
            LOGGER.error("The old settings were kept in {}", backup);
        } catch (Throwable t) {
            LOGGER.error("Could not copy the old settings to {}", backup, t);
        }
    }

    private static Map<String, String> findOptionsDisabledByMods() {
        final Map<String, String> reasons = new HashMap<>();
        for (IModInfo mod : ModUtil.getModInfoList()) {
            if (mod.getModProperties().get("fastchunkgen:incompatibleConfig") instanceof List<?> keys) {
                final String reason = String.format("Incompatible with %s@%s (defined in %s)", mod.getModId(), mod.getVersion(), mod.getModId());
                for (Object key : keys) {
                    reasons.merge(String.valueOf(key), reason, (a, b) -> a + "\n " + b);
                }
            }
        }
        return reasons;
    }

    @SuppressWarnings("unchecked")
    public static <T> T read(String key) {
        final Option<T> option = (Option<T>) OPTIONS.get(key);
        final Object stored = CONFIG.get(key);
        final T value = stored != null ? option.parse(stored) : null;
        return value != null ? value : option.def();
    }

    public static void write(String key, Object value) {
        CONFIG.set(key, value);
    }

    public static void saveToDisk() {
        try {
            CONFIG.save();
        } catch (Throwable t) {
            LOGGER.error("Could not save {}", CONFIG.getNioPath(), t);
        }
    }

    public static void keepUnknownKeys() {
        keepUnknownKeys = true;
    }

    public static void flushConfig() {
        if (keepUnknownKeys) {
            LOGGER.warn("Not every module could be loaded, skipping config cleanup to avoid discarding settings");
        } else {
            purgeUnusedRecursively("", CONFIG);
        }
        saveToDisk();
    }

    private static void purgeUnusedRecursively(String prefix, CommentedConfig config) {
        for (Iterator<? extends CommentedConfig.Entry> iterator = config.entrySet().iterator(); iterator.hasNext(); ) {
            final CommentedConfig.Entry entry = iterator.next();
            final String key = prefix + entry.getKey();
            if (entry.getValue() instanceof CommentedConfig child) {
                purgeUnusedRecursively(key + ".", child);
                if (!child.isEmpty()) continue;
            } else if (key.equals(VERSION_KEY) || OPTIONS.containsKey(key)) {
                continue;
            }
            LOGGER.info("Removing config entry {} because it is not used", key);
            iterator.remove();
        }
    }

    private record Option<T>(T def, Function<Object, T> parser) {

        T parse(Object raw) {
            if (raw.equals(DEFAULT)) return this.def;
            try {
                return this.parser.apply(raw);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    public static class ConfigAccessor {

        private static final String propertyPrefix = "fastchunkgen.config.override.";

        private final StringBuilder incompatibilityReason = new StringBuilder();

        private String key;
        private String comment;
        private boolean incompatibilityDetected;

        public ConfigAccessor key(String key) {
            this.key = key;
            return this;
        }

        public ConfigAccessor comment(String comment) {
            this.comment = comment;
            return this;
        }

        public ConfigAccessor incompatibleMod(String modId, String predicate) {
            // SJhub start - rewrite find incompatible mod
            try {
                if (!ModUtil.isModLoaded(modId)) {
                    return this;
                }

                VersionRange versionRange = VersionRange.createFromVersionSpec(predicate);
                ArtifactVersion version = ModUtil.getModVersion(modId);

                if (versionRange.containsVersion(version)) {
                    String reason = String.format("Incompatible with %s@%s (%s) (defined in fastchunkgen)", modId, version.toString(), predicate);
                    disableConfigWithReason(reason);
                }

            } catch (Throwable t) {
                throw new IllegalArgumentException(t);
            }

            return this;
            // SJhub end - rewrite find incompatible mod
        }

        public long getLong(long def, long incompatibleDef, LongChecks... checks) {
            return get(def, incompatibleDef, raw -> {
                final long value = raw instanceof Number number ? number.longValue() : Long.parseLong(raw.toString().trim());
                for (LongChecks check : checks) {
                    if (!check.test(value)) return null;
                }
                return value;
            });
        }

        public boolean getBoolean(boolean def, boolean incompatibleDef) {
            return get(def, incompatibleDef, raw -> switch (raw.toString().trim().toLowerCase(Locale.ROOT)) {
                case "true" -> true;
                case "false" -> false;
                default -> null;
            });
        }

        public <T extends Enum<T>> T getEnum(Class<T> enumClass, T def, T incompatibleDef) {
            return get(def, incompatibleDef, raw -> Enum.valueOf(enumClass, raw.toString().trim().toUpperCase(Locale.ROOT)));
        }

        private <T> T get(T def, T incompatibleDef, Function<Object, T> parser) {
            final Option<T> option = new Option<>(def, parser);
            OPTIONS.put(this.key, option);
            final String disabledByMods = DISABLED_BY_MODS.get(this.key);
            if (disabledByMods != null) disableConfigWithReason(disabledByMods);

            T value = parse(option, CONFIG.get(this.key));
            if (value == null) {
                CONFIG.set(this.key, DEFAULT);
                value = def;
            }
            CONFIG.setComment(this.key, describe(def, incompatibleDef));

            final String override = System.getProperty(propertyPrefix + this.key);
            final T overridden = parse(option, override);
            if (overridden != null) {
                LOGGER.info("Setting {} to {} (defined in system property)", this.key, override);
                value = overridden;
            }
            return this.incompatibilityDetected ? incompatibleDef : value;
        }

        private <T> T parse(Option<T> option, Object raw) {
            if (raw == null) return null;
            final T value = option.parse(raw);
            if (value == null) LOGGER.warn("Invalid configured value: {} -> {}", this.key, raw);
            return value;
        }

        private void disableConfigWithReason(String reason) {
            incompatibilityReason.append("\n ").append(reason);
            if (!Boolean.getBoolean("com.misanthropy.fastchunkgen.base.config.ignoreIncompatibility")) {
                LOGGER.info("Disabling config {}: {}", this.key, reason);
                this.incompatibilityDetected = true;
            } else {
                LOGGER.info("Compatibility issues ignored by system property: {}: {}", this.key, reason);
            }
        }

        private String describe(Object def, Object incompatibleDef) {
            final String description = String.format(" (Default: %s) %s", def, this.comment.replace("\n", "\n "));
            if (!this.incompatibilityDetected) return description;
            return String.format("%s\n Set to %s for the following reasons: %s ", description, incompatibleDef, this.incompatibilityReason);
        }
    }

    public enum LongChecks {
        THREAD_COUNT(1, 0x7fff),
        VIEW_DISTANCE(32, 125),
        POSITIVE_VALUES_ONLY(1, Long.MAX_VALUE);

        private final long min;
        private final long max;

        LongChecks(long min, long max) {
            this.min = min;
            this.max = max;
        }

        public boolean test(long value) {
            return value >= this.min && value <= this.max;
        }
    }

}
