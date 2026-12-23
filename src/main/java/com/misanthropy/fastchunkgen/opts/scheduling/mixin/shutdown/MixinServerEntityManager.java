package com.misanthropy.fastchunkgen.opts.scheduling.mixin.shutdown;

import com.misanthropy.fastchunkgen.opts.scheduling.common.ITryFlushable;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.world.level.entity.EntityPersistentStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.function.Consumer;

@Mixin(PersistentEntitySectionManager.class)
public abstract class MixinServerEntityManager<T> implements ITryFlushable {

    @Shadow protected abstract LongSet getAllChunksToSave();

    @Shadow @Final private EntityPersistentStorage<T> permanentStorage;

    @Shadow protected abstract void processPendingLoads();

    @Shadow public abstract boolean areEntitiesLoaded(long chunkPos);

    @Shadow protected abstract boolean storeChunkSections(long chunkPos, Consumer<T> action);

    public boolean fcg$tryFlush() {
        this.permanentStorage.flush(false);
        this.processPendingLoads();
        final LongSet waiting = this.getAllChunksToSave();
        waiting.removeIf(pos -> this.areEntitiesLoaded(pos) || this.storeChunkSections(pos, entity -> {
        }));
        return waiting.isEmpty();
    }

}
