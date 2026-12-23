package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.aquifer;

import com.misanthropy.fastchunkgen.opts.worldgen.general.common.random_instances.RandomUtils;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.CellBounds;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.OverworldBiomeBuilder;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Arrays;

@Mixin(Aquifer.NoiseBasedAquifer.class)
public class MixinAquiferSamplerImpl implements CellBounds.HighAir {

    @Shadow
    @Final
    private int minGridX;

    @Shadow
    @Final
    private int minGridY;

    @Shadow
    @Final
    private int minGridZ;

    @Shadow
    @Final
    private int gridSizeZ;

    @Shadow @Final private int gridSizeX;

    @Shadow @Final private long[] aquiferLocationCache;

    @Shadow @Final private PositionalRandomFactory positionalRandomFactory;

    @Shadow
    @Final
    private DensityFunction barrierNoise;

    @Shadow @Final private DensityFunction fluidLevelFloodednessNoise;
    @Shadow @Final private DensityFunction erosion;
    @Shadow @Final private DensityFunction depth;

    @Shadow
    @Final
    private static double FLOWING_UPDATE_SIMULARITY;

    @Shadow
    private boolean shouldScheduleFluidUpdate;

    @Shadow
    @Final
    private Aquifer.FluidPicker globalFluidPicker;

    @Unique
    private RandomSource randomInstance;

    @Unique
    private int[] fcg$maxFluidLevels;

    @Unique
    private final int[] fcg$centers = new int[36];
    @Unique
    private final long[] fcg$positions = new long[12];
    @Unique
    private int fcg$window = -1;
    @Unique
    private double fcg$barrier;
    @Unique
    private boolean fcg$airUpdatePending;
    @Unique
    private int fcg$airX, fcg$airY, fcg$airZ;

    @Unique
    private int[] fcg$centersFor(int l, int m, int n) {
        int index = ((m - this.minGridY) * this.gridSizeZ + n - this.minGridZ) * this.gridSizeX + l - this.minGridX;
        int[] centers = this.fcg$centers;
        if (this.fcg$window != index) {
            int i = 0;
            for (int u = 0; u <= 1; ++u) {
                for (int v = -1; v <= 1; ++v) {
                    for (int w = 0; w <= 1; ++w) {
                        long pos = this.fcg$location(l + u, m + v, n + w);
                        this.fcg$positions[i] = pos;
                        centers[i * 3] = BlockPos.getX(pos);
                        centers[i * 3 + 1] = BlockPos.getY(pos);
                        centers[i * 3 + 2] = BlockPos.getZ(pos);
                        ++i;
                    }
                }
            }
            this.fcg$window = index;
        }
        return centers;
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void onInit(CallbackInfo info) {
        this.randomInstance = RandomUtils.reusableFor(this.positionalRandomFactory);
        this.fcg$maxFluidLevels = new int[this.aquiferLocationCache.length];
        Arrays.fill(this.fcg$maxFluidLevels, Integer.MIN_VALUE);
    }

    /**
     * @author ishland
     * @reason optimize
     */
    @Overwrite
    @Nullable
    public BlockState computeSubstance(DensityFunction.FunctionContext context, double density) {
        this.fcg$airUpdatePending = false;
        this.shouldScheduleFluidUpdate = false;
        if (density > 0.0D) return null;
        final int x = context.blockX();
        final int y = context.blockY();
        final int z = context.blockZ();
        final Aquifer.FluidStatus global = this.globalFluidPicker.computeFluid(x, y, z);
        if (global.at(y).is(Blocks.LAVA)) return Blocks.LAVA.defaultBlockState();
        final int l = Math.floorDiv(x - 5, 16);
        final int m = Math.floorDiv(y + 1, 12);
        final int n = Math.floorDiv(z - 5, 16);
        if (y - 5 >= global.fluidLevel && y - 5 >= this.fcg$maxFluidLevel(l, m, n)) {
            this.fcg$airAt(x, y, z);
            return Blocks.AIR.defaultBlockState();
        }
        int o = Integer.MAX_VALUE;
        int p = Integer.MAX_VALUE;
        int q = Integer.MAX_VALUE;
        final int[] centers = this.fcg$centersFor(l, m, n);
        for (int i = 0; i < 12; ++i) {
            final int dx = centers[i * 3] - x;
            final int dy = centers[i * 3 + 1] - y;
            final int dz = centers[i * 3 + 2] - z;
            final int candidate = ((dx * dx + dy * dy + dz * dz) << 4) | (11 - i);
            final int next = Math.max(o, candidate);
            o = Math.min(o, candidate);
            q = Math.min(q, Math.max(p, next));
            p = Math.min(p, next);
        }
        final long firstPos = this.fcg$positions[11 - (o & 15)];
        final long secondPos = this.fcg$positions[11 - (p & 15)];
        final long thirdPos = this.fcg$positions[11 - (q & 15)];
        o >>>= 4;
        p >>>= 4;
        q >>>= 4;
        final Aquifer.FluidStatus first = this.getAquiferStatus(firstPos);
        final BlockState state = first.at(y);
        final double toSecond = fcg$similarity(o, p);
        if (toSecond <= 0.0D) {
            this.shouldScheduleFluidUpdate = toSecond >= FLOWING_UPDATE_SIMULARITY;
            return state;
        }
        if (state.is(Blocks.WATER) && this.globalFluidPicker.computeFluid(x, y - 1, z).at(y - 1).is(Blocks.LAVA)) {
            this.shouldScheduleFluidUpdate = true;
            return state;
        }
        this.fcg$barrier = Double.NaN;
        final Aquifer.FluidStatus second = this.getAquiferStatus(secondPos);
        if (density + toSecond * this.fcg$pressure(context, y, first, second) > 0.0D) return null;
        final Aquifer.FluidStatus third = this.getAquiferStatus(thirdPos);
        final double toThird = fcg$similarity(o, q);
        if (toThird > 0.0D && density + toSecond * toThird * this.fcg$pressure(context, y, first, third) > 0.0D) return null;
        final double secondToThird = fcg$similarity(p, q);
        if (secondToThird > 0.0D && density + toSecond * secondToThird * this.fcg$pressure(context, y, second, third) > 0.0D) return null;
        this.shouldScheduleFluidUpdate = true;
        return state;
    }

    @Unique
    private static double fcg$similarity(int near, int far) {
        return 1.0D - Math.abs(far - near) / 25.0D;
    }

    @Unique
    private double fcg$pressure(DensityFunction.FunctionContext context, int y, Aquifer.FluidStatus first, Aquifer.FluidStatus second) {
        final BlockState firstState = first.at(y);
        final BlockState secondState = second.at(y);
        if (firstState.is(Blocks.LAVA) && secondState.is(Blocks.WATER) || firstState.is(Blocks.WATER) && secondState.is(Blocks.LAVA)) return 2.0D;
        final int difference = Math.abs(first.fluidLevel - second.fluidLevel);
        if (difference == 0) return 0.0D;
        final double above = y + 0.5D - 0.5D * (first.fluidLevel + second.fluidLevel);
        final double inside = difference / 2.0D - Math.abs(above);
        final double pressure;
        if (above > 0.0D) pressure = inside > 0.0D ? inside / 1.5D : inside / 2.5D;
        else pressure = 3.0D + inside > 0.0D ? (3.0D + inside) / 3.0D : (3.0D + inside) / 10.0D;
        if (pressure < -2.0D || pressure > 2.0D) return 2.0D * pressure;
        if (Double.isNaN(this.fcg$barrier)) this.fcg$barrier = this.barrierNoise.compute(context);
        return 2.0D * (this.fcg$barrier + pressure);
    }

    @Unique
    private void fcg$airAt(int x, int y, int z) {
        this.fcg$airUpdatePending = true;
        this.fcg$airX = x;
        this.fcg$airY = y;
        this.fcg$airZ = z;
    }

    @Inject(method = "shouldScheduleFluidUpdate", at = @At("HEAD"))
    private void fcg$findAirUpdate(CallbackInfoReturnable<Boolean> cir) {
        if (!this.fcg$airUpdatePending) return;
        this.fcg$airUpdatePending = false;
        this.shouldScheduleFluidUpdate = this.fcg$highAirFluidUpdate(this.fcg$airX, this.fcg$airY, this.fcg$airZ);
    }

    @Unique
    private long fcg$location(int x, int y, int z) {
        int index = ((y - this.minGridY) * this.gridSizeZ + z - this.minGridZ) * this.gridSizeX + x - this.minGridX;
        long location = this.aquiferLocationCache[index];
        if (location == Long.MAX_VALUE) {
            // C2ME - reuse random instance
            final RandomSource random = RandomUtils.at(this.positionalRandomFactory, this.randomInstance, x, y, z);
            final int i1 = random.nextInt(10);
            final int i2 = random.nextInt(9);
            final int i3 = random.nextInt(10);
            location = BlockPos.asLong(x * 16 + i1, y * 12 + i2, z * 16 + i3);
            this.aquiferLocationCache[index] = location;
        }
        return location;
    }

    @Unique
    private int fcg$maxFluidLevel(int l, int m, int n) {
        int index = ((m - this.minGridY) * this.gridSizeZ + n - this.minGridZ) * this.gridSizeX + l - this.minGridX;
        int max = this.fcg$maxFluidLevels[index];
        if (max == Integer.MIN_VALUE) {
            for (int u = 0; u <= 1; ++u) {
                for (int v = -1; v <= 1; ++v) {
                    for (int w = 0; w <= 1; ++w) {
                        max = Math.max(max, this.getAquiferStatus(this.fcg$location(l + u, m + v, n + w)).fluidLevel);
                    }
                }
            }
            this.fcg$maxFluidLevels[index] = max;
        }
        return max;
    }

    // above every nearby fluid level vanilla reaches its end with AIR (all pressures negative) and sets the flag from the two nearest aquifer centers
    @Unique
    private boolean fcg$highAirFluidUpdate(int blockX, int blockY, int blockZ) {
        int o = Integer.MAX_VALUE;
        int p = Integer.MAX_VALUE;
        int[] centers = this.fcg$centersFor(Math.floorDiv(blockX - 5, 16), Math.floorDiv(blockY + 1, 12), Math.floorDiv(blockZ - 5, 16));
        for (int i = 0; i < 12; ++i) {
            int ad = centers[i * 3] - blockX;
            int ae = centers[i * 3 + 1] - blockY;
            int af = centers[i * 3 + 2] - blockZ;
            int ag = ad * ad + ae * ae + af * af;
            p = Math.min(p, Math.max(o, ag));
            o = Math.min(o, ag);
        }
        return fcg$similarity(o, p) >= FLOWING_UPDATE_SIMULARITY;
    }

    @Override
    public void fcg$skippedCell(boolean solid, int lastX, int lastY, int lastZ) {
        this.fcg$airUpdatePending = false;
        this.shouldScheduleFluidUpdate = false;
        if (!solid) this.fcg$airAt(lastX, lastY, lastZ);
    }

    @Override
    public boolean fcg$allHighAir(int minX, int minY, int minZ, int sizeXZ, int sizeY) {
        for (int y = minY; y < minY + sizeY; y++) {
            for (int x = minX; x < minX + sizeXZ; x++) {
                for (int z = minZ; z < minZ + sizeXZ; z++) {
                    if (y - 5 < this.globalFluidPicker.computeFluid(x, y, z).fluidLevel) return false;
                }
            }
        }
        final int maxL = Math.floorDiv(minX + sizeXZ - 6, 16);
        final int maxN = Math.floorDiv(minZ + sizeXZ - 6, 16);
        for (int y = minY; y < minY + sizeY; ) {
            final int m = Math.floorDiv(y + 1, 12);
            for (int l = Math.floorDiv(minX - 5, 16); l <= maxL; l++) {
                for (int n = Math.floorDiv(minZ - 5, 16); n <= maxN; n++) {
                    if (y - 5 < this.fcg$maxFluidLevel(l, m, n)) return false;
                }
            }
            y = (m + 1) * 12 - 1;
        }
        return true;
    }

    @Shadow
    private Aquifer.FluidStatus getAquiferStatus(long pos) {
        throw new AssertionError();
    }

    // vanilla computeFluid: the C2ME copy skipped the 1.19+ deep dark check and picked lava from the level before min(surface)
    @Shadow
    private Aquifer.FluidStatus computeFluid(int x, int y, int z) {
        throw new AssertionError();
    }

    @Shadow
    private int computeRandomizedFluidSurfaceLevel(int x, int y, int z, int minSurface) {
        throw new AssertionError();
    }

    /**
     * @author Misanthropy
     * @reason floodedness first: vanilla's deep dark branch lands on WAY_BELOW_MIN_Y like a dry cell, so erosion and depth only matter for wet ones
     */
    @Overwrite
    private int computeSurfaceLevel(int x, int y, int z, Aquifer.FluidStatus status, int minSurface, boolean fluidAtSurface) {
        final DensityFunction.SinglePointContext context = new DensityFunction.SinglePointContext(x, y, z);
        final double fill = fluidAtSurface ? Mth.clampedMap((double) (minSurface + 8 - y), 0.0D, 64.0D, 1.0D, 0.0D) : 0.0D;
        final double floodedness = Mth.clamp(this.fluidLevelFloodednessNoise.compute(context), -1.0D, 1.0D);
        final double full = floodedness - Mth.map(fill, 1.0D, 0.0D, -0.3D, 0.8D);
        final double partial = floodedness - Mth.map(fill, 1.0D, 0.0D, -0.8D, 0.4D);
        if (!(full > 0.0D) && !(partial > 0.0D)) return DimensionType.WAY_BELOW_MIN_Y;
        if (OverworldBiomeBuilder.isDeepDarkRegion(this.erosion, this.depth, context)) return DimensionType.WAY_BELOW_MIN_Y;
        return full > 0.0D ? status.fluidLevel : this.computeRandomizedFluidSurfaceLevel(x, y, z, minSurface);
    }

}
