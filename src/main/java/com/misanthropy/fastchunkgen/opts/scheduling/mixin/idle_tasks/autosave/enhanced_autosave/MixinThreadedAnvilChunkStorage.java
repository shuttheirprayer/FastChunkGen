package com.misanthropy.fastchunkgen.opts.scheduling.mixin.idle_tasks.autosave.enhanced_autosave;

import com.misanthropy.fastchunkgen.opts.scheduling.common.Config;
import com.misanthropy.fastchunkgen.opts.scheduling.common.idle_tasks.IThreadedAnvilChunkStorage;
import it.unimi.dsi.fastutil.longs.Long2LongLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.Util;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.concurrent.CompletableFuture;

@Mixin(ChunkMap.class)
public abstract class MixinThreadedAnvilChunkStorage implements IThreadedAnvilChunkStorage {

    @Shadow @Final private Long2ObjectLinkedOpenHashMap<ChunkHolder> updatingChunkMap;

    @Shadow protected abstract boolean saveChunkIfNeeded(ChunkHolder chunkHolder);

    @Unique
    private final Long2LongLinkedOpenHashMap dirtyChunkPosForAutoSave = new Long2LongLinkedOpenHashMap();

    @Override
    public void enqueueDirtyChunkPosForAutoSave(long chunkPos) {
        synchronized (this.dirtyChunkPosForAutoSave) {
            this.dirtyChunkPosForAutoSave.putIfAbsent(chunkPos, Util.getMillis());
        }
    }

    @Override
    public boolean runOneChunkAutoSave() {
        final long pos;
        synchronized (this.dirtyChunkPosForAutoSave) {
            if (this.dirtyChunkPosForAutoSave.isEmpty()) return false;
            pos = this.dirtyChunkPosForAutoSave.firstLongKey();
            if (Util.getMillis() - this.dirtyChunkPosForAutoSave.get(pos) < Config.autoSaveDelayMillis) return false;
            this.dirtyChunkPosForAutoSave.removeFirstLong();
        }

        final ChunkHolder holder = this.updatingChunkMap.get(pos);
        if (holder == null) return true;
        final CompletableFuture<ChunkAccess> savingFuture = holder.getChunkToSave();
        if (!savingFuture.isDone()) {
            savingFuture.whenComplete((chunk, throwable) -> this.enqueueDirtyChunkPosForAutoSave(pos));
            return true;
        }
        if (!this.saveChunkIfNeeded(holder)) {
            final ChunkAccess chunk = savingFuture.getNow(null);
            final ChunkAccess saved = chunk instanceof ImposterProtoChunk imposter ? imposter.getWrapped() : chunk;
            if (saved != null && saved.isUnsaved()) this.enqueueDirtyChunkPosForAutoSave(pos);
        }
        return true;
    }
}
