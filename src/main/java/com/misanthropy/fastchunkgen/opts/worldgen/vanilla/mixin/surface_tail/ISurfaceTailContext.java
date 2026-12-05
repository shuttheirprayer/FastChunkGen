package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface_tail;

import net.minecraft.world.level.levelgen.SurfaceRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(SurfaceRules.Context.class)
public interface ISurfaceTailContext {

    @Accessor("lastUpdateXZ")
    long fcg$lastUpdateXZ();

    @Accessor("blockX")
    int fcg$blockX();

    @Accessor("blockZ")
    int fcg$blockZ();

    @Invoker("getMinSurfaceLevel")
    int fcg$tailMinSurfaceLevel();

    @Invoker("updateY")
    void fcg$updateY(int stoneDepthAbove, int stoneDepthBelow, int waterHeight, int x, int y, int z);
}
