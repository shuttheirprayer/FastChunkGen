package com.misanthropy.fastchunkgen.base.common.scheduler;

import com.misanthropy.fastchunkgen.base.common.structs.SimpleObjectPool;
import it.unimi.dsi.fastutil.longs.Long2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceArraySet;
import net.minecraft.world.level.ChunkPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Not thread safe.
 */
public class NeighborLockingManager {

    private static final Logger LOGGER = LoggerFactory.getLogger("NeighborLockingManager");
    private static final ReferenceArraySet<Runnable> NO_LISTENERS = new ReferenceArraySet<>(0);

    private final SimpleObjectPool<ReferenceArraySet<Runnable>> pool = new SimpleObjectPool<>(
            pool -> new ReferenceArraySet<>(4),
            ReferenceArraySet::clear,
            256
    );
    private final Long2ReferenceOpenHashMap<ReferenceArraySet<Runnable>> activeLocks = new Long2ReferenceOpenHashMap<>();

    public boolean isLocked(long pos) {
        return activeLocks.containsKey(pos);
    }

    public void acquireLock(long pos) {
        if (activeLocks.putIfAbsent(pos, NO_LISTENERS) != null) throw new IllegalStateException("Already locked");
    }

    public void releaseLock(long pos) {
        final ReferenceArraySet<Runnable> runnables = activeLocks.remove(pos);
        if (runnables == null) throw new IllegalStateException("Not locked");
        if (runnables == NO_LISTENERS) return;
        for (Runnable runnable : runnables) {
            try {
                runnable.run();
            } catch (Throwable t) {
                LOGGER.error("Failed to notify lock release at chunk {}", new ChunkPos(pos), t);
            }
        }
        pool.release(runnables);
    }

    public void addReleaseListener(long pos, Runnable runnable) {
        ReferenceArraySet<Runnable> runnables = activeLocks.get(pos);
        if (runnables == null) throw new IllegalStateException("Not locked");
        if (runnables == NO_LISTENERS) {
            runnables = pool.alloc();
            activeLocks.put(pos, runnables);
        }
        runnables.add(runnable);
    }

}
