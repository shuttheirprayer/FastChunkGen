package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.Map;

public interface MappedHolders {

    Map<DensityFunction, DensityFunction> fcg$mappedHolders();
}
