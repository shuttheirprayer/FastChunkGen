package com.misanthropy.fastchunkgen.opts.math.mixin;

import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ImprovedNoise.class)
public interface IImprovedNoise {

    @Accessor("p")
    byte[] fcg$permutation();

}
