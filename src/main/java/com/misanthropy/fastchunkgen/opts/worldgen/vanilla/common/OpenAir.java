package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Aquifer;

public record OpenAir(Aquifer.FluidPicker fluids) implements CellBounds.HighAir {

    @Override
    public boolean fcg$allHighAir(int minX, int minY, int minZ, int sizeXZ, int sizeY) {
        for (int y = minY; y < minY + sizeY; y++) {
            for (int x = minX; x < minX + sizeXZ; x++) {
                for (int z = minZ; z < minZ + sizeXZ; z++) {
                    if (this.fluids.computeFluid(x, y, z).at(y) != Blocks.AIR.defaultBlockState()) return false;
                }
            }
        }
        return true;
    }

    @Override
    public void fcg$skippedCell(boolean solid, int lastX, int lastY, int lastZ) {
    }
}
