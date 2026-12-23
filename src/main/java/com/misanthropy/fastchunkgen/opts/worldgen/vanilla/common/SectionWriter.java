package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import com.misanthropy.fastchunkgen.base.common.compat.ModCompat;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LinearPalette;
import net.minecraft.world.level.chunk.PalettedContainer;

public final class SectionWriter {

    private static final int PALETTE_SIZE = 16, NO_SLOT = -1;
    private static final long EVERY_BLOCK = 0x1111111111111111L;

    private final LevelChunkSection section;
    private final PalettedContainer<BlockState> container;
    private final BlockState[] states = new BlockState[PALETTE_SIZE];
    private final long[] ids = new long[PALETTE_SIZE];
    private final boolean[] ticks = new boolean[PALETTE_SIZE];
    private final boolean[] fluids = new boolean[PALETTE_SIZE];
    private int known;
    private PalettedContainer.Data<BlockState> data;
    private long[] raw;
    private boolean vanilla;

    public SectionWriter(LevelChunkSection section) {
        this.section = section;
        this.container = section.getStates();
        this.vanilla = !Config.writeNoiseDirectly || !section.hasOnlyAir() || this.container.getClass() != PalettedContainer.class;
    }

    public boolean write(int x, int y, int z, BlockState state) {
        final int slot = this.slot(state);
        if (slot == NO_SLOT) return false;
        this.raw[y << 4 | z] |= this.ids[slot] << (x << 2);
        this.count(slot, 1);
        return true;
    }

    public boolean writeRow(int x, int y, int z, int width, BlockState state) {
        final int slot = this.slot(state);
        if (slot == NO_SLOT) return false;
        this.raw[y << 4 | z] |= this.ids[slot] * (EVERY_BLOCK >>> 64 - (width << 2)) << (x << 2);
        this.count(slot, width);
        return true;
    }

    public void finish() {
        if (this.raw != null) recountForLithium(this.section);
    }

    static void recountForLithium(LevelChunkSection section) {
        if (!ModCompat.isLithiumFamilyPresent()) return;
        final short blocks = section.nonEmptyBlockCount;
        final short ticking = section.tickingBlockCount;
        final short fluids = section.tickingFluidCount;
        section.recalcBlockCounts();
        section.nonEmptyBlockCount = blocks;
        section.tickingBlockCount = ticking;
        section.tickingFluidCount = fluids;
    }

    private void count(int slot, int blocks) {
        this.section.nonEmptyBlockCount += blocks;
        if (this.ticks[slot]) this.section.tickingBlockCount += blocks;
        if (this.fluids[slot]) this.section.tickingFluidCount += blocks;
    }

    private int slot(BlockState state) {
        if (this.vanilla || this.raw == null && !this.start()) return NO_SLOT;
        if (this.container.data != this.data) return this.leaveToVanilla();
        for (int i = 0; i < this.known; i++) {
            if (this.states[i] == state) return i;
        }
        if (state.isAir()) return NO_SLOT;
        final int id = this.data.palette().idFor(state);
        if (this.container.data != this.data || this.known == PALETTE_SIZE) return this.leaveToVanilla();
        this.states[this.known] = state;
        this.ids[this.known] = id;
        this.ticks[this.known] = state.isRandomlyTicking();
        this.fluids[this.known] = !state.getFluidState().isEmpty();
        return this.known++;
    }

    private int leaveToVanilla() {
        this.vanilla = true;
        return NO_SLOT;
    }

    private boolean start() {
        if (this.section.hasOnlyAir()) return false;
        final PalettedContainer.Data<BlockState> current = this.container.data;
        if (!(current.palette() instanceof LinearPalette) || current.storage().getBits() != 4) {
            this.vanilla = true;
            return false;
        }
        this.data = current;
        this.raw = current.storage().getRaw();
        return true;
    }
}
