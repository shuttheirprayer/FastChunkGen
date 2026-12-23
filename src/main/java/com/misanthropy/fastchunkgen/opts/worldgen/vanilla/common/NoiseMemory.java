package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import com.google.common.collect.MapMaker;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.List;
import java.util.concurrent.ConcurrentMap;

public final class NoiseMemory {

    private static final ConcurrentMap<RandomState, NoiseMemory> BY_STATE = new MapMaker().concurrencyLevel(1).weakKeys().makeMap();

    private record Hoisted(NoiseRouter from, NoiseRouter to) {
    }

    private final FlatColumnMemos flatColumns = new FlatColumnMemos();
    private volatile SharedNoise shared;
    private volatile Hoisted hoisted;
    private volatile Boolean cellsCacheOnce;

    private NoiseMemory() {
    }

    public static NoiseMemory of(RandomState random) {
        final NoiseMemory memory = BY_STATE.get(random);
        return memory != null ? memory : BY_STATE.computeIfAbsent(random, unused -> new NoiseMemory());
    }

    public FlatColumnMemos flatColumns() {
        return this.flatColumns.usable() ? this.flatColumns : null;
    }

    public SharedNoise shared(int minY, int height, int cellWidth, int cellHeight) {
        if (this.shared == null) {
            synchronized (this) {
                if (this.shared == null) this.shared = new SharedNoise(minY, height, cellWidth, cellHeight);
            }
        }
        return this.shared.fits(minY, height, cellWidth, cellHeight) ? this.shared : null;
    }

    public NoiseRouter hoisted(NoiseRouter router) {
        Hoisted hoisted = this.hoisted;
        if (hoisted == null || hoisted.from != router) {
            synchronized (this) {
                hoisted = this.hoisted;
                if (hoisted == null || hoisted.from != router) {
                    hoisted = new Hoisted(router, ColumnMarker.hoist(router));
                    this.hoisted = hoisted;
                }
            }
        }
        return hoisted.to;
    }

    public boolean cellsCacheOnce(List<?> cellCaches) {
        if (this.cellsCacheOnce == null) this.cellsCacheOnce = SharedNoise.cachesOnce(cellCaches);
        return this.cellsCacheOnce;
    }
}
