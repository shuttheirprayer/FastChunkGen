package com.misanthropy.fastchunkgen.base.mixin.priority;

import com.misanthropy.fastchunkgen.base.common.scheduler.ISyncLoadManager;
import com.misanthropy.fastchunkgen.base.common.scheduler.IVanillaChunkManager;
import com.misanthropy.fastchunkgen.base.common.scheduler.SchedulingManager;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.function.BooleanSupplier;

@Mixin(ServerChunkCache.class)
public abstract class MixinServerChunkManager implements ISyncLoadManager {

    @Shadow
    @Final
    Thread mainThread;

    @Shadow @Final public ChunkMap chunkMap;

    @Unique
    private volatile ChunkPos currentSyncLoadChunk = null;

    @Redirect(method = {"getChunk", "getChunkFuture"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerChunkCache$MainThreadExecutor;managedBlock(Ljava/util/function/BooleanSupplier;)V"), require = 0)
    private void beforeAwaitChunk(ServerChunkCache.MainThreadExecutor instance, BooleanSupplier supplier, int x, int z, ChunkStatus leastStatus, boolean create) {
        if (Thread.currentThread() != this.mainThread || supplier.getAsBoolean()) {
            instance.managedBlock(supplier);
            return;
        }

        final SchedulingManager schedulingManager = ((IVanillaChunkManager) this.chunkMap).fcg$getSchedulingManager();
        final ChunkPos previous = this.currentSyncLoadChunk;
        final ChunkPos pos = new ChunkPos(x, z);
        this.currentSyncLoadChunk = pos;
        schedulingManager.setCurrentSyncLoad(pos);
        try {
            instance.managedBlock(supplier);
        } finally {
            this.currentSyncLoadChunk = previous;
            schedulingManager.setCurrentSyncLoad(previous);
        }
    }

    @Override
    public ChunkPos getCurrentSyncLoad() {
        return this.currentSyncLoadChunk;
    }
}
