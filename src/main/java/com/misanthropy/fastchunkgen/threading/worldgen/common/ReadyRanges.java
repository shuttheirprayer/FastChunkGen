package com.misanthropy.fastchunkgen.threading.worldgen.common;

import com.ibm.asyncutil.util.Combinators;
import com.misanthropy.fastchunkgen.base.common.util.CFUtil;
import net.minecraft.Util;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class ReadyRanges {
    private ReadyRanges() {
    }

    public static <T> CompletableFuture<List<T>> sequence(List<CompletableFuture<T>> futures) {
        if (!futures.isEmpty() && !futures.get(0).isDone()
                && !futures.get(futures.size() - 1).isDone()) return waitForAll(futures);
        List<CompletableFuture<T>> pending = null;
        for (int i = 0, size = futures.size(); i < size; i++) {
            CompletableFuture<T> future = futures.get(i);
            if (!future.isDone() || future.isCompletedExceptionally()) {
                if (pending == null) pending = new ArrayList<>();
                pending.add(future);
            }
        }
        if (pending == null) return collect(futures);
        if (pending.size() == futures.size()) return waitForAll(futures);
        return Combinators.allOf(pending).thenCompose(ignored -> collect(futures)).toCompletableFuture();
    }

    private static <T> CompletableFuture<List<T>> waitForAll(List<CompletableFuture<T>> futures) {
        return Util.sequence(futures).thenCompose(CFUtil::unwrapNestedFutures);
    }

    private static <T> CompletableFuture<List<T>> collect(List<CompletableFuture<T>> futures) {
        List<T> results = new ArrayList<>(futures.size());
        for (int i = 0, size = futures.size(); i < size; i++) {
            results.add(futures.get(i).getNow(null));
        }
        return CFUtil.unwrapNestedFutures(results);
    }
}
