package com.misanthropy.fastchunkgen;

import com.misanthropy.fastchunkgen.base.common.compat.ModCompat;
import com.misanthropy.fastchunkgen.base.common.config.ConfigSystem;
import com.misanthropy.fastchunkgen.rewrites.chunk_serializer.TheMod;
import com.misanthropy.fastchunkgen.threading.worldgen.common.BiomeSourceWarmup;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(FastChunkGen.MOD_ID)
public class FastChunkGen {

    public static final String MOD_ID = "fastchunkgen";

    public static final Logger LOGGER = LoggerFactory.getLogger("FastChunkGen");

    public FastChunkGen() {
        TheMod.init();
        MinecraftForge.EVENT_BUS.addListener(BiomeSourceWarmup::onLevelLoad);
        if (ModCompat.isBetterChunkLoadingPresent()) {
            MinecraftForge.EVENT_BUS.addListener(ModCompat::dropStaleBetterChunkLoadingQueue);
        }
        ConfigSystem.flushConfig();
        reportCompat();
        com.misanthropy.fastchunkgen.client.ClientSetup.init();
    }

    private static void reportCompat() {
        if (ModCompat.isLithiumFamilyPresent()) {
            LOGGER.info("Lithium-family mod detected, disabled our duplicate NBT copy patch");
        }
        if (ModCompat.isCanaryPresent()) {
            LOGGER.info("Canary detected, deferred our DistanceManager holder iteration patch to its chunk.replace_streams");
        }
        if (ModCompat.isModernFixFeatureEnabled(ModCompat.MODERNFIX_WORLDGEN_ALLOCATION)) {
            if (com.misanthropy.fastchunkgen.opts.allocs.Config.overrideModernFixWorldGenAllocations) {
                LOGGER.info("ModernFix worldgen_allocation detected, applied our world generation allocation patches ahead of it");
            } else {
                LOGGER.info("ModernFix worldgen_allocation detected, deferred our world generation allocation patches to it");
            }
        }
        if (com.misanthropy.fastchunkgen.threading.worldgen.ModuleEntryPoint.enabled && com.misanthropy.fastchunkgen.base.common.util.ModUtil.isModLoaded("chunky")
                && ModCompat.raiseChunkyWorkingCount()) {
            LOGGER.info("Chunky detected, raised chunky.maxWorkingCount to 1000 so it keeps all worker threads busy");
        }
        if (ModCompat.isModernFixOptionDisabled(ModCompat.MODERNFIX_WORLDGEN_ALLOCATION)) {
            LOGGER.info("Disabled ModernFix mixin.perf.worldgen_allocation, FastChunkGen's own world generation optimizations cover it.");
        }
        if (ModCompat.isModernFixOptionDisabled(ModCompat.MODERNFIX_RELEASE_PROTOCHUNKS)) {
            LOGGER.info("Disabled ModernFix mixin.perf.release_protochunks due to compatibility issues.");
        } else if (ModCompat.isModernFixFeatureEnabled(ModCompat.MODERNFIX_RELEASE_PROTOCHUNKS)
                && com.misanthropy.fastchunkgen.threading.worldgen.ModuleEntryPoint.enabled) {
            LOGGER.warn("ModernFix mixin.perf.release_protochunks is enabled together with threaded world generation.");
            LOGGER.warn("It reads ChunkMap.updatingChunkMap from scheduleChunkGeneration, so async scheduling was disabled..");
            LOGGER.warn("Set mixin.perf.release_protochunks=false in config/modernfix-mixins.properties to get it back.");
        }
    }
}
