package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LinearPalette;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;

import java.util.IdentityHashMap;
import java.util.Map;

public final class SectionFill {

    private final Map<LevelChunkSection, Target> targets = new IdentityHashMap<>();
    private LevelChunkSection lastSection;
    private Target last;

    public boolean write(LevelChunkSection section, int x, int y, int z, BlockState state) {
        final Target target = section == this.lastSection ? this.last : this.targets.computeIfAbsent(this.lastSection = section, Target::new);
        this.last = target;
        return target.write(x, y, z, state);
    }

    private static final class Target {
        private final LevelChunkSection section;
        private final PalettedContainer<BlockState> container;
        private final BlockState[] states = new BlockState[16];
        private final long[] ids = new long[16];
        private final int[] ticks = new int[16];
        private int known;
        private PalettedContainer.Data<BlockState> data;
        private long[] raw;
        private boolean vanilla;

        Target(LevelChunkSection section) {
            this.section = section;
            this.container = section.getStates();
            this.vanilla = !section.hasOnlyAir() || this.container.getClass() != PalettedContainer.class;
        }

        boolean write(int x, int y, int z, BlockState state) {
            if (this.vanilla) return false;
            if (this.raw == null) {
                if (!this.section.hasOnlyAir()) return this.start();
                return false;
            }
            if (this.container.data != this.data) {
                this.vanilla = true;
                return false;
            }
            final int slot = this.slot(state);
            if (slot < 0) return false;
            final int index = (y << 4 | z) << 4 | x;
            this.raw[index >> 4] |= this.ids[slot] << ((index & 15) << 2);
            this.section.nonEmptyBlockCount++;
            if ((this.ticks[slot] & 1) != 0) this.section.tickingBlockCount++;
            if ((this.ticks[slot] & 2) != 0) this.section.tickingFluidCount++;
            return true;
        }

        private boolean start() {
            final PalettedContainer.Data<BlockState> current = this.container.data;
            final Palette<BlockState> palette = current.palette();
            if (!(palette instanceof LinearPalette) || current.storage().getBits() != 4) {
                this.vanilla = true;
                return false;
            }
            this.data = current;
            this.raw = current.storage().getRaw();
            return false;
        }

        private int slot(BlockState state) {
            for (int i = 0; i < this.known; i++) {
                if (this.states[i] == state) return i;
            }
            if (state.isAir()) return -1;
            final int id = this.data.palette().idFor(state);
            if (this.container.data != this.data || this.known == this.states.length) {
                this.vanilla = true;
                return -1;
            }
            this.states[this.known] = state;
            this.ids[this.known] = id;
            this.ticks[this.known] = (state.isRandomlyTicking() ? 1 : 0) | (state.getFluidState().isEmpty() ? 0 : 2);
            return this.known++;
        }
    }
}
