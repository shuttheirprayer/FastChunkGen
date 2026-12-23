package com.misanthropy.fastchunkgen.threading.worldgen.common;

import com.misanthropy.fastchunkgen.base.common.compat.ModCompat;
import com.misanthropy.fastchunkgen.base.common.config.ConfigSystem;

public class Config {

    public static final boolean allowThreadedFeatures = new ConfigSystem.ConfigAccessor()
            .key("threadedWorldGen.allowThreadedFeatures")
            .comment("Generate features (trees, ores, structures) in parallel. Will improve performance significantly.")
            .getBoolean(true, false);

    public static final boolean reduceLockRadius = new ConfigSystem.ConfigAccessor()
            .key("threadedWorldGen.reduceLockRadius")
            .comment("Lock fewer neighbouring chunks per generation step. More parallelism = more performance.")
            .getBoolean(true, false);

    public static final boolean debugReducedLockRadius = reduceLockRadius
            && Boolean.getBoolean("com.misanthropy.fastchunkgen.common.threading.worldgen.debug.DebugReducedLockRadius");

    public static final boolean asyncScheduling = new ConfigSystem.ConfigAccessor()
            .key("threadedWorldGen.asyncScheduling")
            .comment("Schedule generation tasks off the server thread.")
            .getBoolean(true, false)
            && !ModCompat.isModernFixFeatureEnabled(ModCompat.MODERNFIX_RELEASE_PROTOCHUNKS);

    public static final boolean allowGenerationCancellation = new ConfigSystem.ConfigAccessor()
            .key("threadedWorldGen.allowGenerationCancellation")
            .comment("Abort an in-progress generation step when the chunk is no longer requested. Disable this if it causes any issue with pre-gen mods!")
            .getBoolean(true, false);

    public static void init() {
    }

}
