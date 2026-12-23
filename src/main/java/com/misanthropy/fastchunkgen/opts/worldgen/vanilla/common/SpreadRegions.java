package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import com.misanthropy.fastchunkgen.opts.worldgen.general.common.random_instances.SimplifiedAtomicSimpleRandom;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;

import java.util.concurrent.atomic.AtomicReferenceArray;

public final class SpreadRegions {
    private static final ThreadLocal<WorldgenRandom> RANDOM = ThreadLocal.withInitial(
            () -> new WorldgenRandom(new SimplifiedAtomicSimpleRandom(0L)));
    private final AtomicReferenceArray<Entry> slots = new AtomicReferenceArray<>(64);

    public ChunkPos candidate(long seed, int x, int z, int spacing, int separation, int salt, RandomSpreadType type) {
        int rx = Math.floorDiv(x, spacing);
        int rz = Math.floorDiv(z, spacing);
        int index = (rx & 7) | ((rz & 7) << 3);
        Entry hit = slots.get(index);
        if (hit != null && hit.rx == rx && hit.rz == rz && hit.seed == seed && hit.spacing == spacing
                && hit.separation == separation && hit.salt == salt && hit.type == type) {
            return hit.pos;
        }

        WorldgenRandom random = RANDOM.get();
        random.setLargeFeatureWithSalt(seed, rx, rz, salt);
        int bound = spacing - separation;
        ChunkPos pos = new ChunkPos(rx * spacing + type.evaluate(random, bound), rz * spacing + type.evaluate(random, bound));
        slots.lazySet(index, new Entry(seed, rx, rz, spacing, separation, salt, type, pos));
        return pos;
    }

    private record Entry(long seed, int rx, int rz, int spacing, int separation, int salt, RandomSpreadType type, ChunkPos pos) {}
}
