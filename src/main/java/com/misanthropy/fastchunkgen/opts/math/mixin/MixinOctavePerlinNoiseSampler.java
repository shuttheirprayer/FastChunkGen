package com.misanthropy.fastchunkgen.opts.math.mixin;

import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PerlinNoise.class)
public class MixinOctavePerlinNoiseSampler {

    @Shadow @Final private double lowestFreqInputFactor;

    @Shadow @Final private double lowestFreqValueFactor;

    @Shadow @Final private ImprovedNoise[] noiseLevels;

    @Shadow @Final private DoubleList amplitudes;

    @Unique
    private ImprovedNoise[] fcg$octaves;

    @Unique
    private double[] fcg$inputFactors;

    @Unique
    private double[] fcg$valueFactors;

    @Unique
    private double[] fcg$amplitudes;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void onInit(CallbackInfo ci) {
        int count = 0;
        for (ImprovedNoise level : this.noiseLevels) {
            if (level != null) {
                count++;
            }
        }
        ImprovedNoise[] octaves = new ImprovedNoise[count];
        double[] inputFactors = new double[count];
        double[] valueFactors = new double[count];
        double[] amplitudes = new double[count];
        double e = this.lowestFreqInputFactor;
        double f = this.lowestFreqValueFactor;
        int k = 0;
        for (int i = 0; i < this.noiseLevels.length; ++i) {
            if (this.noiseLevels[i] != null) {
                octaves[k] = this.noiseLevels[i];
                inputFactors[k] = e;
                valueFactors[k] = f;
                amplitudes[k] = this.amplitudes.getDouble(i);
                k++;
            }
            e *= 2.0;
            f /= 2.0;
        }
        this.fcg$octaves = octaves;
        this.fcg$inputFactors = inputFactors;
        this.fcg$valueFactors = valueFactors;
        this.fcg$amplitudes = amplitudes;
    }

    /**
     * @author ishland
     * @reason remove frequent type conversion
     */
    @Overwrite
    public static double wrap(double value) {
        if (Math.abs(value) < 8388608.0) {
            return value;
        }
        return value - Math.floor(value / 3.3554432E7 + 0.5) * 3.3554432E7;
    }

    /**
     * @author ishland
     * @reason optimize for common cases
     */
    @Overwrite
    public double getValue(double x, double y, double z) {
        final ImprovedNoise[] octaves = this.fcg$octaves;
        final double[] inputFactors = this.fcg$inputFactors;
        final double[] valueFactors = this.fcg$valueFactors;
        final double[] amplitudes = this.fcg$amplitudes;
        double d = 0.0;
        for (int i = 0; i < octaves.length; ++i) {
            final double e = inputFactors[i];
            @SuppressWarnings("deprecation")
            double g = octaves[i].noise(wrap(x * e), wrap(y * e), wrap(z * e), 0.0, 0.0);
            d += amplitudes[i] * g * valueFactors[i];
        }
        return d;
    }

}
