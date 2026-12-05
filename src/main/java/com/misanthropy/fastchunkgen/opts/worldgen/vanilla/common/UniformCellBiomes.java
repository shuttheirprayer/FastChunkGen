package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.LinearCongruentialGenerator;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.function.Function;

public final class UniformCellBiomes implements Function<BlockPos, Holder<Biome>> {

    private static final int SPAN = 5;

    private final BiomeManager.NoiseBiomeSource source;
    private final long zoomSeed;
    private final Function<BlockPos, Holder<Biome>> fallback;
    private final int minQX;
    private final int minQY;
    private final int minQZ;
    private final int sizeY;
    private final Object[] cells;
    private int mixedCalls;

    public UniformCellBiomes(BiomeManager.NoiseBiomeSource source, long zoomSeed, Function<BlockPos, Holder<Biome>> fallback, ChunkAccess chunk) {
        this.source = source;
        this.zoomSeed = zoomSeed;
        this.fallback = fallback;
        this.minQX = (chunk.getPos().getMinBlockX() - 2) >> 2;
        this.minQZ = (chunk.getPos().getMinBlockZ() - 2) >> 2;
        this.minQY = (chunk.getMinBuildHeight() - 2) >> 2;
        this.sizeY = Math.max(((chunk.getMaxBuildHeight() - 3) >> 2) - this.minQY + 1, 0);
        this.cells = new Object[SPAN * SPAN * this.sizeY];
    }

    @SuppressWarnings("unchecked")
    @Override
    public Holder<Biome> apply(BlockPos pos) {
        final int qx = (pos.getX() - 2) >> 2;
        final int qy = (pos.getY() - 2) >> 2;
        final int qz = (pos.getZ() - 2) >> 2;
        final int dx = qx - this.minQX;
        final int dy = qy - this.minQY;
        final int dz = qz - this.minQZ;
        if (dx < 0 || dx >= SPAN || dz < 0 || dz >= SPAN || dy < 0 || dy >= this.sizeY) return this.fallback.apply(pos);
        final int index = (dy * SPAN + dz) * SPAN + dx;
        Object value = this.cells[index];
        if (value == null) {
            value = this.cell(qx, qy, qz);
            this.cells[index] = value;
        }
        if (!(value instanceof Mixed mixed)) return (Holder<Biome>) value;
        if (ShortcutVerify.BIOME_ZOOM.broken()) return this.fallback.apply(pos);
        final Holder<Biome> biome = mixed.biome(pos.getX() - 2, pos.getY() - 2, pos.getZ() - 2);
        final int n = ++this.mixedCalls;
        if (ShortcutVerify.ENABLED || n == 1 || ShortcutVerify.due(n)) {
            final Holder<Biome> expected = this.fallback.apply(pos);
            if (ShortcutVerify.ENABLED) ShortcutVerify.BIOME_ZOOM.record(expected == biome, pos.immutable());
            if (expected != biome) {
                ShortcutVerify.BIOME_ZOOM.broke(pos.immutable());
                return expected;
            }
        }
        return biome;
    }

    private Object cell(int qx, int qy, int qz) {
        final Holder<Biome> first = this.source.getNoiseBiome(qx, qy, qz);
        Holder<Biome>[] biomes = null;
        for (int corner = 1; corner < 8; corner++) {
            final Holder<Biome> biome = this.source.getNoiseBiome(qx + (corner >> 2 & 1), qy + (corner >> 1 & 1), qz + (corner & 1));
            if (biomes == null && biome != first) {
                biomes = newBiomes(8);
                for (int earlier = 0; earlier < corner; earlier++) biomes[earlier] = first;
            }
            if (biomes != null) biomes[corner] = biome;
        }
        if (biomes == null) return first;
        final double[] fiddles = new double[24];
        for (int corner = 0; corner < 8; corner++) {
            final long x = qx + (corner >> 2 & 1);
            final long y = qy + (corner >> 1 & 1);
            final long z = qz + (corner & 1);
            long seed = LinearCongruentialGenerator.next(this.zoomSeed, x);
            seed = LinearCongruentialGenerator.next(seed, y);
            seed = LinearCongruentialGenerator.next(seed, z);
            seed = LinearCongruentialGenerator.next(seed, x);
            seed = LinearCongruentialGenerator.next(seed, y);
            seed = LinearCongruentialGenerator.next(seed, z);
            fiddles[corner * 3] = fiddle(seed);
            seed = LinearCongruentialGenerator.next(seed, this.zoomSeed);
            fiddles[corner * 3 + 1] = fiddle(seed);
            seed = LinearCongruentialGenerator.next(seed, this.zoomSeed);
            fiddles[corner * 3 + 2] = fiddle(seed);
        }
        return new Mixed(biomes, fiddles);
    }

    @SuppressWarnings("unchecked")
    private static Holder<Biome>[] newBiomes(int size) {
        return new Holder[size];
    }

    private static double fiddle(long seed) {
        final double value = (double) Math.floorMod(seed >> 24, 1024) / 1024.0D;
        return (value - 0.5D) * 0.9D;
    }

    private record Mixed(Holder<Biome>[] biomes, double[] fiddles) {

        Holder<Biome> biome(int x, int y, int z) {
            final double fx = (double) (x & 3) / 4.0D;
            final double fy = (double) (y & 3) / 4.0D;
            final double fz = (double) (z & 3) / 4.0D;
            int best = 0;
            double bestDistance = Double.POSITIVE_INFINITY;
            for (int corner = 0; corner < 8; corner++) {
                final double ox = (corner & 4) == 0 ? fx : fx - 1.0D;
                final double oy = (corner & 2) == 0 ? fy : fy - 1.0D;
                final double oz = (corner & 1) == 0 ? fz : fz - 1.0D;
                final double distance = Mth.square(oz + this.fiddles[corner * 3 + 2]) + Mth.square(oy + this.fiddles[corner * 3 + 1]) + Mth.square(ox + this.fiddles[corner * 3]);
                if (bestDistance > distance) {
                    best = corner;
                    bestDistance = distance;
                }
            }
            return this.biomes[best];
        }
    }
}
