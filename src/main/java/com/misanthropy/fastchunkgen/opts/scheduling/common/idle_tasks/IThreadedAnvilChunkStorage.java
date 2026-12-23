package com.misanthropy.fastchunkgen.opts.scheduling.common.idle_tasks;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;

public interface IThreadedAnvilChunkStorage {

    void enqueueDirtyChunkPosForAutoSave(long chunkPos);

    boolean runOneChunkAutoSave();

    static void enqueue(ChunkAccess chunk) {
        if (chunk instanceof LevelChunk levelChunk && levelChunk.getLevel() instanceof ServerLevel level) {
            ((IThreadedAnvilChunkStorage) level.getChunkSource().chunkMap).enqueueDirtyChunkPosForAutoSave(chunk.getPos().toLong());
        }
    }

}
