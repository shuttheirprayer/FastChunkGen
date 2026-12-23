package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.function.Function;
import java.util.function.Supplier;

@Mixin(SurfaceRules.Context.class)
public interface ISurfaceContext {

    @Accessor("randomState")
    RandomState fcg$getRandomState();

    @Accessor("chunk")
    ChunkAccess fcg$getChunk();

    @Accessor("chunk")
    @Mutable
    void fcg$setChunk(ChunkAccess chunk);

    @Accessor("noiseChunk")
    NoiseChunk fcg$getNoiseChunk();

    @Accessor("noiseChunk")
    @Mutable
    void fcg$setNoiseChunk(NoiseChunk noiseChunk);

    @Accessor("biomeGetter")
    Function<BlockPos, Holder<Biome>> fcg$getBiomeGetter();

    @Accessor("biomeGetter")
    @Mutable
    void fcg$setBiomeGetter(Function<BlockPos, Holder<Biome>> biomeGetter);

    @Accessor("context")
    WorldGenerationContext fcg$getGenerationContext();

    @Accessor("context")
    @Mutable
    void fcg$setGenerationContext(WorldGenerationContext context);

    @Accessor("lastPreliminarySurfaceCellOrigin")
    void fcg$setLastPreliminarySurfaceCellOrigin(long origin);

    @Accessor("biome")
    Supplier<Holder<Biome>> fcg$getBiome();

    @Accessor("blockX")
    int fcg$getBlockX();

    @Accessor("blockY")
    int fcg$getBlockY();

    @Accessor("blockZ")
    int fcg$getBlockZ();

    @Accessor("stoneDepthAbove")
    int fcg$getStoneDepthAbove();

    @Accessor("stoneDepthBelow")
    int fcg$getStoneDepthBelow();

    @Accessor("surfaceDepth")
    int fcg$getSurfaceDepth();

    @Invoker("getMinSurfaceLevel")
    int fcg$getMinSurfaceLevel();

    @Invoker("getSurfaceSecondary")
    double fcg$getSurfaceSecondary();

    @Invoker("updateY")
    void fcg$updateY(int stoneDepthAbove, int stoneDepthBelow, int waterHeight, int x, int y, int z);

}
