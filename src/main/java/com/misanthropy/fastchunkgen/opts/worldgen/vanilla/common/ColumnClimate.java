package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import com.google.common.collect.MapMaker;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.Arrays;
import java.util.concurrent.ConcurrentMap;

public final class ColumnClimate implements DensityFunction {

    private static final ConcurrentMap<DensityFunction, Boolean> Y_FREE = new MapMaker().concurrencyLevel(1).weakKeys().makeMap();

    private final DensityFunction wrapped;
    private final Thread owner = Thread.currentThread();
    private final long[] keys = new long[16];
    private final double[] values = new double[16];
    private int hits = ShortcutVerify.start();

    private ColumnClimate(DensityFunction wrapped) {
        this.wrapped = wrapped;
        Arrays.fill(this.keys, Long.MIN_VALUE);
    }

    public static DensityFunction cache(DensityFunction wrapped, DensityFunction unwrapped) {
        Boolean yFree = Y_FREE.get(unwrapped);
        if (yFree == null) {
            yFree = SharedNoise.isYFree(wrapped);
            Y_FREE.put(unwrapped, yFree);
        }
        return yFree && !ShortcutVerify.COLUMN.broken() ? new ColumnClimate(wrapped) : wrapped;
    }

    @Override
    public double compute(FunctionContext context) {
        if (Thread.currentThread() != this.owner) return this.wrapped.compute(context);
        final int x = context.blockX();
        final int z = context.blockZ();
        final long key = (long) x << 32 | (z & 0xFFFFFFFFL);
        final int slot = (x >> 2 & 3) << 2 | (z >> 2 & 3);
        if (this.keys[slot] == key) {
            if (ShortcutVerify.due(++this.hits)) {
                final double actual = this.wrapped.compute(context);
                if (!ShortcutVerify.COLUMN.check(this.values[slot], actual, x, context.blockY(), z)) this.values[slot] = actual;
            }
            return this.values[slot];
        }
        final double value = this.wrapped.compute(context);
        this.keys[slot] = key;
        this.values[slot] = value;
        return value;
    }

    @Override
    public void fillArray(double[] array, ContextProvider provider) {
        this.wrapped.fillArray(array, provider);
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        return this.wrapped.mapAll(visitor);
    }

    @Override
    public double minValue() {
        return this.wrapped.minValue();
    }

    @Override
    public double maxValue() {
        return this.wrapped.maxValue();
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return this.wrapped.codec();
    }
}
