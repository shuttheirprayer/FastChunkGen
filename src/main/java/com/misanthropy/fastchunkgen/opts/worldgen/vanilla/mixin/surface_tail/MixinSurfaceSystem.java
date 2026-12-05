package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface_tail;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.ShortcutVerify;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.SurfaceTail;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.SurfaceWrites;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface.IBiomeManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.BiomeManager;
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
import net.minecraft.world.level.levelgen.SurfaceSystem;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(SurfaceSystem.class)
public abstract class MixinSurfaceSystem {

    @Unique private static final int FULL = 0;
    @Unique private static final int TAIL = 1;

    @Shadow @Final private BlockState defaultBlock;

    @Shadow
    private native boolean isStone(BlockState state);

    @Unique private volatile SurfaceTail.Plans fcg$tailPlans;

    @ModifyExpressionValue(method = "buildSurface", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getMinBuildHeight()I"))
    private int fcg$surfaceTail(int bottom,
                                @Local(argsOnly = true) SurfaceRules.RuleSource source,
                                @Local(argsOnly = true) WorldGenerationContext generation,
                                @Local(argsOnly = true) ChunkAccess chunk,
                                @Local(argsOnly = true) BiomeManager biomeManager,
                                @Local BlockColumn column,
                                @Local SurfaceRules.Context context,
                                @Local SurfaceRules.SurfaceRule rule,
                                @Share("fcg$tailMode") LocalIntRef modeRef,
                                @Share("fcg$tailCut") LocalIntRef cutRef,
                                @Share("fcg$tailBelow") LocalIntRef belowRef,
                                @Share("fcg$tailPlan") LocalRef<SurfaceTail.Plan> planRef,
                                @Share("fcg$tailCanary") LocalRef<SurfaceTail.Canary> canaryRef,
                                @Share("fcg$tailCovered") LocalRef<int[]> coveredRef,
                                @Share("fcg$tailDeferred") LocalRef<long[]> deferredRef) {
        this.fcg$checkCanary(chunk, canaryRef);
        modeRef.set(FULL);
        if (SurfaceTail.VERIFY.broken() || chunk.getHeightAccessorForGeneration() != chunk) return bottom;
        SurfaceTail.Plan plan = planRef.get();
        if (plan == null) {
            final SurfaceTail.Plans known = this.fcg$tailPlans;
            final SurfaceTail.Plans plans = SurfaceTail.plansFor(source, generation, this.defaultBlock, bottom, chunk.getMaxBuildHeight(), known);
            if (plans != known) this.fcg$tailPlans = plans;
            plan = plans.plan(SurfaceTail.nearbyBiomes(((IBiomeManager) biomeManager).fcg$getNoiseBiomeSource(), chunk), generation);
            planRef.set(plan);
        }
        if (!plan.useful()) return bottom;
        final ISurfaceTailContext access = (ISurfaceTailContext) (Object) context;
        final int cut = Math.min(access.fcg$tailMinSurfaceLevel() - 1, plan.top);
        if (cut < bottom) return bottom;
        final int covers = Math.min((cut - bottom + 1) >> 4, plan.swapSections());
        int[] covered = coveredRef.get();
        if (covered == null && plan.swapSections() > 0) {
            covered = new int[plan.swapSections()];
            coveredRef.set(covered);
            deferredRef.set(new long[plan.swapSections() * 4]);
        }
        for (int section = 0; section < covers; section++) {
            if (plan.swap(section) != null) covered[section]++;
        }
        if (SurfaceTail.canaryColumn()) {
            final BlockState[] expected = new BlockState[cut - bottom + 1];
            for (int y = cut; y >= bottom; y--) {
                final byte kind = plan.kind(y);
                if (kind == SurfaceTail.POSITIONAL) continue;
                final BlockState state = column.getBlock(y);
                expected[y - bottom] = kind == SurfaceTail.STATE && state == this.defaultBlock ? plan.state(y) : state;
            }
            canaryRef.set(new SurfaceTail.Canary(access.fcg$blockX(), access.fcg$blockZ(), bottom, expected));
            return bottom;
        }
        final int x = access.fcg$blockX();
        final int z = access.fcg$blockZ();
        final long[] deferred = deferredRef.get();
        final int columnIndex = (x & 15) | (z & 15) << 4;
        for (int y = cut; y >= bottom; y--) {
            final int section = (y - bottom) >> 4;
            if (section < covers && plan.swap(section) != null) {
                deferred[section * 4 + (columnIndex >> 6)] |= 1L << (columnIndex & 63);
                y = bottom + (section << 4);
                continue;
            }
            final byte kind = plan.kind(y);
            if (kind == SurfaceTail.NONE) continue;
            if (column.getBlock(y) != this.defaultBlock) continue;
            final BlockState result;
            if (kind == SurfaceTail.STATE) {
                result = plan.state(y);
            } else {
                access.fcg$updateY(1, 1, Integer.MIN_VALUE, x, y, z);
                result = rule.tryApply(x, y, z);
            }
            if (result != null) column.setBlock(y, result);
        }
        modeRef.set(TAIL);
        cutRef.set(cut);
        belowRef.set(Integer.MIN_VALUE);
        return cut + 1;
    }

    @ModifyArg(method = "buildSurface", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/SurfaceRules$Context;updateY(IIIIII)V"), index = 1)
    private int fcg$tailStoneDepthBelow(int stoneDepthAbove, int stoneDepthBelow, int waterHeight, int x, int y, int z,
                                        @Local BlockColumn column,
                                        @Share("fcg$tailMode") LocalIntRef modeRef,
                                        @Share("fcg$tailCut") LocalIntRef cutRef,
                                        @Share("fcg$tailBelow") LocalIntRef belowRef) {
        if (modeRef.get() != TAIL || stoneDepthBelow != y - DimensionType.WAY_BELOW_MIN_Y + 1) return stoneDepthBelow;
        int below = belowRef.get();
        if (below == Integer.MIN_VALUE) {
            below = cutRef.get() - 1;
            while (this.isStone(column.getBlock(below))) below--;
            belowRef.set(below);
        }
        return y - below;
    }

    @Unique
    private void fcg$checkCanary(ChunkAccess chunk, LocalRef<SurfaceTail.Canary> canaryRef) {
        final SurfaceTail.Canary canary = canaryRef.get();
        if (canary == null) return;
        canaryRef.set(null);
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        final BlockState[] expected = canary.expected();
        for (int i = 0; i < expected.length; i++) {
            if (expected[i] == null) continue;
            final BlockState actual = chunk.getBlockState(pos.set(canary.x(), canary.bottom() + i, canary.z()));
            final boolean same = actual == expected[i];
            if (ShortcutVerify.ENABLED) SurfaceTail.VERIFY.record(same, pos.immutable() + ": " + expected[i] + " vs " + actual);
            if (!same) {
                SurfaceTail.VERIFY.broke(pos.immutable() + " expected " + expected[i] + " but the full rules gave " + actual);
                return;
            }
        }
    }

    @Inject(method = "buildSurface", at = @At("TAIL"))
    private void fcg$finishTail(CallbackInfo ci, @Local(argsOnly = true) ChunkAccess chunk,
                                @Share("fcg$tailCanary") LocalRef<SurfaceTail.Canary> canaryRef,
                                @Share("fcg$tailPlan") LocalRef<SurfaceTail.Plan> planRef,
                                @Share("fcg$tailCovered") LocalRef<int[]> coveredRef,
                                @Share("fcg$tailDeferred") LocalRef<long[]> deferredRef) {
        this.fcg$checkCanary(chunk, canaryRef);
        final int[] covered = coveredRef.get();
        if (covered == null) return;
        final SurfaceTail.Plan plan = planRef.get();
        final long[] deferred = deferredRef.get();
        final int bottom = chunk.getMinBuildHeight();
        final int minX = chunk.getPos().getMinBlockX();
        final int minZ = chunk.getPos().getMinBlockZ();
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int section = 0; section < covered.length; section++) {
            final BlockState swap = plan.swap(section);
            if (swap == null) continue;
            if (covered[section] == 256 && !SurfaceTail.VERIFY.broken() && this.fcg$swapPalette(chunk.getSection(section), swap)) continue;
            for (int columnIndex = 0; columnIndex < 256; columnIndex++) {
                if ((deferred[section * 4 + (columnIndex >> 6)] & 1L << (columnIndex & 63)) == 0) continue;
                pos.setX(minX + (columnIndex & 15)).setZ(minZ + (columnIndex >> 4));
                for (int y = bottom + (section << 4) + 15; y >= bottom + (section << 4); y--) {
                    if (SurfaceWrites.get(chunk, pos.setY(y)) == this.defaultBlock) SurfaceWrites.set(chunk, pos, swap, false);
                }
            }
        }
    }

    @Unique
    private boolean fcg$swapPalette(LevelChunkSection section, BlockState swap) {
        final PalettedContainer<BlockState> states = section.getStates();
        if (states.getClass() != PalettedContainer.class) return false;
        states.acquire();
        try {
            final Palette<BlockState> palette = states.data.palette();
            if (palette instanceof SingleValuePalette<BlockState>) {
                final PalettedContainer.Data<BlockState> data = states.data;
                if (palette.valueFor(0) == this.defaultBlock) {
                    states.data = new PalettedContainer.Data<>(data.configuration(), data.storage(), SingleValuePalette.create(0, Block.BLOCK_STATE_REGISTRY, states, List.of(swap)));
                }
                return true;
            }
            if (palette instanceof LinearPalette<BlockState>) {
                final ILinearPalette linear = (ILinearPalette) palette;
                final Object[] values = linear.fcg$values();
                final int size = linear.fcg$size();
                int stone = -1;
                for (int i = 0; i < size; i++) {
                    if (values[i] == swap) return false;
                    if (values[i] == this.defaultBlock) stone = i;
                }
                if (stone >= 0) values[stone] = swap;
                return true;
            }
            return false;
        } finally {
            states.release();
        }
    }
}
