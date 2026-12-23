package com.misanthropy.fastchunkgen.base.common.scheduler;

import com.misanthropy.fastchunkgen.base.common.structs.DynamicPriorityQueue;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntMaps;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArraySet;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class SchedulingManager {

    private static final Logger LOGGER = LoggerFactory.getLogger("FastChunkGen Scheduling Manager");

    public static final int MAX_LEVEL = ChunkLevel.MAX_LEVEL + 1;
    private static final int SYNC_LOAD_RADIUS = ChunkStatus.maxDistance();
    private final DynamicPriorityQueue<ScheduledTask> queue = new DynamicPriorityQueue<>(MAX_LEVEL + 1);
    private final Long2ReferenceOpenHashMap<ObjectArraySet<ScheduledTask>> pos2Tasks = new Long2ReferenceOpenHashMap<>();
    private final Long2IntOpenHashMap prioritiesFromLevel = new Long2IntOpenHashMap();
    private final NeighborLockingManager neighborLockingManager = new NeighborLockingManager();
    private final AtomicInteger scheduledCount = new AtomicInteger(0);
    private final AtomicBoolean scheduled = new AtomicBoolean(false);
    private ChunkPos currentSyncLoad = null;
    private final Long2IntLinkedOpenHashMap pendingLevels = new Long2IntLinkedOpenHashMap();
    private Thread levelBatchThread = null;
    private int levelBatchDepth = 0;

    private final Executor executor;
    private final int maxScheduled;

    {
        prioritiesFromLevel.defaultReturnValue(MAX_LEVEL);
    }

    public SchedulingManager(Executor executor, int maxScheduled) {
        this.executor = executor;
        this.maxScheduled = maxScheduled;
    }

    private void submitGuarded(Runnable runnable) {
        if (Thread.currentThread() == this.levelBatchThread) flushPendingLevels();
        this.executor.execute(() -> {
            try {
                runnable.run();
            } catch (Throwable t) {
                LOGGER.error("Error while running chunk scheduling task", t);
            }
        });
    }

    public void enqueue(ScheduledTask task) {
        submitGuarded(() -> {
            if (task.isAsync()) {
                schedule0(task);
            } else {
                final long pos = task.centerPos();
                queue.enqueue(task, priorityOf(pos));
                pos2Tasks.computeIfAbsent(pos, unused -> new ObjectArraySet<>()).add(task);
                scheduleExecution();
            }
        });
    }

    public void updatePriorityFromLevel(long pos, int level) {
        if (Thread.currentThread() == this.levelBatchThread) {
            this.pendingLevels.put(pos, level);
            return;
        }
        submitGuarded(() -> applyLevel(pos, level));
    }

    public void beginLevelBatch() {
        this.levelBatchThread = Thread.currentThread();
        this.levelBatchDepth++;
    }

    public void endLevelBatch() {
        if (--this.levelBatchDepth != 0) return;
        try {
            flushPendingLevels();
        } finally {
            this.levelBatchThread = null;
        }
    }

    private void flushPendingLevels() {
        final int size = this.pendingLevels.size();
        if (size == 0) return;
        final long[] positions = new long[size];
        final int[] levels = new int[size];
        int i = 0;
        for (Long2IntMap.Entry entry : Long2IntMaps.fastIterable(this.pendingLevels)) {
            positions[i] = entry.getLongKey();
            levels[i] = entry.getIntValue();
            i++;
        }
        this.pendingLevels.clear();
        this.executor.execute(() -> {
            for (int j = 0; j < size; j++) {
                try {
                    applyLevel(positions[j], levels[j]);
                } catch (Throwable t) {
                    LOGGER.error("Error while updating chunk priority at {}", new ChunkPos(positions[j]), t);
                }
            }
        });
    }

    private void applyLevel(long pos, int level) {
        if (prioritiesFromLevel.get(pos) == level) return;
        if (level < MAX_LEVEL) {
            prioritiesFromLevel.put(pos, level);
        } else {
            prioritiesFromLevel.remove(pos);
        }
        updatePriorityInternal(pos);
    }

    private void updatePriorityInternal(long pos) {
        final ObjectArraySet<ScheduledTask> locks = this.pos2Tasks.get(pos);
        if (locks == null || locks.isEmpty()) return;

        final int priority = priorityOf(pos);
        for (ScheduledTask lock : locks) {
            queue.changePriority(lock, priority);
        }
    }

    private int priorityOf(long pos) {
        final int fromLevel = prioritiesFromLevel.get(pos);
        if (currentSyncLoad == null) return fromLevel;
        final int distance = chebyshev(pos, currentSyncLoad.toLong());
        return distance <= SYNC_LOAD_RADIUS ? Math.min(fromLevel, distance) : fromLevel;
    }

    public void setCurrentSyncLoad(ChunkPos pos) {
        submitGuarded(() -> {
            if (this.currentSyncLoad != null) {
                final ChunkPos lastSyncLoad = this.currentSyncLoad;
                this.currentSyncLoad = null;
                updateSyncLoadInternal(lastSyncLoad);
            }
            if (pos != null) {
                this.currentSyncLoad = pos;
                updateSyncLoadInternal(pos);
            }
        });
    }

    public NeighborLockingManager getNeighborLockingManager() {
        return this.neighborLockingManager;
    }

    public Executor getExecutor() {
        return executor;
    }

    private void updateSyncLoadInternal(ChunkPos pos) {
        for (int xOff = -SYNC_LOAD_RADIUS; xOff <= SYNC_LOAD_RADIUS; xOff++) {
            for (int zOff = -SYNC_LOAD_RADIUS; zOff <= SYNC_LOAD_RADIUS; zOff++) {
                updatePriorityInternal(ChunkPos.asLong(pos.x + xOff, pos.z + zOff));
            }
        }
    }

    private void scheduleExecution() {
        if (scheduledCount.get() < maxScheduled && scheduled.compareAndSet(false, true)) {
            this.executor.execute(this::drainQueue);
        }
    }

    private void drainQueue() {
        try {
            while (true) {
                while (scheduledCount.get() < maxScheduled && queue.size() != 0) {
                    if (scheduleExecutionInternal()) scheduledCount.incrementAndGet();
                }
                scheduled.set(false);
                if (queue.size() == 0 || scheduledCount.get() >= maxScheduled || !scheduled.compareAndSet(false, true)) return;
            }
        } catch (Throwable t) {
            scheduled.set(false);
            LOGGER.error("Error while scheduling chunk tasks", t);
        }
    }

    private boolean scheduleExecutionInternal() {
        final ScheduledTask task = queue.dequeue();
        if (task == null) return false;

        final long pos = task.centerPos();
        final ObjectArraySet<ScheduledTask> tasks = this.pos2Tasks.get(pos);
        if (tasks != null) {
            tasks.remove(task);
            if (tasks.isEmpty()) this.pos2Tasks.remove(pos);
        }
        try {
            return schedule0(task);
        } catch (Throwable t) {
            LOGGER.error("Error while preparing chunk task at {}", new ChunkPos(pos), t);
            return false;
        }
    }

    private boolean schedule0(ScheduledTask task) {
        if (task.tryPrepare()) {
            task.runTask(() -> {
                if (!task.isAsync()) scheduledCount.decrementAndGet(); // async tasks skip the queue
                scheduleExecution();
            });
            return true;
        }
        return false;
    }

    private static int chebyshev(long a, long b) {
        return Math.max(Math.abs(ChunkPos.getX(a) - ChunkPos.getX(b)), Math.abs(ChunkPos.getZ(a) - ChunkPos.getZ(b)));
    }

}
