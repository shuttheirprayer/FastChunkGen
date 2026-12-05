package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface_tail;

import net.minecraft.world.level.chunk.LinearPalette;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LinearPalette.class)
public interface ILinearPalette {

    @Accessor("values")
    Object[] fcg$values();

    @Accessor("size")
    int fcg$size();
}
