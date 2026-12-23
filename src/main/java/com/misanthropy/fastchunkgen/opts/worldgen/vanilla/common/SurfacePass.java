package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface.ISurfaceContext;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface_tail.ILinearPalette;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BlockColumn;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LinearPalette;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.SingleValuePalette;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.SurfaceRules;

import java.util.List;

public final class SurfacePass {

    private static final int COLUMNS = 256;
    private static final int UNKNOWN = Integer.MIN_VALUE;

    private record Canary(int x, int z, BlockState[] expected) {
    }

    private final ChunkAccess chunk;
    private final BlockColumn column;
    private final ISurfaceContext context;
    private final SurfaceRules.SurfaceRule rule;
    private final BlockState defaultBlock;
    private final SurfaceTail.Plan plan;
    private final int bottom;
    private final int[] swappedColumns;
    private final long[] waiting;
    private Canary canary;
    private boolean shortened;
    private int cut;
    private int airBelow;

    public SurfacePass(ChunkAccess chunk, BlockColumn column, SurfaceRules.Context context, SurfaceRules.SurfaceRule rule, BlockState defaultBlock, SurfaceTail.Plan plan) {
        this.chunk = chunk;
        this.column = column;
        this.context = (ISurfaceContext) (Object) context;
        this.rule = rule;
        this.defaultBlock = defaultBlock;
        this.plan = plan;
        this.bottom = chunk.getMinBuildHeight();
        this.swappedColumns = new int[plan.swapSections()];
        this.waiting = new long[plan.swapSections() * (COLUMNS >> 6)];
    }

    public int beginColumn() {
        this.checkCanary();
        this.shortened = false;
        if (!this.plan.useful() || ShortcutVerify.SURFACE_TAIL.broken()) return this.bottom;
        final int cut = Math.min(this.context.fcg$getMinSurfaceLevel() - 1, this.plan.top);
        if (cut < this.bottom) return this.bottom;
        final int fullSections = Math.min(cut - this.bottom + 1 >> 4, this.swappedColumns.length);
        for (int section = 0; section < fullSections; section++) {
            if (this.plan.swap(section) != null) this.swappedColumns[section]++;
        }
        if (ShortcutVerify.SURFACE_TAIL.firstOrDue()) {
            this.canary = this.predict(cut);
            return this.bottom;
        }
        this.applyBelow(cut, fullSections);
        this.shortened = true;
        this.cut = cut;
        this.airBelow = UNKNOWN;
        return cut + 1;
    }

    private void applyBelow(int cut, int fullSections) {
        final int x = this.context.fcg$getBlockX();
        final int z = this.context.fcg$getBlockZ();
        final int columnIndex = x & 15 | (z & 15) << 4;
        for (int y = this.plan.highestChange(cut); y >= this.bottom; y = this.plan.highestChange(y - 1)) {
            final int section = y - this.bottom >> 4;
            if (section < fullSections && this.plan.swap(section) != null) {
                this.waiting[section * 4 + (columnIndex >> 6)] |= 1L << (columnIndex & 63);
                y = this.bottom + (section << 4);
                continue;
            }
            if (this.column.getBlock(y) != this.defaultBlock) continue;
            final BlockState result;
            if (this.plan.kind(y) == SurfaceTail.STATE) {
                result = this.plan.state(y);
            } else {
                this.context.fcg$updateY(1, 1, Integer.MIN_VALUE, x, y, z);
                result = this.rule.tryApply(x, y, z);
            }
            if (result != null && result != this.defaultBlock) this.column.setBlock(y, result);
        }
    }

    public int stoneDepthBelow(int y, int found) {
        if (!this.shortened || found != y - DimensionType.WAY_BELOW_MIN_Y + 1) return found;
        if (this.airBelow == UNKNOWN) {
            int below = this.cut - 1;
            while (isStone(this.column.getBlock(below))) below--;
            this.airBelow = below;
        }
        return y - this.airBelow;
    }

    private static boolean isStone(BlockState state) {
        return !state.isAir() && state.getFluidState().isEmpty();
    }

    private Canary predict(int cut) {
        final BlockState[] expected = new BlockState[cut - this.bottom + 1];
        for (int y = cut; y >= this.bottom; y--) {
            final byte kind = this.plan.kind(y);
            if (kind == SurfaceTail.POSITIONAL) continue;
            final BlockState state = this.column.getBlock(y);
            expected[y - this.bottom] = kind == SurfaceTail.STATE && state == this.defaultBlock ? this.plan.state(y) : state;
        }
        return new Canary(this.context.fcg$getBlockX(), this.context.fcg$getBlockZ(), expected);
    }

    private void checkCanary() {
        final Canary canary = this.canary;
        if (canary == null) return;
        this.canary = null;
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < canary.expected.length; i++) {
            if (canary.expected[i] == null) continue;
            final BlockState actual = this.chunk.getBlockState(pos.set(canary.x, this.bottom + i, canary.z));
            if (!ShortcutVerify.SURFACE_TAIL.check(canary.expected[i], actual, pos)) return;
        }
    }

    public void finish() {
        this.checkCanary();
        for (int section = 0; section < this.swappedColumns.length; section++) {
            final BlockState swap = this.plan.swap(section);
            if (swap == null) continue;
            final boolean whole = this.swappedColumns[section] == COLUMNS && !ShortcutVerify.SURFACE_TAIL.broken();
            final LevelChunkSection blocks = this.chunk.getSection(section);
            if (whole && this.swapPalette(blocks, swap)) SectionWriter.recountForLithium(blocks);
            else this.swapBlocks(section, swap);
        }
    }

    private void swapBlocks(int section, BlockState swap) {
        final ChunkPos chunkPos = this.chunk.getPos();
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        final int minY = this.bottom + (section << 4);
        for (int columnIndex = 0; columnIndex < COLUMNS; columnIndex++) {
            if ((this.waiting[section * 4 + (columnIndex >> 6)] & 1L << (columnIndex & 63)) == 0) continue;
            pos.setX(chunkPos.getMinBlockX() + (columnIndex & 15)).setZ(chunkPos.getMinBlockZ() + (columnIndex >> 4));
            for (int y = minY + 15; y >= minY; y--) {
                if (SurfaceWrites.get(this.chunk, pos.setY(y)) == this.defaultBlock) SurfaceWrites.set(this.chunk, pos, swap, false);
            }
        }
    }

    private boolean swapPalette(LevelChunkSection section, BlockState swap) {
        final PalettedContainer<BlockState> states = section.getStates();
        if (states.getClass() != PalettedContainer.class) return false;
        states.acquire();
        try {
            final PalettedContainer.Data<BlockState> data = states.data;
            final Palette<BlockState> palette = data.palette();
            if (palette instanceof SingleValuePalette<BlockState>) {
                if (palette.valueFor(0) == this.defaultBlock) {
                    states.data = new PalettedContainer.Data<>(data.configuration(), data.storage(), SingleValuePalette.create(0, Block.BLOCK_STATE_REGISTRY, states, List.of(swap)));
                }
                return true;
            }
            return palette instanceof LinearPalette<BlockState> && this.swapEntry((ILinearPalette) palette, swap);
        } finally {
            states.release();
        }
    }

    private boolean swapEntry(ILinearPalette palette, BlockState swap) {
        final Object[] values = palette.fcg$values();
        int stone = -1;
        for (int i = 0; i < palette.fcg$size(); i++) {
            if (values[i] == swap) return false;
            if (values[i] == this.defaultBlock) stone = i;
        }
        if (stone >= 0) values[stone] = swap;
        return true;
    }
}
