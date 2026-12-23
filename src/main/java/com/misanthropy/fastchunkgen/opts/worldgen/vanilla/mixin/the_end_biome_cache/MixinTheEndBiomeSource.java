package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.the_end_biome_cache;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.EndErosion;
import net.minecraft.world.level.biome.TheEndBiomeSource;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(TheEndBiomeSource.class)
public abstract class MixinTheEndBiomeSource {

    @WrapOperation(method = "getNoiseBiome", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/DensityFunction;compute(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)D"), require = 0)
    private double fcg$rememberErosion(DensityFunction erosion, DensityFunction.FunctionContext context, Operation<Double> original) {
        final EndErosion memory = EndErosion.of(erosion);
        if (memory == null) return original.call(erosion, context);
        final double known = memory.find(context.blockX(), context.blockZ());
        return Double.isNaN(known) ? memory.remember(context.blockX(), context.blockZ(), original.call(erosion, context)) : known;
    }

}
