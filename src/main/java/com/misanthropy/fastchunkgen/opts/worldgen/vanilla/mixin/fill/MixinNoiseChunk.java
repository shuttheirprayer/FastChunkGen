package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.fill;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.CellBounds;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.CellSorter;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.NoiseMemory;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.OpenAir;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.ShortcutVerify;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.material.MaterialRuleList;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(NoiseChunk.class)
public abstract class MixinNoiseChunk implements CellBounds.Cells {

    @Unique private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    @Shadow @Final private List<NoiseChunk.NoiseInterpolator> interpolators;
    @Shadow @Final private List<?> cellCaches;
    @Shadow @Final private Aquifer aquifer;
    @Shadow @Final private NoiseChunk.BlockStateFiller blockStateRule;
    @Shadow @Final private Blender blender;
    @Shadow @Final private int cellWidth;
    @Shadow @Final private int cellHeight;
    @Shadow @Final private int cellNoiseMinY;
    @Shadow @Final private int firstCellZ;
    @Shadow private boolean fillingCell;
    @Shadow private int cellStartBlockX;
    @Shadow private int cellStartBlockY;
    @Shadow private int cellStartBlockZ;
    @Shadow private int inCellX;
    @Shadow private int inCellY;
    @Shadow private int inCellZ;
    @Shadow private long interpolationCounter;
    @Shadow private long arrayInterpolationCounter;

    @Shadow protected abstract BlockState getInterpolatedState();

    @Unique private NoiseMemory fcg$memory;
    @Unique private CellBounds.HighAir fcg$openAir;
    @Unique private NoiseChunk.BlockStateFiller fcg$aquiferFiller;
    @Unique private NoiseChunk.BlockStateFiller fcg$veinFiller;
    @Unique private DensityFunction fcg$veinToggle;
    @Unique private DensityFunction fcg$finalDensity;
    @Unique private boolean fcg$sorterMade;
    @Unique private CellSorter fcg$sorter;
    @Unique private boolean fcg$filling;
    @Unique private boolean fcg$cellsFilled;
    @Unique private int fcg$probedCell;
    @Unique private boolean fcg$solidAllowed;
    @Unique private int fcg$cellMode;
    @Unique private int fcg$verifyMode;
    @Unique private int fcg$cellChecks = ShortcutVerify.start();
    @Unique private double fcg$fractionX, fcg$fractionY, fcg$fractionZ;

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/google/common/collect/ImmutableList$Builder;add(Ljava/lang/Object;)Lcom/google/common/collect/ImmutableList$Builder;", ordinal = 0, remap = false))
    private Object fcg$captureAquiferFiller(Object filler) {
        this.fcg$aquiferFiller = (NoiseChunk.BlockStateFiller) filler;
        return filler;
    }

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/OreVeinifier;create(Lnet/minecraft/world/level/levelgen/DensityFunction;Lnet/minecraft/world/level/levelgen/DensityFunction;Lnet/minecraft/world/level/levelgen/DensityFunction;Lnet/minecraft/world/level/levelgen/PositionalRandomFactory;)Lnet/minecraft/world/level/levelgen/NoiseChunk$BlockStateFiller;"), index = 0, require = 0)
    private DensityFunction fcg$captureVeinToggle(DensityFunction veinToggle) {
        this.fcg$veinToggle = veinToggle;
        return veinToggle;
    }

    @ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/OreVeinifier;create(Lnet/minecraft/world/level/levelgen/DensityFunction;Lnet/minecraft/world/level/levelgen/DensityFunction;Lnet/minecraft/world/level/levelgen/DensityFunction;Lnet/minecraft/world/level/levelgen/PositionalRandomFactory;)Lnet/minecraft/world/level/levelgen/NoiseChunk$BlockStateFiller;"), require = 0)
    private NoiseChunk.BlockStateFiller fcg$captureVeinFiller(NoiseChunk.BlockStateFiller filler) {
        this.fcg$veinFiller = filler;
        return filler;
    }

    @ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/DensityFunction;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/DensityFunction;"))
    private DensityFunction fcg$captureFinalDensity(DensityFunction finalDensity, @Local(argsOnly = true) RandomState random) {
        this.fcg$finalDensity = finalDensity;
        this.fcg$memory = NoiseMemory.of(random);
        return finalDensity;
    }

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/Aquifer;createDisabled(Lnet/minecraft/world/level/levelgen/Aquifer$FluidPicker;)Lnet/minecraft/world/level/levelgen/Aquifer;"), require = 0)
    private Aquifer.FluidPicker fcg$captureOpenAir(Aquifer.FluidPicker fluids) {
        this.fcg$openAir = new OpenAir(fluids);
        return fluids;
    }

    @Override
    public void fcg$beginCellSorting(boolean solidAllowed) {
        this.fcg$filling = true;
        this.fcg$solidAllowed = solidAllowed;
    }

    @Unique
    private CellSorter fcg$sorter() {
        if (!this.fcg$sorterMade) {
            this.fcg$sorterMade = true;
            final CellBounds.HighAir highAir = this.fcg$highAir();
            if (highAir != null && this.fcg$finalDensity instanceof ICacheAllInCell density && this.blockStateRule instanceof MaterialRuleList rules) {
                final List<NoiseChunk.BlockStateFiller> list = rules.materialRuleList();
                final boolean veins = list.size() == 2 && list.get(1) == this.fcg$veinFiller;
                if (!list.isEmpty() && list.get(0) == this.fcg$aquiferFiller && (veins || list.size() == 1)) {
                    this.fcg$sorter = new CellSorter(density, highAir, veins, this.fcg$veinToggle instanceof NoiseChunk.NoiseInterpolator ? (INoiseInterpolator) this.fcg$veinToggle : null,
                            this.cellWidth, this.cellHeight, this.blender == Blender.empty());
                }
            }
        }
        return this.fcg$sorter;
    }

    @Unique
    private CellBounds.HighAir fcg$highAir() {
        if (this.aquifer instanceof CellBounds.HighAir highAir) return highAir;
        return this.aquifer.getClass().getName().startsWith(Aquifer.class.getName() + "$") ? this.fcg$openAir : null;
    }

    @Override
    public int fcg$cellMode() {
        return this.fcg$cellMode;
    }

    @Override
    public boolean fcg$filling() {
        return this.fcg$filling;
    }

    @Override
    public boolean fcg$cellsFilled() {
        return this.fcg$cellsFilled;
    }

    @Override
    public int fcg$cellWidth() {
        return this.cellWidth;
    }

    @Override
    public int fcg$cellHeight() {
        return this.cellHeight;
    }

    @Override
    public BlockState fcg$interpolatedState() {
        return this.getInterpolatedState();
    }

    @Override
    public double fcg$computeUnfilled(DensityFunction filler) {
        final boolean filling = this.fillingCell;
        this.fillingCell = true;
        final double density = filler.compute((NoiseChunk) (Object) this);
        this.fillingCell = filling;
        return density;
    }

    @Override
    public double fcg$lerp(double c000, double c010, double c100, double c110, double c001, double c011, double c101, double c111) {
        final double x = this.fcg$fractionX, y = this.fcg$fractionY;
        return Mth.lerp(this.fcg$fractionZ,
                Mth.lerp(x, Mth.lerp(y, c000, c010), Mth.lerp(y, c100, c110)),
                Mth.lerp(x, Mth.lerp(y, c001, c011), Mth.lerp(y, c101, c111)));
    }

    @Inject(method = "getInterpolatedState", at = @At("HEAD"), cancellable = true)
    private void fcg$probeBoundedCell(CallbackInfoReturnable<BlockState> cir) {
        if (this.fcg$probedCell != CellBounds.NORMAL) cir.setReturnValue(this.fcg$probedState());
    }

    @Unique
    private BlockState fcg$probedState() {
        final BlockState state = this.fcg$probedCell == CellBounds.AIR ? AIR : null;
        if (!ShortcutVerify.due(++this.fcg$cellChecks)) return state;
        final BlockState actual = this.blockStateRule.calculate((NoiseChunk) (Object) this);
        ShortcutVerify.PROBED_CELLS.check(state, actual, this.fcg$cell());
        return actual;
    }

    @Unique
    private String fcg$cell() {
        return this.cellStartBlockX + "," + this.cellStartBlockY + "," + this.cellStartBlockZ;
    }

    @Inject(method = "stopInterpolation", at = @At("HEAD"))
    private void fcg$endCellSorting(CallbackInfo ci) {
        this.fcg$filling = false;
        this.fcg$cellMode = CellBounds.NORMAL;
    }

    @Inject(method = "selectCellYZ", at = @At("HEAD"), cancellable = true)
    private void fcg$skipBoundedCell(int cellY, int cellZ, CallbackInfo ci) {
        final int minY = (cellY + this.cellNoiseMinY) * this.cellHeight;
        final int minZ = (this.firstCellZ + cellZ) * this.cellWidth;
        final CellSorter sorter = this.fcg$sorter();
        final int mode = sorter == null ? CellBounds.NORMAL : sorter.bounded(cellY, cellZ, this.cellStartBlockX, minY, minZ, this.fcg$solidAllowed || !this.fcg$filling);
        this.fcg$cellMode = CellBounds.NORMAL;
        this.fcg$probedCell = CellBounds.NORMAL;
        this.fcg$cellsFilled = true;
        if (this.fcg$filling) {
            if (mode == CellBounds.NORMAL) return;
            if (ShortcutVerify.due(++this.fcg$cellChecks)) {
                this.fcg$verifyMode = mode;
                return;
            }
            this.fcg$cellMode = mode;
        } else {
            if (mode == CellBounds.NORMAL && this.fcg$memory.cellsCacheOnce(this.cellCaches)) return;
            this.fcg$probedCell = mode;
            this.fcg$cellsFilled = false;
            final List<NoiseChunk.NoiseInterpolator> list = this.interpolators;
            for (int i = 0, n = list.size(); i < n; i++) ((INoiseInterpolator) list.get(i)).fcg$selectCellYZ(cellY, cellZ);
        }
        this.cellStartBlockY = minY;
        this.cellStartBlockZ = minZ;
        this.arrayInterpolationCounter += 2;
        if (this.fcg$filling) this.fcg$skipCellSteps();
        ci.cancel();
    }

    // CacheOnce keys on these counters, so a skipped cell advances them like vanilla's selectCellYZ and per-block updateForZ would
    @Unique
    private void fcg$skipCellSteps() {
        this.interpolationCounter += (long) this.cellWidth * this.cellWidth * this.cellHeight;
        this.fcg$sorter.skipped(this.fcg$cellMode, this.cellStartBlockX, this.cellStartBlockY, this.cellStartBlockZ);
    }

    @Inject(method = "selectCellYZ", at = @At("RETURN"))
    private void fcg$sortFilledCell(int cellY, int cellZ, CallbackInfo ci) {
        if (!this.fcg$filling || this.fcg$sorter == null) return;
        if (this.fcg$verifyMode != CellBounds.NORMAL) {
            ShortcutVerify.SKIPPED_CELLS.check(this.fcg$sorter.agrees(this.fcg$verifyMode), this.fcg$cell());
            this.fcg$verifyMode = CellBounds.NORMAL;
        }
        this.fcg$cellMode = this.fcg$sorter.filled(cellY, cellZ, this.cellStartBlockX, this.cellStartBlockY, this.cellStartBlockZ, this.fcg$solidAllowed);
        if (this.fcg$cellMode != CellBounds.NORMAL) this.fcg$skipCellSteps();
    }

    /**
     * @author Misanthropy
     * @reason interpolators lerp when they are read
     */
    @Overwrite
    public void updateForY(int blockY, double y) {
        this.inCellY = blockY - this.cellStartBlockY;
        this.fcg$fractionY = y;
    }

    /**
     * @author Misanthropy
     * @reason interpolators lerp when they are read
     */
    @Overwrite
    public void updateForX(int blockX, double x) {
        this.inCellX = blockX - this.cellStartBlockX;
        this.fcg$fractionX = x;
    }

    /**
     * @author Misanthropy
     * @reason interpolators lerp when they are read
     */
    @Overwrite
    public void updateForZ(int blockZ, double z) {
        this.inCellZ = blockZ - this.cellStartBlockZ;
        ++this.interpolationCounter;
        this.fcg$fractionZ = z;
    }

}
