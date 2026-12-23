package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface;

import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.SurfaceNoise;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SurfaceRules.NoiseThresholdConditionSource.class)
public abstract class MixinNoiseThresholdConditionSource {

    @Shadow @Final private ResourceKey<NormalNoise.NoiseParameters> noise;
    @Shadow @Final private double minThreshold;
    @Shadow @Final private double maxThreshold;

    @Inject(method = "apply(Lnet/minecraft/world/level/levelgen/SurfaceRules$Context;)Lnet/minecraft/world/level/levelgen/SurfaceRules$Condition;", at = @At("HEAD"), cancellable = true)
    private void fcg$shareNoise(SurfaceRules.Context context, CallbackInfoReturnable<SurfaceRules.Condition> cir) {
        final ISurfaceContext position = (ISurfaceContext) (Object) context;
        final SurfaceNoise noise = ((SurfaceNoise.Cache) (Object) context).fcg$noise(position.fcg$getRandomState().getOrCreateNoise(this.noise));
        final double min = this.minThreshold;
        final double max = this.maxThreshold;
        cir.setReturnValue(() -> {
            final double value = noise.at(position.fcg$getBlockX(), position.fcg$getBlockZ());
            return value >= min && value <= max;
        });
    }
}
