package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.post_processing;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.Config;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.NeighbourShapes;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.ShortcutVerify;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.StillFluid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Arrays;

@Mixin(LevelChunk.class)
public abstract class MixinLevelChunk {

    @WrapOperation(method = "postProcessGeneration", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;tick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V"))
    private void fcg$skipStillFluidTick(FluidState fluid, Level level, BlockPos pos, Operation<Void> original, @Share("fcg$fluidMayChange") LocalBooleanRef fluidMayChange) {
        fluidMayChange.set(!fluid.isSource());
        if (!Config.skipNoOpPostProcessing || ShortcutVerify.FLUID.broken() || !StillFluid.tickIsNoOp(fluid, level, pos)) {
            original.call(fluid, level, pos);
        } else if (ShortcutVerify.due()) {
            final BlockState[] before = fcg$around(level, pos);
            original.call(fluid, level, pos);
            ShortcutVerify.FLUID.check(Arrays.equals(before, fcg$around(level, pos)), pos);
        }
    }

    @Unique
    private static BlockState[] fcg$around(Level level, BlockPos pos) {
        final Direction[] directions = Direction.values();
        final BlockState[] states = new BlockState[directions.length + 1];
        for (int i = 0; i < directions.length; i++) states[i] = level.getBlockState(pos.relative(directions[i]));
        states[directions.length] = level.getBlockState(pos);
        return states;
    }

    @WrapOperation(method = "postProcessGeneration", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/Block;updateFromNeighbourShapes(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState fcg$skipStaticShapes(BlockState state, LevelAccessor level, BlockPos pos, Operation<BlockState> original,
                                            @Share("fcg$fluidMayChange") LocalBooleanRef fluidMayChange, @Share("fcg$unchanged") LocalBooleanRef unchanged) {
        final boolean fixedShape = NeighbourShapes.isStatic(state);
        BlockState result = state;
        if (!Config.skipNoOpPostProcessing || ShortcutVerify.SHAPES.broken() || !fixedShape) {
            result = original.call(state, level, pos);
        } else if (ShortcutVerify.due()) {
            result = original.call(state, level, pos);
            ShortcutVerify.SHAPES.check(state, result, pos);
        }
        unchanged.set(Config.skipRedundantPostProcessSetBlock && fixedShape && result == state && !fluidMayChange.get());
        fluidMayChange.set(false);
        return result;
    }

    @WrapOperation(method = "postProcessGeneration", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean fcg$skipUnchangedSetBlock(Level level, BlockPos pos, BlockState state, int flags, Operation<Boolean> original, @Share("fcg$unchanged") LocalBooleanRef unchanged) {
        if (!unchanged.get() || ShortcutVerify.SET_BLOCK.broken()) return original.call(level, pos, state, flags);
        if (!ShortcutVerify.due()) return false;
        final BlockState before = level.getBlockState(pos);
        final boolean changed = original.call(level, pos, state, flags);
        ShortcutVerify.SET_BLOCK.check(!changed && before == state && level.getBlockState(pos) == state, pos);
        return changed;
    }
}
