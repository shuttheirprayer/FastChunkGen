package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import net.minecraft.world.level.levelgen.synth.NormalNoise;

public final class SurfaceNoise {

    private final NormalNoise noise;
    private int x = Integer.MIN_VALUE;
    private int z = Integer.MIN_VALUE;
    private double value;

    public SurfaceNoise(NormalNoise noise) {
        this.noise = noise;
    }

    public boolean isFor(NormalNoise noise) {
        return this.noise == noise;
    }

    public double at(int x, int z) {
        if (x != this.x || z != this.z) {
            this.value = this.noise.getValue(x, 0.0D, z);
            this.x = x;
            this.z = z;
        }
        return this.value;
    }

    public interface Cache {

        SurfaceNoise fcg$noise(NormalNoise noise);

    }
}
