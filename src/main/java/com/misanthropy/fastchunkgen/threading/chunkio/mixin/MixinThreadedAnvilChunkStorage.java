package com.misanthropy.fastchunkgen.threading.chunkio.mixin;

import com.ibm.asyncutil.locks.AsyncNamedLock;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.misanthropy.fastchunkgen.base.common.GlobalExecutors;
import com.misanthropy.fastchunkgen.base.common.registry.SerializerAccess;
import com.misanthropy.fastchunkgen.base.common.util.SneakyThrow;
import com.misanthropy.fastchunkgen.opts.chunkio.common.DirectBlockStates;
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
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.IEventBus;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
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
    @Final
    private BlockableEventLoop<Runnable> mainThreadExecutor;

    @Shadow
    protected abstract boolean isExistingChunkFull(ChunkPos chunkPos);

    @Shadow
    private static boolean isChunkDataValid(CompoundTag nbtCompound) {
        throw new AbstractMethodError();
    }

    @Shadow protected abstract ChunkAccess createEmptyChunk(ChunkPos chunkPos);

    @Mutable
    @Shadow @Final private Long2ByteMap chunkTypeCache;

    @Shadow protected abstract CompoundTag upgradeChunkTag(CompoundTag nbt);

    private final AsyncNamedLock<ChunkPos> chunkLock = AsyncNamedLock.createFair();

    @Inject(method = "<init>", at = @At("RETURN"))
    private void onInit(CallbackInfo info) {
        this.chunkTypeCache = Long2ByteMaps.synchronize(this.chunkTypeCache);
    }

    /**
     * @author ishland
     * @reason async io and deserialization
     */
    @Overwrite
    private CompletableFuture<Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure>> scheduleChunkLoad(ChunkPos pos) {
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

        final CompletableFuture<Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure>> future = fcg$withChunkLock(pos, () -> readChunk(pos))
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

    private final Set<CompletableFuture<Void>> saveFutures = ConcurrentHashMap.newKeySet();

    @Unique
    private void fcg$trackSave(ChunkAccess chunk, CompletableFuture<Void> future) {
        saveFutures.add(future);
        future.whenComplete((unused, throwable) -> {
            if (throwable != null) {
                this.mainThreadExecutor.execute(() -> chunk.setUnsaved(true));
                LOGGER.error("Failed to save chunk {},{}", chunk.getPos().x, chunk.getPos().z, throwable);
            }
            saveFutures.remove(future);
        });
    }

    @Unique
    private <T> CompletableFuture<T> fcg$withChunkLock(ChunkPos pos, Supplier<CompletableFuture<T>> action) {
        return chunkLock.acquireLock(pos).toCompletableFuture().thenCompose(lockToken -> {
            CompletableFuture<T> future;
            try {
                future = action.get();
            } catch (Throwable t) {
                future = CompletableFuture.failedFuture(t);
            }
            return future.whenComplete((unused, throwable) -> lockToken.releaseLock());
        });
    }

    @Dynamic
    @Redirect(method = "m_202998_", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z"))
    // method: consumer in tryUnloadChunk
    private boolean asyncSave(ChunkMap tacs, ChunkAccess chunk) {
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

                this.level.getProfiler().incrementCounter("chunkSave");
                // C2ME start - async serialization
                final AsyncSerializationManager.Scope scope = new AsyncSerializationManager.Scope(chunk, this.level);
                fcg$trackSave(chunk, fcg$withChunkLock(chunkPos, () -> fcg$saveSnapshot(chunk, scope)));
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
    private CompletableFuture<Void> fcg$saveSnapshot(ChunkAccess chunk, AsyncSerializationManager.Scope scope) {
        final ChunkPos pos = chunk.getPos();
        return CompletableFuture.supplyAsync(() -> AsyncSerializationManager.runInScope(scope, () -> SerializerAccess.getSerializer().serialize(this.level, chunk)), GlobalExecutors.executor)
                .exceptionallyAsync(throwable -> {
                    LOGGER.error("Failed to save chunk {},{} asynchronously, falling back to sync saving", pos.x, pos.z, throwable);
                    return AsyncSerializationManager.runInScope(scope, () -> SerializerAccess.getSerializer().serialize(this.level, chunk));
                }, this.mainThreadExecutor)
                .thenCompose(serialized -> ForgeChunkDataEvents.fireSave(this.level, chunk, serialized.eventData(), this.mainThreadExecutor)
                        .thenRun(() -> serialized.store(this, pos)));
    }

    @WrapOperation(method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/storage/ChunkSerializer;write(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;)Lnet/minecraft/nbt/CompoundTag;"))
    private CompoundTag fcg$deferBlockStates(ServerLevel level, ChunkAccess chunk, Operation<CompoundTag> original, @Share("deferred") LocalRef<DirectBlockStates.Deferred> deferredRef) {
        final DirectBlockStates.Deferred deferred = DirectBlockStates.deferFor(chunk);
        deferredRef.set(deferred);
        try {
            return original.call(level, chunk);
        } finally {
            DirectBlockStates.stopDeferring(deferred);
        }
    }

    @WrapOperation(method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;write(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/CompoundTag;)V"))
    private void fcg$writeDeferred(ChunkMap self, ChunkPos pos, CompoundTag tag, Operation<Void> original, @Local(argsOnly = true) ChunkAccess chunk, @Share("deferred") LocalRef<DirectBlockStates.Deferred> deferredRef) {
        final DirectBlockStates.Deferred deferred = deferredRef.get();
        fcg$trackSave(chunk, fcg$withChunkLock(pos, () -> {
            final CompletableFuture<Void> encoded = deferred != null ? deferred.encodeInto(tag, GlobalExecutors.executor) : CompletableFuture.completedFuture(null);
            return encoded.thenCompose(unused -> {
                if (!this.mainThreadExecutor.isSameThread()) {
                    return CompletableFuture.runAsync(() -> original.call(self, pos, tag), this.mainThreadExecutor);
                }
                original.call(self, pos, tag);
                return CompletableFuture.completedFuture(null);
            });
        }));
    }

    @WrapOperation(method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z", at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z", remap = false), require = 0)
    private boolean fcg$surviveFailingListeners(IEventBus bus, Event event, Operation<Boolean> original) {
        return ForgeChunkDataEvents.postSafely(bus, event);
    }

    @Override
    public void flushWorker() {
        this.mainThreadExecutor.managedBlock(saveFutures::isEmpty); // wait for serialization to complete
        super.flushWorker();
    }
}
