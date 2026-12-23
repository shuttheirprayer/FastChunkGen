package com.misanthropy.fastchunkgen.opts.worldgen.general.common.random_instances;

import com.misanthropy.fastchunkgen.base.mixin.access.*;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.jetbrains.annotations.Nullable;

public final class RandomUtils {

    private RandomUtils() {
    }

    @Nullable
    public static RandomSource reusableFor(PositionalRandomFactory factory) {
        if (factory instanceof XoroshiroRandomSource.XoroshiroPositionalRandomFactory) return new XoroshiroRandomSource(0L, 0L);
        if (factory instanceof LegacyRandomSource.LegacyPositionalRandomFactory) return new SingleThreadedRandomSource(0L);
        return null;
    }

    public static RandomSource at(PositionalRandomFactory factory, @Nullable RandomSource reused, int x, int y, int z) {
        if (reused == null) return factory.at(x, y, z);
        if (factory instanceof XoroshiroRandomSource.XoroshiroPositionalRandomFactory) {
            final IXoroshiro128PlusPlusRandomImpl implementation = (IXoroshiro128PlusPlusRandomImpl) ((IXoroshiro128PlusPlusRandom) reused).getImplementation();
            final IXoroshiro128PlusPlusRandomDeriver seeds = (IXoroshiro128PlusPlusRandomDeriver) factory;
            implementation.setSeedLo(Mth.getSeed(x, y, z) ^ seeds.getSeedLo());
            implementation.setSeedHi(seeds.getSeedHi());
        } else {
            ((ISimpleRandom) reused).invokeSetSeed(Mth.getSeed(x, y, z) ^ ((IAtomicSimpleRandomDeriver) factory).getSeed());
        }
        return reused;
    }

}
