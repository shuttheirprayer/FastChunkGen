package com.misanthropy.fastchunkgen.opts.allocs.mixin.object_pooling_caching;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.misanthropy.fastchunkgen.opts.allocs.common.FloatingVein;
import com.misanthropy.fastchunkgen.opts.allocs.common.OreVein;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = OreFeature.class, priority = 900)
public class MixinOreFeature {

    @Inject(method = "place", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/WorldGenLevel;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"), cancellable = true, require = 0)
    private void fcg$skipFloatingVein(FeaturePlaceContext<OreConfiguration> context, CallbackInfoReturnable<Boolean> cir, @Share("fcg$groundChecked") LocalBooleanRef groundChecked) {
        if (groundChecked.get()) return;
        groundChecked.set(true);
        if (FloatingVein.isAboveGround(context.level(), context.origin(), context.config().size)) cir.setReturnValue(false);
    }

    /**
     * @author misanthropy
     * @reason reuse per-thread scratch instead of allocating per vein
     */
    @Overwrite
    protected boolean doPlace(WorldGenLevel level, RandomSource random, OreConfiguration config, double minX, double maxX, double minZ, double maxZ, double minY, double maxY, int x, int y, int z, int width, int height) {
        boolean placed = false;
        try (OreVein vein = OreVein.open(level)) {
            final boolean steady = OreVein.isSteady(config);
            vein.shape(random, config.size, minX, maxX, minZ, maxZ, minY, maxY, x, y, z, !steady);
            final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            BlockState known = null;
            BlockState ore = null;
            for (int row = 0; row < vein.rows(); row++) {
                pos.set(vein.x(row), vein.y(row), vein.z(row));
                final LevelChunkSection section = level.ensureCanWrite(pos) ? vein.getSection(pos) : null;
                if (section == null) continue;
                final int localX = pos.getX() & 15;
                final int localY = pos.getY() & 15;
                for (int left = vein.blocks(row); left != 0; left &= left - 1) {
                    final int localZ = Integer.numberOfTrailingZeros(left);
                    final BlockState state = section.getBlockState(localX, localY, localZ);
                    if (!steady || state != known) {
                        known = state;
                        ore = null;
                        pos.setZ(vein.z(row) + localZ);
                        for (OreConfiguration.TargetBlockState target : config.targetStates) {
                            if (OreFeature.canPlaceOre(state, vein, random, config, target, pos)) {
                                ore = target.state;
                                break;
                            }
                        }
                    }
                    if (ore == null) continue;
                    section.setBlockState(localX, localY, localZ, ore, false);
                    placed = true;
                }
            }
        }
        return placed;
    }

}
