package com.misanthropy.fastchunkgen.opts.math.common;

import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;

public final class BlendedNoiseSampler {

    private static final int MAIN = 0, MIN = 8, MAX = 24, OCTAVES = 40;
    private static final int ROW_MASK = 1023;
    private static final double[] GRADIENTS = {
            1, 1, 0, 0, -1, 1, 0, 0, 1, -1, 0, 0, -1, -1, 0, 0,
            1, 0, 1, 0, -1, 0, 1, 0, 1, 0, -1, 0, -1, 0, -1, 0,
            0, 1, 1, 0, 0, -1, 1, 0, 0, 1, -1, 0, 0, -1, -1, 0,
            1, 1, 0, 0, 0, -1, 1, 0, -1, 1, 0, 0, 0, -1, -1, 0,
    };
    private static final ThreadLocal<Column> COLUMN = ThreadLocal.withInitial(Column::new);

    public record Octave(byte[] permutation, double xo, double yo, double zo) {
    }

    private final Octave[] octaves;
    private final double xzMultiplier, yMultiplier, xzFactor, yFactor, smear;
    private final Row[] rows = new Row[ROW_MASK + 1];

    // octaves: 8 main, 16 min limit, 16 max limit, null where absent
    public BlendedNoiseSampler(Octave[] octaves, double xzMultiplier, double yMultiplier, double xzFactor, double yFactor, double smearScaleMultiplier) {
        if (octaves.length != OCTAVES) throw new IllegalArgumentException("Expected " + OCTAVES + " octaves");
        this.octaves = octaves;
        this.xzMultiplier = xzMultiplier;
        this.yMultiplier = yMultiplier;
        this.xzFactor = xzFactor;
        this.yFactor = yFactor;
        this.smear = yMultiplier * smearScaleMultiplier;
    }

    public double sample(int x, int y, int z) {
        final Column column = COLUMN.get();
        if (column.owner != this || column.x != x || column.z != z) column.reset(this, x, z);
        Row row = this.rows[y & ROW_MASK];
        if (row == null || row.y != y) this.rows[y & ROW_MASK] = row = new Row(this, y);

        final double blend = (this.sum(column, row, MAIN, MIN) / 10.0D + 1.0D) / 2.0D;
        final double min = blend >= 1.0D ? 0.0D : this.sum(column, row, MIN, MAX);
        final double max = blend <= 0.0D ? 0.0D : this.sum(column, row, MAX, OCTAVES);
        return Mth.clampedLerp(min / 512.0D, max / 512.0D, blend) / 128.0D;
    }

    private double sum(Column column, Row row, int from, int to) {
        if (!column.ready[from]) column.fill(this, from, to);
        double sum = 0.0D;
        double inverse = 1.0D;
        for (int i = from; i < to; i++) {
            final Octave octave = this.octaves[i];
            if (octave != null) sum += noise(octave.permutation, column, row, i) * inverse;
            inverse *= 2.0D;
        }
        return sum;
    }

    private static double noise(byte[] p, Column column, Row row, int i) {
        final int gridY = row.grid[i];
        final int gridZ = column.gridZ[i];
        final int x0 = column.hash0[i] + gridY;
        final int x1 = column.hash1[i] + gridY;
        final int x0y0 = p[x0 & 255] + gridZ;
        final int x1y0 = p[x1 & 255] + gridZ;
        final int x0y1 = p[(x0 + 1) & 255] + gridZ;
        final int x1y1 = p[(x1 + 1) & 255] + gridZ;
        final double[] offsets = column.offsets, heights = row.heights;
        final int c4 = i << 2, r2 = i << 1;
        final double dx = offsets[c4], dy = heights[r2], dz = offsets[c4 + 1];
        final double ex = dx - 1.0D, ey = dy - 1.0D, ez = dz - 1.0D;
        final double fadeX = offsets[c4 + 2], fadeY = heights[r2 + 1];

        final double a = dot(p[x0y0 & 255], dx, dy, dz);
        final double b = dot(p[x1y0 & 255], ex, dy, dz);
        final double c = dot(p[x0y1 & 255], dx, ey, dz);
        final double d = dot(p[x1y1 & 255], ex, ey, dz);
        final double e = dot(p[(x0y0 + 1) & 255], dx, dy, ez);
        final double f = dot(p[(x1y0 + 1) & 255], ex, dy, ez);
        final double g = dot(p[(x0y1 + 1) & 255], dx, ey, ez);
        final double h = dot(p[(x1y1 + 1) & 255], ex, ey, ez);

        final double ab = a + fadeX * (b - a);
        final double cd = c + fadeX * (d - c);
        final double ef = e + fadeX * (f - e);
        final double gh = g + fadeX * (h - g);
        final double near = ab + fadeY * (cd - ab);
        final double far = ef + fadeY * (gh - ef);
        return near + offsets[c4 + 3] * (far - near);
    }

    private static double dot(int hash, double x, double y, double z) {
        final int i = (hash & 15) << 2;
        return GRADIENTS[i] * x + GRADIENTS[i | 1] * y + GRADIENTS[i | 2] * z;
    }

    private static double fade(double value) {
        return value * value * value * (value * (value * 6.0D - 15.0D) + 10.0D);
    }

    private static int octaveIndex(int i) {
        return i < MIN ? i : (i - MIN) & 15;
    }

    // Rows are published through a data race, which only final fields make safe
    private static final class Row {
        final int y;
        final int[] grid = new int[OCTAVES];
        final double[] heights = new double[OCTAVES * 2];

        Row(BlendedNoiseSampler sampler, int y) {
            this.y = y;
            final double limitY = (double) y * sampler.yMultiplier;
            final double mainY = limitY / sampler.yFactor;
            final double mainSmear = sampler.smear / sampler.yFactor;
            for (int i = 0; i < OCTAVES; i++) {
                final Octave octave = sampler.octaves[i];
                if (octave == null) continue;
                final double scale = 1.0D / (1 << octaveIndex(i));
                final double yMax = (i < MIN ? mainY : limitY) * scale;
                final double yScale = (i < MIN ? mainSmear : sampler.smear) * scale;
                final double shifted = PerlinNoise.wrap(yMax) + octave.yo;
                final int grid = Mth.floor(shifted);
                final double local = shifted - (double) grid;
                final double clamped = yMax >= 0.0D && yMax < local ? yMax : local;
                final double snapped = yScale != 0.0D ? (double) Mth.floor(clamped / yScale + (double) 1.0E-7F) * yScale : 0.0D;
                this.grid[i] = grid;
                this.heights[i << 1] = local - snapped;
                this.heights[(i << 1) + 1] = fade(local);
            }
        }
    }

    private static final class Column {
        BlendedNoiseSampler owner;
        int x, z;
        final boolean[] ready = new boolean[OCTAVES];
        final int[] hash0 = new int[OCTAVES], hash1 = new int[OCTAVES], gridZ = new int[OCTAVES];
        final double[] offsets = new double[OCTAVES * 4];

        void reset(BlendedNoiseSampler owner, int x, int z) {
            this.owner = owner;
            this.x = x;
            this.z = z;
            this.ready[MAIN] = this.ready[MIN] = this.ready[MAX] = false;
        }

        void fill(BlendedNoiseSampler sampler, int from, int to) {
            double noiseX = (double) this.x * sampler.xzMultiplier;
            double noiseZ = (double) this.z * sampler.xzMultiplier;
            if (from == MAIN) {
                noiseX /= sampler.xzFactor;
                noiseZ /= sampler.xzFactor;
            }
            for (int i = from; i < to; i++) {
                final Octave octave = sampler.octaves[i];
                if (octave == null) continue;
                final double scale = 1.0D / (1 << octaveIndex(i));
                final double shiftedX = PerlinNoise.wrap(noiseX * scale) + octave.xo;
                final double shiftedZ = PerlinNoise.wrap(noiseZ * scale) + octave.zo;
                final int gridX = Mth.floor(shiftedX);
                final int gridZ = Mth.floor(shiftedZ);
                final double dx = shiftedX - (double) gridX;
                final double dz = shiftedZ - (double) gridZ;
                this.hash0[i] = octave.permutation[gridX & 255];
                this.hash1[i] = octave.permutation[(gridX + 1) & 255];
                this.gridZ[i] = gridZ;
                this.offsets[i << 2] = dx;
                this.offsets[(i << 2) + 1] = dz;
                this.offsets[(i << 2) + 2] = fade(dx);
                this.offsets[(i << 2) + 3] = fade(dz);
            }
            this.ready[from] = true;
        }
    }

}
