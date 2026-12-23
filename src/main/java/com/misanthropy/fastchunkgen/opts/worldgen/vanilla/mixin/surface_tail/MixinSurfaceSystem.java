package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface_tail;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.SurfacePass;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.SurfaceTail;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface.IBiomeManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BlockColumn;
import net.minecraft.world.level.chunk.ChunkAccess;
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

@Mixin(SurfaceSystem.class)
public abstract class MixinSurfaceSystem {

    @Shadow @Final private BlockState defaultBlock;

    @Unique private volatile SurfaceTail.Plans fcg$plans;

    @ModifyExpressionValue(method = "buildSurface", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getMinBuildHeight()I"))
    private int fcg$beginColumn(int bottom,
                                @Local(argsOnly = true) SurfaceRules.RuleSource source,
                                @Local(argsOnly = true) WorldGenerationContext generation,
                                @Local(argsOnly = true) ChunkAccess chunk,
                                @Local(argsOnly = true) BiomeManager biomeManager,
                                @Local BlockColumn column,
                                @Local SurfaceRules.Context context,
                                @Local SurfaceRules.SurfaceRule rule,
                                @Share("fcg$pass") LocalRef<SurfacePass> passRef) {
        SurfacePass pass = passRef.get();
        if (pass == null) {
            pass = new SurfacePass(chunk, column, context, rule, this.defaultBlock, this.fcg$plan(source, generation, chunk, biomeManager));
            passRef.set(pass);
        }
        return pass.beginColumn();
    }

    @Unique
    private SurfaceTail.Plan fcg$plan(SurfaceRules.RuleSource source, WorldGenerationContext generation, ChunkAccess chunk, BiomeManager biomeManager) {
        if (chunk.getHeightAccessorForGeneration() != chunk) return SurfaceTail.NO_PLAN;
        final SurfaceTail.Plans known = this.fcg$plans;
        final SurfaceTail.Plans plans = SurfaceTail.plansFor(source, generation, this.defaultBlock, chunk.getMinBuildHeight(), chunk.getMaxBuildHeight(), known);
        if (plans != known) this.fcg$plans = plans;
        return plans.plan(SurfaceTail.nearbyBiomes(((IBiomeManager) biomeManager).fcg$getNoiseBiomeSource(), chunk), generation);
    }

    @ModifyExpressionValue(method = "buildSurface", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/SurfaceRules$SurfaceRule;tryApply(III)Lnet/minecraft/world/level/block/state/BlockState;"), require = 0)
    private BlockState fcg$skipUnchangedBlock(BlockState result) {
        return result == this.defaultBlock ? null : result;
    }

    @ModifyArg(method = "buildSurface", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/SurfaceRules$Context;updateY(IIIIII)V"), index = 1)
    private int fcg$stoneDepthBelow(int stoneDepthAbove, int stoneDepthBelow, int waterHeight, int x, int y, int z, @Share("fcg$pass") LocalRef<SurfacePass> passRef) {
        return passRef.get().stoneDepthBelow(y, stoneDepthBelow);
    }

    @Inject(method = "buildSurface", at = @At("TAIL"))
    private void fcg$finishPass(CallbackInfo ci, @Share("fcg$pass") LocalRef<SurfacePass> passRef) {
        final SurfacePass pass = passRef.get();
        if (pass != null) pass.finish();
    }
}
