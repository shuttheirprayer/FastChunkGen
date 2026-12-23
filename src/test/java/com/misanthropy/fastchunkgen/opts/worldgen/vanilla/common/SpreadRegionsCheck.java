package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;

import java.util.SplittableRandom;
import java.util.stream.IntStream;

public final class SpreadRegionsCheck {
    public static void main(String[] args) {
        SpreadRegions regions = new SpreadRegions();
        int[] sizes = {2, 3, 8, 17, 32, 4096, 1875000};
        IntStream.range(0, 8).parallel().forEach(worker -> {
            SplittableRandom values = new SplittableRandom(worker);
            for (int i = 0; i < 25000; i++) {
                int spacing = sizes[i % sizes.length];
                int separation = values.nextInt(spacing);
                long seed = values.nextLong();
                int salt = values.nextInt();
                int x = i % 2 == 0 ? values.nextInt() : -1;
                int z = i % 2 == 0 ? values.nextInt() : 0;
                for (RandomSpreadType type : RandomSpreadType.values()) {
                    int rx = Math.floorDiv(x, spacing), rz = Math.floorDiv(z, spacing);
                    WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
                    random.setLargeFeatureWithSalt(seed, rx, rz, salt);
                    int bound = spacing - separation;
                    ChunkPos expected = new ChunkPos(rx * spacing + type.evaluate(random, bound),
                            rz * spacing + type.evaluate(random, bound));
                    for (int repeat = 0; repeat < 2; repeat++) {
                        ChunkPos actual = regions.candidate(seed, x, z, spacing, separation, salt, type);
                        if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual);
                    }
                }
            }
        });
        System.out.println("800000 spread checks passed");
    }
}
