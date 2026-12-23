package com.misanthropy.fastchunkgen.rewrites.chunkio.common;

import com.google.common.util.concurrent.Uninterruptibles;
import com.ibm.asyncutil.util.Either;
import com.misanthropy.fastchunkgen.base.common.GlobalExecutors;
import com.misanthropy.fastchunkgen.base.common.structs.RawByteArrayOutputStream;
import com.misanthropy.fastchunkgen.base.common.util.RegionFileUtil;
import com.misanthropy.fastchunkgen.base.mixin.access.IRegionBasedStorage;
import com.misanthropy.fastchunkgen.base.mixin.access.IRegionFile;
import com.misanthropy.fastchunkgen.opts.chunkio.common.ConfigConstants;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StreamTagVisitor;
import net.minecraft.util.ExceptionCollector;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;

public class C2MEStorageThread extends Thread {

    private static final Logger LOGGER = LoggerFactory.getLogger("FastChunkGen Storage");

    private static final AtomicLong SERIAL = new AtomicLong(0);

    private static final AtomicLong ENCODER_SERIAL = new AtomicLong(0);

    private static final int BACKGROUND_ENCODES = Math.max(1, Math.min(2, GlobalExecutors.GLOBAL_EXECUTOR_PARALLELISM / 4));

    private static final int LONG_BACKLOG_ENCODES = Math.max(2, GlobalExecutors.GLOBAL_EXECUTOR_PARALLELISM / 2);

    private static final int FLUSH_ENCODES = GlobalExecutors.GLOBAL_EXECUTOR_PARALLELISM * 2;

    private static final int LONG_BACKLOG = 1024;

    private static final long FIRST_RETRY_MILLIS = 500L;

    private static final long LAST_RETRY_MILLIS = 60_000L;

    private static final int CLOSING_ATTEMPTS = 5;

    private static final ExecutorService ENCODER = createEncoder();

    private final RegionFileStorage storage;
    private final boolean smallEntries;
    private final Queue<Request> requests = new ConcurrentLinkedQueue<>();
    private final Long2ObjectLinkedOpenHashMap<PendingWrite> pendingWrites = new Long2ObjectLinkedOpenHashMap<>();
    private final ArrayDeque<PendingWrite> backlog = new ArrayDeque<>();
    private final CompletableFuture<Void> closeFuture = new CompletableFuture<>();
    private volatile boolean closing = false;
    private volatile boolean closed = false;
    private int encodes = 0;
    private int flushes = 0;

    public C2MEStorageThread(Path directory, boolean dsync, String name) {
        this.storage = new RegionFileStorage(directory, dsync);
        this.smallEntries = "poi".equals(name);
        this.setName("FastChunkGen Storage #%d (%s)".formatted(SERIAL.incrementAndGet(), name));
        this.setDaemon(true);
        this.setUncaughtExceptionHandler((t, e) -> LOGGER.error("Thread %s died".formatted(t), e));
        this.start();
    }

    private static ExecutorService createEncoder() {
        final int threads = GlobalExecutors.GLOBAL_EXECUTOR_PARALLELISM;
        final ThreadPoolExecutor encoder = new ThreadPoolExecutor(threads, threads, 30L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), runnable -> {
            Thread thread = new Thread(runnable, "FastChunkGen Chunk Encoder #%d".formatted(ENCODER_SERIAL.incrementAndGet()));
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        });
        encoder.allowCoreThreadTimeOut(true);
        return encoder;
    }

    @Override
    public void run() {
        int closingAttempts = 0;
        while (true) {
            final boolean lastRequestsIn = this.closing;
            if (handleRequests() | startEncodes()) continue;
            if (lastRequestsIn && this.encodes == 0) {
                if (this.pendingWrites.isEmpty() || closingAttempts == CLOSING_ATTEMPTS) break;
                if (closingAttempts++ > 0) Uninterruptibles.sleepUninterruptibly(FIRST_RETRY_MILLIS, TimeUnit.MILLISECONDS);
                this.pendingWrites.values().forEach(this::queueWrite);
                continue;
            }
            LockSupport.park(this);
            Thread.interrupted();
        }
        this.closed = true;
        rejectRequests();
        for (PendingWrite write : this.pendingWrites.values()) {
            LOGGER.error("Chunk {} could not be written before the storage closed, its latest changes are lost", new ChunkPos(write.pos));
        }
        try {
            eachRegionFile(RegionFile::close);
        } catch (Throwable t) {
            LOGGER.error("Error closing storage", t);
        }
        this.closeFuture.complete(null);
        LOGGER.info("Storage thread {} stopped", this);
    }

    /**
     * Read chunk data from storage
     * @param pos target pos
     * @param scanner if null then ignored, if non-null then used and produce null future
     * @return future
     */
    public CompletableFuture<CompoundTag> getChunkData(long pos, @Nullable StreamTagVisitor scanner) {
        final CompletableFuture<CompoundTag> future = new CompletableFuture<>();
        submit(future, () -> read(pos, scanner, future));
        return future;
    }

    public CompletableFuture<Void> setChunkData(long pos, @Nullable CompoundTag nbt) {
        return setChunkData0(pos, nbt != null ? Either.left(nbt) : null);
    }

    public CompletableFuture<Void> setChunkData(long pos, @Nullable byte[] data) {
        return setChunkData0(pos, data != null ? Either.right(data) : null);
    }

    private CompletableFuture<Void> setChunkData0(long pos, @Nullable Either<CompoundTag, byte[]> data) {
        final CompletableFuture<Void> future = new CompletableFuture<>();
        submit(future, () -> {
            final PendingWrite write = this.pendingWrites.computeIfAbsent(pos, PendingWrite::new);
            write.data = data;
            write.version++;
            write.failures = 0;
            write.waiters.add(future);
            queueWrite(write);
        });
        return future;
    }

    public CompletableFuture<Void> flush(boolean sync) {
        if (this.closed) return CompletableFuture.completedFuture(null);
        final CompletableFuture<Void> future = new CompletableFuture<>();
        submit(future, () -> {
            this.flushes++;
            final List<CompletableFuture<Void>> attempts = new ArrayList<>(this.pendingWrites.size());
            for (PendingWrite write : this.pendingWrites.values()) {
                final CompletableFuture<Void> attempt = new CompletableFuture<>();
                write.waiters.add(attempt);
                attempts.add(attempt);
                queueWrite(write);
            }
            CompletableFuture.allOf(attempts.toArray(CompletableFuture[]::new)).whenComplete((unused, throwable) -> submit(future, () -> {
                this.flushes--;
                if (sync) eachRegionFile(RegionFile::flush);
                future.complete(null);
            }));
        });
        return future;
    }

    public CompletableFuture<Void> close() {
        this.closing = true;
        LockSupport.unpark(this);
        return this.closeFuture.thenApply(unused -> null);
    }

    private void submit(CompletableFuture<?> future, Action action) {
        this.requests.add(new Request(future, action));
        if (this.closed) rejectRequests();
        else LockSupport.unpark(this);
    }

    private void rejectRequests() {
        Request request;
        while ((request = this.requests.poll()) != null) {
            request.future.completeExceptionally(new CancellationException("Storage is closed"));
        }
    }

    private boolean handleRequests() {
        boolean hasWork = false;
        Request request;
        while ((request = this.requests.poll()) != null) {
            hasWork = true;
            try {
                request.action.run();
            } catch (Throwable t) {
                LOGGER.error("Error while processing a storage request", t);
                request.future.completeExceptionally(t);
            }
            startEncodes();
        }
        return hasWork;
    }

    private void read(long pos, @Nullable StreamTagVisitor scanner, CompletableFuture<CompoundTag> future) throws IOException {
        final PendingWrite write = this.pendingWrites.get(pos);
        if (write != null) {
            final Either<CompoundTag, byte[]> data = write.data;
            if (data == null) future.complete(null);
            else decode(future, () -> data.isLeft() ? copy(data.left().get(), scanner) : parse(new ByteArrayInputStream(data.right().get()), scanner));
            return;
        }
        final ChunkPos chunkPos = new ChunkPos(pos);
        final RegionFile regionFile = RegionFileUtil.getRegionFile(this.storage, chunkPos, false);
        final DataInputStream input = regionFile != null ? regionFile.getChunkDataInputStream(chunkPos) : null;
        if (input == null) future.complete(null);
        else decode(future, () -> parse(input, scanner));
    }

    private void decode(CompletableFuture<CompoundTag> future, Callable<CompoundTag> decoder) {
        final Runnable task = () -> {
            try {
                future.complete(decoder.call());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        };
        if (this.smallEntries || this.requests.isEmpty()) task.run();
        else GlobalExecutors.executor.execute(task);
    }

    @Nullable
    private static CompoundTag copy(CompoundTag nbt, @Nullable StreamTagVisitor scanner) {
        if (scanner == null) return nbt.copy();
        nbt.acceptAsRoot(scanner);
        return null;
    }

    @Nullable
    private static CompoundTag parse(InputStream input, @Nullable StreamTagVisitor scanner) throws IOException {
        try (DataInputStream dataInput = input instanceof DataInputStream data ? data : new DataInputStream(input)) {
            if (scanner == null) return NbtIo.read(dataInput);
            NbtIo.parse(dataInput, scanner);
            return null;
        }
    }

    private void queueWrite(PendingWrite write) {
        if (write.queued) return;
        write.queued = true;
        this.backlog.add(write);
    }

    private boolean startEncodes() {
        boolean hasWork = false;
        while (!this.backlog.isEmpty() && this.encodes < allowedEncodes()) {
            final PendingWrite write = this.backlog.poll();
            write.queued = false;
            if (this.pendingWrites.get(write.pos) != write) continue;
            hasWork = true;
            this.encodes++;
            final int version = write.version;
            final Either<CompoundTag, byte[]> data = write.data;
            try {
                CompletableFuture.supplyAsync(() -> encode(data), ENCODER).whenComplete((encoded, throwable) ->
                        submit(new CompletableFuture<>(), () -> finishWrite(write, version, encoded, throwable)));
            } catch (Throwable t) {
                finishWrite(write, version, null, t);
            }
        }
        return hasWork;
    }

    private int allowedEncodes() {
        if (this.flushes > 0 || this.closing) return FLUSH_ENCODES;
        return this.backlog.size() > LONG_BACKLOG ? LONG_BACKLOG_ENCODES : BACKGROUND_ENCODES;
    }

    @Nullable
    private static ByteBuffer encode(@Nullable Either<CompoundTag, byte[]> data) {
        if (data == null) return null;
        final RawByteArrayOutputStream out = compress(data);
        final ByteBuffer byteBuffer = out.asByteBuffer();
        // TODO [VanillaCopy] RegionFile.ChunkBuffer
        byteBuffer.putInt(0, out.size() - 5 + 1);
        return byteBuffer;
    }

    private static RawByteArrayOutputStream compress(Either<CompoundTag, byte[]> data) {
        final RawByteArrayOutputStream out = new RawByteArrayOutputStream(8096);
        // TODO [VanillaCopy] RegionFile.ChunkBuffer
        out.write(0);
        out.write(0);
        out.write(0);
        out.write(0);
        out.write(ConfigConstants.CHUNK_STREAM_VERSION.getId());
        try (DataOutputStream dataOutputStream = new DataOutputStream(ConfigConstants.CHUNK_STREAM_VERSION.wrap(out))) {
            if (data.isLeft()) NbtIo.write(data.left().get(), dataOutputStream);
            else dataOutputStream.write(data.right().get());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    private void finishWrite(PendingWrite write, int version, @Nullable ByteBuffer encoded, @Nullable Throwable failure) {
        this.encodes--;
        if (write.version != version || this.pendingWrites.get(write.pos) != write) return;
        Throwable error = failure;
        if (error == null) {
            try {
                writeToDisk(new ChunkPos(write.pos), encoded);
                this.pendingWrites.remove(write.pos);
            } catch (Throwable t) {
                error = t;
            }
        }
        final List<CompletableFuture<Void>> waiters = write.waiters;
        write.waiters = new ArrayList<>(1);
        if (error == null) {
            for (CompletableFuture<Void> waiter : waiters) waiter.complete(null);
            return;
        }
        final long delay = Math.min(FIRST_RETRY_MILLIS << Math.min(write.failures++, 16), LAST_RETRY_MILLIS);
        LOGGER.error("Error writing chunk {}, trying again in {} ms", new ChunkPos(write.pos), delay, error);
        CompletableFuture.delayedExecutor(delay, TimeUnit.MILLISECONDS).execute(() -> submit(new CompletableFuture<>(), () -> {
            if (this.pendingWrites.get(write.pos) == write) queueWrite(write);
        }));
        for (CompletableFuture<Void> waiter : waiters) waiter.completeExceptionally(error);
    }

    private void writeToDisk(ChunkPos pos, @Nullable ByteBuffer encoded) throws IOException {
        final RegionFile regionFile = RegionFileUtil.getRegionFile(this.storage, pos, encoded != null);
        if (encoded != null) ((IRegionFile) regionFile).invokeWriteChunk(pos, encoded);
        else if (regionFile != null) regionFile.clear(pos);
    }

    private void eachRegionFile(RegionFileAction action) throws IOException {
        final ExceptionCollector<IOException> failures = new ExceptionCollector<>();
        final List<RegionFile> files = List.copyOf(((IRegionBasedStorage) (Object) this.storage).getRegionCache().values());
        files.parallelStream().forEach(file -> {
            try {
                action.run(file);
            } catch (Throwable t) {
                synchronized (failures) {
                    failures.add(t instanceof IOException io ? io : new IOException(t));
                }
            }
        });
        failures.throwIfPresent();
    }

    private interface RegionFileAction {
        void run(RegionFile file) throws IOException;
    }

    private interface Action {
        void run() throws IOException;
    }

    private record Request(CompletableFuture<?> future, Action action) {
    }

    private static final class PendingWrite {
        private final long pos;
        @Nullable
        private Either<CompoundTag, byte[]> data;
        private int version;
        private int failures;
        private boolean queued;
        private List<CompletableFuture<Void>> waiters = new ArrayList<>(1);

        private PendingWrite(long pos) {
            this.pos = pos;
        }
    }

}
