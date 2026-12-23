package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import java.lang.ref.WeakReference;
import java.util.Arrays;

public final class EndErosion {

    private static final int SLOTS = 1 << 10;
    private static final ThreadLocal<EndErosion> LOCAL = ThreadLocal.withInitial(EndErosion::new);

    private final long[] columns = new long[SLOTS];
    private final double[] values = new double[SLOTS];
    private WeakReference<DensityFunction> erosion = new WeakReference<>(null);
    private boolean yFree;

    private EndErosion() {
    }

    public static EndErosion of(DensityFunction erosion) {
        if (erosion instanceof ColumnClimate || erosion instanceof DensityFunctions.MarkerOrMarked) return null;
        final EndErosion local = LOCAL.get();
        if (!local.erosion.refersTo(erosion)) {
            local.erosion = new WeakReference<>(erosion);
            local.yFree = SharedNoise.isYFree(erosion);
            Arrays.fill(local.values, Double.NaN);
        }
        return local.yFree ? local : null;
    }

    public double find(int x, int z) {
        final int slot = slot(x, z);
        return this.columns[slot] == ChunkPos.asLong(x, z) ? this.values[slot] : Double.NaN;
    }

    public double remember(int x, int z, double value) {
        final int slot = slot(x, z);
        this.columns[slot] = ChunkPos.asLong(x, z);
        this.values[slot] = value;
        return value;
    }

    private static int slot(int x, int z) {
        return (x >> 4 & 31) << 5 | (z >> 4 & 31);
    }
}
