package com.misanthropy.fastchunkgen.base.common.util;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

public class InvokingExecutorService extends AbstractExecutorService {

    public static final InvokingExecutorService INSTANCE = new InvokingExecutorService();

    @Override
    public void execute(@NotNull Runnable command) {
        command.run();
    }

    @Override
    public void shutdown() {
        throw new UnsupportedOperationException();
    }

    @NotNull
    @Override
    public List<Runnable> shutdownNow() {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean isShutdown() {
        return false;
    }

    @Override
    public boolean isTerminated() {
        return false;
    }

    @Override
    public boolean awaitTermination(long timeout, @NotNull TimeUnit unit) {
        throw new UnsupportedOperationException();
    }
}
