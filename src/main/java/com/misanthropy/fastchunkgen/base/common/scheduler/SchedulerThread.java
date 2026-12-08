package com.misanthropy.fastchunkgen.base.common.scheduler;

import io.netty.util.internal.PlatformDependent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.Executor;
import java.util.concurrent.locks.LockSupport;

public final class SchedulerThread extends Thread implements Executor {

    private static final Logger LOGGER = LoggerFactory.getLogger("FastChunkGen Scheduler");

    private final Queue<Runnable> queue = PlatformDependent.newMpscQueue();
    private volatile boolean parked = false;

    public SchedulerThread(String name) {
        super(name);
        this.setDaemon(true);
        this.setPriority(Thread.NORM_PRIORITY);
    }

    @Override
    public void execute(Runnable command) {
        this.queue.offer(Objects.requireNonNull(command));
        if (this.parked) LockSupport.unpark(this);
    }

    @Override
    public void run() {
        while (true) {
            Runnable task;
            while ((task = this.queue.poll()) != null) {
                try {
                    task.run();
                } catch (Throwable t) {
                    LOGGER.error("Error while running chunk scheduler task", t);
                }
            }
            this.parked = true;
            if (this.queue.isEmpty()) {
                Thread.interrupted();
                LockSupport.park(this);
            }
            this.parked = false;
        }
    }

}
