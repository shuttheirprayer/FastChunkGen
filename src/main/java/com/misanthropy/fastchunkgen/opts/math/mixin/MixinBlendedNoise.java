package com.misanthropy.fastchunkgen.opts.math.mixin;

import com.misanthropy.fastchunkgen.opts.math.common.BlendedNoiseSampler;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlendedNoise.class)
public abstract class MixinBlendedNoise {

    @Shadow @Final private PerlinNoise minLimitNoise;
    @Shadow @Final private PerlinNoise maxLimitNoise;
    @Shadow @Final private PerlinNoise mainNoise;
    @Shadow @Final private double xzMultiplier;
    @Shadow @Final private double yMultiplier;
    @Shadow @Final private double xzFactor;
    @Shadow @Final private double yFactor;
    @Shadow @Final private double smearScaleMultiplier;

    @Unique private BlendedNoiseSampler fcg$sampler;

    @Inject(method = "compute", at = @At("HEAD"), cancellable = true)
    private void fcg$computeCached(DensityFunction.FunctionContext context, CallbackInfoReturnable<Double> cir) {
        BlendedNoiseSampler sampler = this.fcg$sampler;
        if (sampler == null) this.fcg$sampler = sampler = this.fcg$createSampler();
        cir.setReturnValue(sampler.sample(context.blockX(), context.blockY(), context.blockZ()));
    }

    @Unique
    private BlendedNoiseSampler fcg$createSampler() {
        final BlendedNoiseSampler.Octave[] octaves = new BlendedNoiseSampler.Octave[40];
        for (int i = 0; i < 8; i++) octaves[i] = fcg$octave(this.mainNoise, i);
        for (int i = 0; i < 16; i++) {
            octaves[8 + i] = fcg$octave(this.minLimitNoise, i);
            octaves[24 + i] = fcg$octave(this.maxLimitNoise, i);
        }
        return new BlendedNoiseSampler(octaves, this.xzMultiplier, this.yMultiplier, this.xzFactor, this.yFactor, this.smearScaleMultiplier);
    }

    @Unique
    private static BlendedNoiseSampler.Octave fcg$octave(PerlinNoise noise, int i) {
        final ImprovedNoise octave = noise.getOctaveNoise(i);
        return octave == null ? null : new BlendedNoiseSampler.Octave(((IImprovedNoise) (Object) octave).fcg$permutation(), octave.xo, octave.yo, octave.zo);
    }

}
