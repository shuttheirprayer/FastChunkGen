package com.misanthropy.fastchunkgen.fixes.worldgen.threading_issues.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Pseudo
@Mixin(targets = {
        "superlord.prehistoricfauna.common.world.chunkgen.PrehistoricChunkGenerator",
        "superlord.prehistoricfauna.common.world.chunkgen.CretaceousChunkGenerator",
        "superlord.prehistoricfauna.common.world.chunkgen.JurassicChunkGenerator",
        "superlord.prehistoricfauna.common.world.chunkgen.TriassicChunkGenerator"
}, remap = false)
public abstract class MixinPrehistoricFaunaChunkGenerator {

    @WrapMethod(method = "m_213974_", require = 0)
    private CompletableFuture<ChunkAccess> fastchunkgen$oneChunkAtATime(Executor executor, Blender blender, RandomState random, StructureManager structures, ChunkAccess chunk, Operation<CompletableFuture<ChunkAccess>> original) {
        synchronized (this) {
            return original.call(executor, blender, random, structures, chunk);
        }
    }
}
