package com.misanthropy.fastchunkgen.opts.allocs.common;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.structure.templatesystem.AlwaysTrueTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockStateMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.Set;
import java.util.function.Function;

public final class OreVein implements Function<BlockPos, BlockState>, AutoCloseable {

    private static final ThreadLocal<OreVein> LOCAL = ThreadLocal.withInitial(OreVein::new);
    private static final Set<Class<?>> STEADY_TESTS = Set.of(TagMatchTest.class, BlockMatchTest.class, BlockStateMatchTest.class, AlwaysTrueTest.class);
    private static final double SWALLOW_MARGIN = 0.01D;

    private int[] taken = new int[1024];
    private double[] blobs = new double[64 * 4];
    private double[] heights = new double[32];
    private double[] depths = new double[32];
    private int[] rows = new int[256 * 4];
    private int rowCount;
    private int columns;
    private int chunks;
    private boolean inOrder;
    private long[] keys = new long[16];
    private LevelChunkSection[] sections = new LevelChunkSection[16];
    private int sectionCount;
    @Nullable
    private LevelChunkSection last;
    private long lastKey;
    @Nullable
    private WorldGenLevel level;

    private OreVein() {
    }

    public static OreVein open(WorldGenLevel level) {
        OreVein vein = LOCAL.get();
        if (vein.level != null) vein = new OreVein();
        vein.level = level;
        return vein;
    }

    public static boolean isSteady(OreConfiguration config) {
        if (config.discardChanceOnAirExposure > 0.0F) return false;
        for (OreConfiguration.TargetBlockState target : config.targetStates) {
            if (!STEADY_TESTS.contains(target.target.getClass())) return false;
        }
        return true;
    }

    public void shape(RandomSource random, int size, double minX, double maxX, double minZ, double maxZ, double minY, double maxY, int x, int y, int z, boolean inOrder) {
        if (this.blobs.length < size * 4) this.blobs = new double[size * 4];
        final double[] blobs = this.blobs;
        double largest = 0.0D;
        for (int i = 0; i < size; i++) {
            final float progress = (float) i / (float) size;
            final double scale = random.nextDouble() * (double) size / 16.0D;
            final double radius = ((double) (Mth.sin((float) Math.PI * progress) + 1.0F) * scale + 1.0D) / 2.0D;
            blobs[i * 4] = Mth.lerp(progress, minX, maxX);
            blobs[i * 4 + 1] = Mth.lerp(progress, minY, maxY);
            blobs[i * 4 + 2] = Mth.lerp(progress, minZ, maxZ);
            blobs[i * 4 + 3] = radius;
            largest = Math.max(largest, radius);
        }
        final double reach = (largest + SWALLOW_MARGIN) * (largest + SWALLOW_MARGIN);
        for (int i = 0; i < size - 1; i++) {
            if (!(blobs[i * 4 + 3] <= 0.0D)) dropSwallowed(blobs, i, size, reach);
        }
        this.columns = extent(minX, maxX, largest, x);
        this.chunks = (z + extent(minZ, maxZ, largest, z) >> 4) - (z >> 4) + 1;
        final int length = this.columns * extent(minY, maxY, largest, y) * this.chunks;
        if (this.taken.length < length) this.taken = new int[length];
        else Arrays.fill(this.taken, 0, length, 0);
        this.rowCount = 0;
        this.inOrder = inOrder;
        final int bottom = this.level.getMinBuildHeight();
        final int top = this.level.getMaxBuildHeight() - 1;
        for (int i = 0; i < size; i++) {
            if (!(blobs[i * 4 + 3] < 0.0D)) this.addBlob(i, x, y, z, bottom, top);
        }
        if (inOrder) return;
        for (int i = 3; i < this.rowCount * 4; i += 4) this.rows[i] = this.taken[this.rows[i]];
    }

    private static int extent(double from, double to, double radius, int start) {
        return Math.max(Mth.floor(Math.max(from, to) + radius) - start, 0) + 2;
    }

    private static void dropSwallowed(double[] blobs, int i, int size, double reach) {
        final double x = blobs[i * 4], y = blobs[i * 4 + 1], z = blobs[i * 4 + 2], radius = blobs[i * 4 + 3];
        for (int j = i + 1; j < size; j++) {
            final double dx = x - blobs[j * 4];
            final double dy = y - blobs[j * 4 + 1];
            final double dz = z - blobs[j * 4 + 2];
            final double distance = dx * dx + dy * dy + dz * dz;
            if (distance > reach) return;
            if (blobs[j * 4 + 3] <= 0.0D) continue;
            final double dr = radius - blobs[j * 4 + 3];
            if (!(dr * dr > distance)) continue;
            if (!(dr > 0.0D)) {
                blobs[i * 4 + 3] = -1.0D;
                return;
            }
            blobs[j * 4 + 3] = -1.0D;
        }
    }

    private void addBlob(int i, int x, int y, int z, int bottom, int top) {
        final double cx = this.blobs[i * 4], cy = this.blobs[i * 4 + 1], cz = this.blobs[i * 4 + 2], radius = this.blobs[i * 4 + 3];
        final int fromX = Math.max(Mth.floor(cx - radius), x), toX = Math.max(Mth.floor(cx + radius), fromX);
        final int lowest = Math.max(Mth.floor(cy - radius), y);
        final int fromY = Math.max(lowest, bottom), toY = Math.min(Math.max(Mth.floor(cy + radius), lowest), top);
        final int fromZ = Math.max(Mth.floor(cz - radius), z), toZ = Math.max(Mth.floor(cz + radius), fromZ);
        final double[] heights = this.heights = squares(this.heights, fromY, toY, cy, radius);
        final double[] depths = this.depths = squares(this.depths, fromZ, toZ, cz, radius);
        for (int px = fromX; px <= toX; px++) {
            final double dx = ((double) px + 0.5D - cx) / radius;
            if (!(dx * dx < 1.0D)) continue;
            for (int py = fromY; py <= toY; py++) {
                final double flat = dx * dx + heights[py - fromY];
                if (!(flat < 1.0D)) continue;
                int from = 0, to = toZ - fromZ;
                while (from <= to && !(flat + depths[from] < 1.0D)) from++;
                while (from < to && !(flat + depths[to] < 1.0D)) to--;
                if (from <= to) this.addRow(px, py, fromZ + from, fromZ + to, (px - x + (py - y) * this.columns) * this.chunks - (z >> 4));
            }
        }
    }

    private static double[] squares(double[] reused, int from, int to, double center, double radius) {
        final double[] squares = reused.length > to - from ? reused : new double[(to - from + 1) * 2];
        for (int i = from; i <= to; i++) {
            final double distance = ((double) i + 0.5D - center) / radius;
            squares[i - from] = distance * distance;
        }
        return squares;
    }

    private void addRow(int x, int y, int fromZ, int toZ, int row) {
        for (int chunk = fromZ >> 4; chunk <= toZ >> 4; chunk++) {
            final int from = Math.max(fromZ - (chunk << 4), 0);
            final int to = Math.min(toZ - (chunk << 4), 15);
            final int blocks = (2 << to) - (1 << from);
            final int before = this.taken[row + chunk];
            this.taken[row + chunk] = before | blocks;
            if (!this.inOrder) {
                if (before == 0) this.addRow(x, y, chunk << 4, row + chunk);
            } else if ((blocks & ~before) != 0) {
                this.addRow(x, y, chunk << 4, blocks & ~before);
            }
        }
    }

    private void addRow(int x, int y, int z, int blocks) {
        final int i = this.rowCount++ * 4;
        if (i == this.rows.length) this.rows = Arrays.copyOf(this.rows, i * 2);
        this.rows[i] = x;
        this.rows[i + 1] = y;
        this.rows[i + 2] = z;
        this.rows[i + 3] = blocks;
    }

    public int rows() {
        return this.rowCount;
    }

    public int x(int row) {
        return this.rows[row * 4];
    }

    public int y(int row) {
        return this.rows[row * 4 + 1];
    }

    public int z(int row) {
        return this.rows[row * 4 + 2];
    }

    public int blocks(int row) {
        return this.rows[row * 4 + 3];
    }

    @Nullable
    public LevelChunkSection getSection(BlockPos pos) {
        final long key = SectionPos.asLong(pos);
        if (this.last == null || this.lastKey != key) {
            this.last = this.findSection(pos, key);
            this.lastKey = key;
        }
        return this.last;
    }

    @Nullable
    private LevelChunkSection findSection(BlockPos pos, long key) {
        for (int i = 0; i < this.sectionCount; i++) {
            if (this.keys[i] == key) return this.sections[i];
        }
        final int index = this.level.getSectionIndex(pos.getY());
        if (index < 0 || index >= this.level.getSectionsCount()) return null;
        final LevelChunkSection section = this.level.getChunk(pos.getX() >> 4, pos.getZ() >> 4).getSection(index);
        section.acquire();
        if (this.sectionCount == this.keys.length) {
            this.keys = Arrays.copyOf(this.keys, this.sectionCount * 2);
            this.sections = Arrays.copyOf(this.sections, this.sectionCount * 2);
        }
        this.keys[this.sectionCount] = key;
        this.sections[this.sectionCount++] = section;
        return section;
    }

    @Override
    public BlockState apply(BlockPos pos) {
        final LevelChunkSection section = this.getSection(pos);
        return section == null ? Blocks.AIR.defaultBlockState() : section.getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    @Override
    public void close() {
        try {
            for (int i = 0; i < this.sectionCount; i++) this.sections[i].release();
        } finally {
            Arrays.fill(this.sections, 0, this.sectionCount, null);
            this.sectionCount = 0;
            this.last = null;
            this.level = null;
        }
    }
}
