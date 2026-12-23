package com.misanthropy.fastchunkgen.threading.worldgen.mixin.progresslogger;

import net.minecraft.server.level.progress.LoggerChunkProgressListener;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicInteger;

@Mixin(LoggerChunkProgressListener.class)
public class MixinWorldGenerationProgressLogger {

    @Shadow
    @Final
    private int maxCount;
    private final AtomicInteger chunkStatusTransitions = new AtomicInteger();
    private volatile ChunkPos spawnPos = null;
    private int radius;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void onInit(int radius, CallbackInfo info) {
        this.radius = radius;
    }

    @Inject(method = "updateSpawnPos", at = @At("RETURN"))
    private void onStart(ChunkPos spawnPos, CallbackInfo ci) {
        this.spawnPos = spawnPos;
    }

    @Inject(method = "onStatusChange", at = @At("HEAD"))
    private void onSetChunkStatus(ChunkPos pos, ChunkStatus status, CallbackInfo ci) {
        if (status != null && (this.spawnPos == null || pos.getChessboardDistance(spawnPos) <= radius)) this.chunkStatusTransitions.incrementAndGet();
    }

    /**
     * @author ishland
     * @reason replace impl
     */
    @Overwrite
    public int getProgress() {
        // LOGGER.info("{} / {}", chunkStatusTransitions, totalCount * chunkStatuses);
        return Mth.floor((float) this.chunkStatusTransitions.get() * 100.0F / (float) (this.maxCount * ChunkStatus.FULL.getIndex()));
    }

}
