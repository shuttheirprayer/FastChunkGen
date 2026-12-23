package com.misanthropy.fastchunkgen.fixes.general.threading_issues.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.misanthropy.fastchunkgen.base.common.util.CFUtil;
import com.mojang.datafixers.util.Either;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.concurrent.CompletableFuture;

@Mixin(ChunkMap.class)
public abstract class MixinChunkRangeFuture {

    @ModifyExpressionValue(method = "getChunkRangeFuture", at = @At(value = "INVOKE", target = "Lnet/minecraft/Util;sequence(Ljava/util/List;)Ljava/util/concurrent/CompletableFuture;"), require = 0)
    private CompletableFuture<List<Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure>>> fcg$unwrapNestedFutures(CompletableFuture<List<Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure>>> range) {
        return range.thenCompose(CFUtil::unwrapNestedFutures);
    }

}
