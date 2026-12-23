package com.misanthropy.fastchunkgen.opts.worldgen.vanilla;

import com.misanthropy.fastchunkgen.base.common.ModuleMixinPlugin;
import com.misanthropy.fastchunkgen.base.common.compat.ModCompat;
import com.misanthropy.fastchunkgen.base.common.util.ModUtil;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.Config;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;

public class MixinPlugin extends ModuleMixinPlugin {

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!super.shouldApplyMixin(targetClassName, mixinClassName)) return false;

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.aquifer."))
            return Config.optimizeAquifer;

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.the_end_biome_cache."))
            return Config.useEndBiomeCache;

        if (mixinClassName.equals("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.fill.MixinPalettedContainerData"))
            return Config.writeNoiseDirectly;

        if (mixinClassName.equals("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.fill.MixinNoiseBasedChunkGenerator"))
            return !ModUtil.isModLoaded("noisium");

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.shared_noise."))
            return Config.shareNoiseBetweenChunks && !ModUtil.isModLoaded("noisium");

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.column_noise."))
            return Config.columnDensityCache;

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.density_function_hash."))
            return Config.cacheDensityFunctionHashes;

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.noise_chunk_wrap."))
            return Config.skipRedundantDensityFunctionWrapping
                    && !ModCompat.isModernFixFeatureEnabled("mixin.perf.worldgen_allocation");

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.density_function_identity."))
            return Config.identityPreservingDensityFunctionMapAll
                    && !ModCompat.isModernFixFeatureEnabled("mixin.perf.worldgen_allocation");

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface_rules."))
            return Config.reuseSurfaceRules
                    && !ModCompat.isModernFixFeatureEnabled("mixin.perf.worldgen_allocation");

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.flat_memo."))
            return Config.memoizeFlatCacheColumns;

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface_fold."))
            return Config.foldSurfaceRules;

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface_tail."))
            return Config.skipDeepSurfaceRules;

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.post_processing_setblock."))
            return Config.skipRedundantPostProcessSetBlock;

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.structures."))
            return Config.optimizeStructureGeneration;

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.jigsaw_rewind."))
            return Config.rewindRepeatedJigsawElements && !ModUtil.isModLoaded("structure_layout_optimizer");

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.post_processing."))
            return Config.skipNoOpPostProcessing;

        if (mixinClassName.equals("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.climate.MixinParameterList"))
            return Config.flatClimateSearch;

        if (mixinClassName.equals("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.climate.MixinRTree"))
            return Config.flatClimateSearch && (!ModUtil.isModLoaded("collections_of_optimizations")
                    || ModUtil.getModVersion("collections_of_optimizations").compareTo(new DefaultArtifactVersion("6.0.10")) >= 0);

        if (mixinClassName.equals("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.climate.MixinNoiseChunk"))
            return Config.columnClimateCache;

        if (mixinClassName.startsWith("com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.interpolator_slices."))
            return Config.releaseInterpolationSlices;

        return true;
    }
}
