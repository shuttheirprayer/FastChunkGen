package com.misanthropy.fastchunkgen.threading.chunkio.mixin;

import com.ibm.asyncutil.locks.AsyncNamedLock;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.misanthropy.fastchunkgen.base.common.GlobalExecutors;
import com.misanthropy.fastchunkgen.base.common.registry.SerializerAccess;
import com.misanthropy.fastchunkgen.base.common.theinterface.IDirectStorage;
import com.misanthropy.fastchunkgen.base.common.util.SneakyThrow;
import com.misanthropy.fastchunkgen.base.mixin.access.IVersionedChunkStorage;
import com.misanthropy.fastchunkgen.opts.chunkio.common.DirectBlockStates;
import com.misanthropy.fastchunkgen.rewrites.chunkio.common.ChunkWriteCompletion;
import com.misanthropy.fastchunkgen.threading.chunkio.common.*;
import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.util.Either;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ByteMaps;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.thread.BlockableEventLoop;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

@Mixin(ChunkMap.class)
public abstract class MixinThreadedAnvilChunkStorage extends ChunkStorage implements ChunkHolder.PlayerProvider {

    public MixinThreadedAnvilChunkStorage(Path path, DataFixer dataFixer, boolean bl) {
        super(path, dataFixer, bl);
    }

    @Shadow
    @Final
    private ServerLevel level;

    @Shadow
    @Final
    private PoiManager poiManager;

    @Shadow
    protected abstract byte markPosition(ChunkPos chunkPos, ChunkStatus.ChunkType chunkType);

    @Shadow
    @Final
    private static Logger LOGGER;

    @Shadow
    protected abstract void markPositionReplaceable(ChunkPos chunkPos);

    @Shadow
    @Final
    private Supplier<DimensionDataStorage> overworldDataStorage;

    @Shadow
    @Final
    private BlockableEventLoop<Runnable> mainThreadExecutor;

    @Shadow
    protected abstract boolean isExistingChunkFull(ChunkPos chunkPos);

    @Shadow
    private ChunkGenerator generator;

    @Shadow
    protected abstract boolean save(ChunkAccess chunk);

    @Shadow
    protected abstract void saveAllChunks(boolean flush);

    @Shadow
    private static boolean isChunkDataValid(CompoundTag nbtCompound) {
        throw new AbstractMethodError();
    }

    @Shadow protected abstract ChunkAccess createEmptyChunk(ChunkPos chunkPos);

    @Mutable
    @Shadow @Final private Long2ByteMap chunkTypeCache;

    @Shadow protected abstract CompoundTag upgradeChunkTag(CompoundTag nbt);

    private AsyncNamedLock<ChunkPos> chunkLock = AsyncNamedLock.createFair();

    @Inject(method = "<init>", at = @At("RETURN"))
    private void onInit(CallbackInfo info) {
        chunkLock = AsyncNamedLock.createFair();
        this.chunkTypeCache = Long2ByteMaps.synchronize(this.chunkTypeCache);
    }

    private Set<ChunkPos> scheduledChunks = new HashSet<>();

    /**
     * @author ishland
     * @reason async io and deserialization
     */
    @Overwrite
    private CompletableFuture<Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure>> scheduleChunkLoad(ChunkPos pos) {
        if (scheduledChunks == null) scheduledChunks = new HashSet<>();
        synchronized (scheduledChunks) {
            if (scheduledChunks.contains(pos)) throw new IllegalArgumentException("Already scheduled");
            scheduledChunks.add(pos);
        }

        final CompletableFuture<Optional<CompoundTag>> poiData =
                ((IAsyncChunkStorage) ((com.misanthropy.fastchunkgen.base.mixin.access.ISerializingRegionBasedStorage) this.poiManager).getWorker()).getNbtAtAsync(pos)
                        .exceptionally(throwable -> {
                            //noinspection IfStatementWithIdenticalBranches
                            if (Config.recoverFromErrors) {
                                LOGGER.error("Couldn't load poi data for chunk {}, poi data will be lost!", pos, throwable);
                                return Optional.empty();
                            } else {
                                SneakyThrow.sneaky(throwable);
                                return Optional.empty(); // unreachable
                            }
                        });

        final ReferenceArrayList<Runnable> mainThreadQueue = new ReferenceArrayList<>();

        final CompletableFuture<Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure>> future = getUpdatedChunkNbtAtAsync(pos)
                .thenApply(optional -> optional.filter(nbtCompound -> {
                    boolean bl = isChunkDataValid(nbtCompound);
                    if (!bl) {
                        LOGGER.error("Chunk file at {} is missing level data, skipping", pos);
                    }

                    return bl;
                }))
                .thenApplyAsync(optional -> {
                    if (optional.isPresent()) {
                        ChunkIoMainThreadTaskUtils.push(mainThreadQueue);
                        try {
                            return ChunkSerializer.read(this.level, this.poiManager, pos, optional.get());
                        } finally {
                            ChunkIoMainThreadTaskUtils.pop(mainThreadQueue);
                        }
                    }

                    return null;
                }, GlobalExecutors.executor)
                .exceptionally(throwable -> {
                    //noinspection IfStatementWithIdenticalBranches
                    if (Config.recoverFromErrors) {
                        LOGGER.error("Couldn't load chunk {}, chunk data will be lost!", pos, throwable);
                        return null;
                    } else {
                        SneakyThrow.sneaky(throwable);
                        return null; // unreachable
                    }
                })
//                .thenCombine(poiData, (protoChunk, tag) -> protoChunk)
//                .thenCombine(blendingInfos, (protoChunk, bitSet) -> {
//                    if (protoChunk != null) ((ProtoChunkExtension) protoChunk).setBlendingInfo(pos, bitSet);
//                    return protoChunk;
//                })
                .thenApplyAsync(protoChunk -> {
                    // blending
                    protoChunk = protoChunk != null ? protoChunk : (ProtoChunk) this.createEmptyChunk(pos);
                    if (protoChunk.getBelowZeroRetrogen() != null || protoChunk.getStatus().getChunkType() == ChunkStatus.ChunkType.PROTOCHUNK) {
                        final CompletionStage<List<BitSet>> blendingInfos = BlendingInfoUtil.getBlendingInfos((IOWorker) this.chunkScanner(), pos);
                        ProtoChunk finalProtoChunk = protoChunk;
                        ((ProtoChunkExtension) protoChunk).setBlendingComputeFuture(
                                blendingInfos.thenAccept(bitSet -> ((ProtoChunkExtension) finalProtoChunk).setBlendingInfo(pos, bitSet)).toCompletableFuture()
                        );
                    }

                    ((ProtoChunkExtension) protoChunk).setInitialMainThreadComputeFuture(poiData.thenAcceptAsync(poiDataNbt -> {
                        try {
                            ((ISerializingRegionBasedStorage) this.poiManager).update(pos, poiDataNbt.orElse(null));
                        } catch (Throwable t) {
                            if (Config.recoverFromErrors) {
                                LOGGER.error("Couldn't load poi data for chunk {}, poi data will be lost!", pos, t);
                            } else {
                                SneakyThrow.sneaky(t);
                            }
                        }
                        ChunkIoMainThreadTaskUtils.drainQueue(mainThreadQueue);
                    }, this.mainThreadExecutor));

                    this.markPosition(pos, protoChunk.getStatus().getChunkType());
                    return Either.left(protoChunk);
                }, GlobalExecutors.invokingExecutor);
        future.exceptionally(throwable -> {
            LOGGER.error("Couldn't load chunk {}", pos, throwable);
            return null;
        });
        future.exceptionally(throwable -> null).thenRun(() -> {
            synchronized (scheduledChunks) {
                scheduledChunks.remove(pos);
            }
        });
        return future;

        // [VanillaCopy] - for reference
        /*
        return CompletableFuture.supplyAsync(() -> {
         try {
            this.world.getProfiler().visit("chunkLoad");
            CompoundTag compoundTag = this.getUpdatedChunkNbt(pos);
            if (compoundTag != null) {
               boolean bl = compoundTag.contains("Level", 10) && compoundTag.getCompound("Level").contains("Status", 8);
               if (bl) {
                  Chunk chunk = ChunkSerializer.deserialize(this.world, this.structureManager, this.pointOfInterestStorage, pos, compoundTag);
                  this.method_27053(pos, chunk.getStatus().getChunkType());
                  return Either.left(chunk);
               }

               LOGGER.error((String)"Chunk file at {} is missing level data, skipping", (Object)pos);
            }
         } catch (CrashException var5) {
            Throwable throwable = var5.getCause();
            if (!(throwable instanceof IOException)) {
               this.method_27054(pos);
               throw var5;
            }

            LOGGER.error((String)"Couldn't load chunk {}", (Object)pos, (Object)throwable);
         } catch (Exception var6) {
            LOGGER.error((String)"Couldn't load chunk {}", (Object)pos, (Object)var6);
         }

         this.method_27054(pos);
         return Either.left(new ProtoChunk(pos, UpgradeData.NO_UPGRADE_DATA, this.world));
      }, this.mainThreadExecutor);
         */
    }

    private CompletableFuture<Optional<CompoundTag>> getUpdatedChunkNbtAtAsync(ChunkPos pos) {
        return chunkLock.acquireLock(pos).toCompletableFuture().thenCompose(lockToken -> {
            try {
                return readChunk(pos).whenComplete((unused, throwable) -> lockToken.releaseLock());
            } catch (RuntimeException | Error t) {
                lockToken.releaseLock();
                throw t;
            }
        });
    }

    /**
     * @author ishland
     * @reason skip datafixer if possible
     */
    @Overwrite
    public CompletableFuture<Optional<CompoundTag>> readChunk(ChunkPos chunkPos) {
//        return this.getNbt(chunkPos).thenApplyAsync(nbt -> nbt.map(this::updateChunkNbt), Util.getMainWorkerExecutor());
        return this.read(chunkPos).thenCompose(nbt -> {
            if (nbt.isPresent()) {
                final CompoundTag compound = nbt.get();
                if (ChunkStorage.getVersion(compound) != SharedConstants.getCurrentVersion().getDataVersion().getVersion()) {
                    return CompletableFuture.supplyAsync(() -> Optional.of(upgradeChunkTag(compound)), Util.backgroundExecutor());
                } else {
                    return CompletableFuture.completedFuture(nbt);
                }
            } else {
                return CompletableFuture.completedFuture(Optional.empty());
            }
        });
    }

    @ModifyReturnValue(method = "schedule", at = @At("RETURN"))
    private CompletableFuture<Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure>> postGetChunk(CompletableFuture<Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure>> originalReturn, ChunkHolder holder, ChunkStatus requiredStatus) {
        if (requiredStatus == ChunkStatus.FULL.getParent()) {
            // wait for initial main thread tasks before proceeding to finish full chunk
            return originalReturn.thenCompose(either -> {
                if (either.left().isPresent()) {
                    final ChunkAccess chunk = either.left().get();
                    if (chunk instanceof ProtoChunk protoChunk) {
                        final CompletableFuture<Void> future = ((ProtoChunkExtension) protoChunk).getInitialMainThreadComputeFuture();
                        if (future != null) {
                            return future.thenApply(v -> either);
                        }
                    }
                }
                return CompletableFuture.completedFuture(either);
            });
        }
        return originalReturn;
    }

    private Set<CompletableFuture<Void>> saveFutures = ConcurrentHashMap.newKeySet();

    @Unique
    private void fcg$trackSave(CompletableFuture<Void> future) {
        if (saveFutures == null) saveFutures = ConcurrentHashMap.newKeySet();
        final Set<CompletableFuture<Void>> futures = saveFutures;
        futures.add(future);
        future.whenComplete((unused, throwable) -> futures.remove(future));
    }

    @Dynamic
    @Redirect(method = "m_202998_", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z"))
    // method: consumer in tryUnloadChunk
    private boolean asyncSave(ChunkMap tacs, ChunkAccess chunk, ChunkHolder holder) {
        // TODO [VanillaCopy] - check when updating minecraft version
        this.poiManager.flush(chunk.getPos());
        if (!chunk.isUnsaved()) {
            return false;
        } else {
            chunk.setUnsaved(false);
            ChunkPos chunkPos = chunk.getPos();

            try {
                ChunkStatus chunkStatus = chunk.getStatus();
                if (chunkStatus.getChunkType() != ChunkStatus.ChunkType.LEVELCHUNK) {
                    if (this.isExistingChunkFull(chunkPos)) {
                        return false;
                    }

                    if (chunkStatus == ChunkStatus.EMPTY) {
                        boolean hasValidStart = false;
                        for (StructureStart start : chunk.getAllStarts().values()) {
                            if (start.isValid()) {
                                hasValidStart = true;
                                break;
                            }
                        }
                        if (!hasValidStart) return false;
                    }
                }

                final CompletableFuture<ChunkAccess> originalSavingFuture = holder.getChunkToSave();
                if (!originalSavingFuture.isDone()) {
                    originalSavingFuture.handleAsync((_unused, __unused) -> asyncSave(tacs, chunk, holder), this.mainThreadExecutor);
                    return false;
                }

                this.level.getProfiler().incrementCounter("chunkSave");
                // C2ME start - async serialization
                AsyncSerializationManager.Scope scope = new AsyncSerializationManager.Scope(chunk, level);

                fcg$trackSave(chunkLock.acquireLock(chunk.getPos()).toCompletableFuture().thenCompose(lockToken -> {
                    try {
                        return CompletableFuture.supplyAsync(() -> {
                                    scope.open();
                                    if (holder.getChunkToSave() != originalSavingFuture) {
                                        this.mainThreadExecutor.execute(() -> {
                                            chunk.setUnsaved(true);
                                            asyncSave(tacs, chunk, holder);
                                        });
                                        throw new TaskCancellationException();
                                    }
                                    AsyncSerializationManager.push(scope);
                                    try {
                                        return SerializerAccess.getSerializer().serialize(level, chunk);
                                    } finally {
                                        AsyncSerializationManager.pop(scope);
                                    }
                                }, GlobalExecutors.executor)
                                .thenCompose((either) -> {
                                    if (either.left().isPresent()) {
                                        final CompoundTag serialized = either.left().get();
                                        return ForgeChunkDataEvents.fireSave(this.level, chunk, serialized, this.mainThreadExecutor)
                                                .thenCompose(unused -> {
                                                    this.write(chunkPos, serialized);
                                                    return ChunkWriteCompletion.take();
                                                });
                                    } else {
                                        return ((IDirectStorage) ((IVersionedChunkStorage) this).getWorker()).setRawChunkData(chunkPos, either.right().get());
                                    }
                                })
                                .handle((unused, throwable) -> {
                                    lockToken.releaseLock();
                                    if (throwable != null) {
                                        Throwable actual = throwable;
                                        while (actual instanceof CompletionException e) actual = e.getCause();
                                        if (!(actual instanceof TaskCancellationException)) {
                                            LOGGER.error("Failed to save chunk {},{} asynchronously, falling back to sync saving", chunkPos.x, chunkPos.z, throwable);
                                            chunk.setUnsaved(true);
                                            final CompletableFuture<ChunkAccess> savingFuture = holder.getChunkToSave();
                                            if (savingFuture != originalSavingFuture) {
                                                savingFuture.handleAsync((_unused, __unused) -> save(chunk), this.mainThreadExecutor);
                                            } else {
                                                this.mainThreadExecutor.execute(() -> this.save(chunk));
                                            }
                                        }
                                    }
                                    return unused;
                                });
                    } catch (RuntimeException | Error e) {
                        lockToken.releaseLock();
                        throw e;
                    }
                }));
                this.markPosition(chunkPos, chunkStatus.getChunkType());
                // C2ME end
                return true;
            } catch (Exception var5) {
                LOGGER.error((String) "Failed to save chunk {},{}", (Object) chunkPos.x, chunkPos.z, var5);
                chunk.setUnsaved(true);
                return false;
            }
        }
    }

    @Unique
    private int fcg$deferDepth;

    @Unique
    private final Map<CompoundTag, List<Runnable>> fcg$deferredJobs = new IdentityHashMap<>();

    @Unique
    private final Map<ChunkPos, CompletableFuture<Void>> fcg$deferredWrites = new ConcurrentHashMap<>();

    @WrapOperation(method = "saveChunkIfNeeded", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z"))
    private boolean fcg$deferBlockStates(ChunkMap self, ChunkAccess chunk, Operation<Boolean> original) {
        this.fcg$deferDepth++;
        try {
            return original.call(self, chunk);
        } finally {
            if (--this.fcg$deferDepth == 0) this.fcg$deferredJobs.clear();
        }
    }

    @WrapOperation(method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/storage/ChunkSerializer;write(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;)Lnet/minecraft/nbt/CompoundTag;"))
    private CompoundTag fcg$serializeDeferred(ServerLevel level, ChunkAccess chunk, Operation<CompoundTag> original) {
        if (this.fcg$deferDepth == 0) return original.call(level, chunk);
        final DirectBlockStates.Deferred deferred = DirectBlockStates.deferFor(chunk);
        final CompoundTag tag;
        try {
            tag = original.call(level, chunk);
        } finally {
            DirectBlockStates.stopDeferring(deferred);
        }
        if (!deferred.jobs().isEmpty()) this.fcg$deferredJobs.put(tag, deferred.jobs());
        return tag;
    }

    @WrapOperation(method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;write(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/CompoundTag;)V"))
    private void fcg$writeDeferred(ChunkMap self, ChunkPos pos, CompoundTag tag, Operation<Void> original) {
        final List<Runnable> jobs = this.fcg$deferredJobs.remove(tag);
        if (jobs == null) {
            if (!this.fcg$deferredJobs.isEmpty()) {
                for (List<Runnable> unmatched : this.fcg$deferredJobs.values()) {
                    for (Runnable job : unmatched) job.run();
                }
                DirectBlockStates.fillPlaceholders(tag, this.fcg$deferredJobs.keySet());
                this.fcg$deferredJobs.clear();
            }
            final CompletableFuture<Void> pending = this.fcg$deferredWrites.get(pos);
            if (pending != null) this.mainThreadExecutor.managedBlock(pending::isDone);
            original.call(self, pos, tag);
            return;
        }
        final CompletableFuture<Void> done = this.chunkLock.acquireLock(pos).toCompletableFuture().thenCompose(lockToken -> {
            try {
                return CompletableFuture.runAsync(() -> {
                            for (Runnable job : jobs) job.run();
                        }, GlobalExecutors.executor)
                        .thenComposeAsync(unused -> {
                            original.call(self, pos, tag);
                            return ChunkWriteCompletion.take();
                        }, this.mainThreadExecutor)
                        .whenComplete((unused, throwable) -> {
                            lockToken.releaseLock();
                            if (throwable != null) LOGGER.error("Failed to save chunk {},{}", pos.x, pos.z, throwable);
                        });
            } catch (RuntimeException | Error e) {
                lockToken.releaseLock();
                throw e;
            }
        });
        this.fcg$deferredWrites.put(pos, done);
        done.whenComplete((unused, throwable) -> this.fcg$deferredWrites.remove(pos, done));
        fcg$trackSave(done);
    }

    @Override
    public void flushWorker() {
        final CompletableFuture<Void> future = CompletableFuture.allOf(saveFutures.toArray(new CompletableFuture[0]));
        this.mainThreadExecutor.managedBlock(future::isDone); // wait for serialization to complete
        super.flushWorker();
    }
}
