package com.misanthropy.fastchunkgen.opts.worldgen.vanilla;

import com.misanthropy.fastchunkgen.base.common.ModuleMixinPlugin;
import com.misanthropy.fastchunkgen.base.common.compat.ModCompat;
import com.misanthropy.fastchunkgen.base.common.util.ModUtil;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.Config;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;

public class MixinPlugin extends ModuleMixinPlugin {

    @Override
    protected boolean isMixinEnabled(String group, String mixinName, String targetClassName) {
        return switch (group) {
            case "aquifer" -> Config.optimizeAquifer;
            case "climate" -> switch (mixinName) {
                case "MixinParameterList" -> Config.flatClimateSearch;
                case "MixinRTree" -> Config.flatClimateSearch && !replacesBiomeSearch();
                case "MixinNoiseChunk" -> Config.columnClimateCache;
                default -> true;
            };
            case "column_noise" -> Config.columnDensityCache;
            case "density_function_hash" -> Config.cacheDensityFunctionHashes;
            case "density_function_identity" -> Config.identityPreservingDensityFunctionMapAll && !leavesAllocationsToModernFix();
            case "fill" -> switch (mixinName) {
                case "MixinPalettedContainerData" -> Config.writeNoiseDirectly;
                case "MixinNoiseBasedChunkGenerator" -> !ModUtil.isModLoaded("noisium");
                default -> true;
            };
            case "flat_memo" -> Config.memoizeFlatCacheColumns;
            case "interpolator_slices" -> Config.releaseInterpolationSlices;
            case "jigsaw_rewind" -> Config.rewindRepeatedJigsawElements && !ModUtil.isModLoaded("structure_layout_optimizer");
            case "noise_chunk_wrap" -> Config.skipRedundantDensityFunctionWrapping && !leavesAllocationsToModernFix();
            case "post_processing" -> Config.skipNoOpPostProcessing;
            case "post_processing_setblock" -> Config.skipRedundantPostProcessSetBlock;
            case "shared_noise" -> Config.shareNoiseBetweenChunks && !ModUtil.isModLoaded("noisium");
            case "structures" -> Config.optimizeStructureGeneration;
            case "surface_fold" -> Config.foldSurfaceRules;
            case "surface_rules" -> Config.reuseSurfaceRules && !leavesAllocationsToModernFix();
            case "surface_tail" -> Config.skipDeepSurfaceRules;
            case "the_end_biome_cache" -> Config.useEndBiomeCache;
            default -> true;
        };
    }

    private static boolean leavesAllocationsToModernFix() {
        return ModCompat.isModernFixFeatureEnabled(ModCompat.MODERNFIX_WORLDGEN_ALLOCATION);
    }

    private static boolean replacesBiomeSearch() {
        return ModUtil.isModLoaded("collections_of_optimizations")
                && ModUtil.getModVersion("collections_of_optimizations").compareTo(new DefaultArtifactVersion("6.0.10")) < 0;
    }
}
