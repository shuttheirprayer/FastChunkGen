package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface;

import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.SurfaceNoise;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.ArrayList;
import java.util.List;

@Mixin(SurfaceRules.Context.class)
public abstract class MixinSurfaceContext implements SurfaceNoise.Cache {

    @Unique
    private final List<SurfaceNoise> fcg$noises = new ArrayList<>();

    @Override
    public SurfaceNoise fcg$noise(NormalNoise noise) {
        for (SurfaceNoise known : this.fcg$noises) {
            if (known.isFor(noise)) return known;
        }
        final SurfaceNoise added = new SurfaceNoise(noise);
        this.fcg$noises.add(added);
        return added;
    }
}
