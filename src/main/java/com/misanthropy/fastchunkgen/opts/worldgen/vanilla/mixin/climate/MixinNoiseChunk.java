package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.climate;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.ColumnClimate;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseRouter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(NoiseChunk.class)
public abstract class MixinNoiseChunk {

    @WrapOperation(method = "cachedClimateSampler", at = @At(value = "NEW", target = "net/minecraft/world/level/biome/Climate$Sampler"), require = 0)
    private Climate.Sampler fcg$columnClimate(DensityFunction temperature, DensityFunction humidity, DensityFunction continentalness,
                                              DensityFunction erosion, DensityFunction depth, DensityFunction weirdness,
                                              List<Climate.ParameterPoint> spawnTarget, Operation<Climate.Sampler> original,
                                              @Local(argsOnly = true) NoiseRouter router) {
        return original.call(
                ColumnClimate.cache(temperature, router.temperature()),
                ColumnClimate.cache(humidity, router.vegetation()),
                ColumnClimate.cache(continentalness, router.continents()),
                ColumnClimate.cache(erosion, router.erosion()),
                ColumnClimate.cache(depth, router.depth()),
                ColumnClimate.cache(weirdness, router.ridges()),
                spawnTarget);
    }
}
