package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.fill.ICacheAllInCell;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.fill.INoiseInterpolator;

public final class CellSorter {

    private static final int COPPER_MIN_Y = 0, COPPER_MAX_Y = 50, IRON_MIN_Y = -60, IRON_MAX_Y = -8;
    private static final double VEIN_THRESHOLD = 0.399999D;

    private final ICacheAllInCell density;
    private final CellBounds.HighAir aquifer;
    private final CellBounds.Node bounds;
    private final boolean veins;
    private final INoiseInterpolator veinCorners;
    private final int cellWidth, cellHeight;

    public CellSorter(ICacheAllInCell density, CellBounds.HighAir aquifer, boolean veins, INoiseInterpolator veinCorners, int cellWidth, int cellHeight, boolean emptyBlender) {
        this.density = density;
        this.aquifer = aquifer;
        this.veins = veins;
        this.veinCorners = veinCorners;
        this.cellWidth = cellWidth;
        this.cellHeight = cellHeight;
        this.bounds = ShortcutVerify.SKIPPED_CELLS.broken() || ShortcutVerify.PROBED_CELLS.broken() ? null
                : CellBounds.compile(density.fcg$noiseFiller(), cellWidth, cellHeight, emptyBlender);
    }

    public int bounded(int cellY, int cellZ, int minX, int minY, int minZ, boolean solidAllowed) {
        final CellBounds.Node bounds = this.bounds;
        if (bounds == null) return CellBounds.NORMAL;
        bounds.eval(cellY, cellZ, minX, minY, minZ);
        if (bounds.hi < -CellBounds.MARGIN) return this.air(minX, minY, minZ);
        return bounds.lo > CellBounds.MARGIN ? this.solid(cellY, cellZ, minY, solidAllowed) : CellBounds.NORMAL;
    }

    public int filled(int cellY, int cellZ, int minX, int minY, int minZ, boolean solidAllowed) {
        final double[] densities = this.density.fcg$values();
        final boolean solid = densities[0] > 0.0D;
        for (double density : densities) {
            if (density > 0.0D != solid) return CellBounds.NORMAL;
        }
        return solid ? this.solid(cellY, cellZ, minY, solidAllowed) : this.air(minX, minY, minZ);
    }

    public boolean agrees(int mode) {
        for (double density : this.density.fcg$values()) {
            if (density > 0.0D != (mode == CellBounds.SOLID)) return false;
        }
        return true;
    }

    public void skipped(int mode, int minX, int minY, int minZ) {
        this.aquifer.fcg$skippedCell(mode == CellBounds.SOLID, minX + this.cellWidth - 1, minY, minZ + this.cellWidth - 1);
    }

    private int air(int minX, int minY, int minZ) {
        return this.aquifer.fcg$allHighAir(minX, minY, minZ, this.cellWidth, this.cellHeight) ? CellBounds.AIR : CellBounds.NORMAL;
    }

    private int solid(int cellY, int cellZ, int minY, boolean allowed) {
        return allowed && this.veinsAbsent(cellY, cellZ, minY) ? CellBounds.SOLID : CellBounds.NORMAL;
    }

    private boolean veinsAbsent(int cellY, int cellZ, int minY) {
        if (!this.veins) return true;
        final int maxY = minY + this.cellHeight - 1;
        final boolean inCopper = maxY >= COPPER_MIN_Y && minY <= COPPER_MAX_Y;
        final boolean inIron = maxY >= IRON_MIN_Y && minY <= IRON_MAX_Y;
        if (!inCopper && !inIron) return true;
        if (this.veinCorners == null) return false;
        final double[][] slice0 = this.veinCorners.fcg$slice0();
        final double[][] slice1 = this.veinCorners.fcg$slice1();
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (int dz = 0; dz <= 1; dz++) {
            for (int dy = 0; dy <= 1; dy++) {
                final double a = slice0[cellZ + dz][cellY + dy];
                final double b = slice1[cellZ + dz][cellY + dy];
                if (Double.isNaN(a) || Double.isNaN(b)) return false;
                min = Math.min(min, Math.min(a, b));
                max = Math.max(max, Math.max(a, b));
            }
        }
        if (Math.max(Math.abs(min), Math.abs(max)) < VEIN_THRESHOLD) return true;
        if (min > 1.0E-6D) return !inCopper;
        if (max < -1.0E-6D) return !inIron;
        return false;
    }
}
