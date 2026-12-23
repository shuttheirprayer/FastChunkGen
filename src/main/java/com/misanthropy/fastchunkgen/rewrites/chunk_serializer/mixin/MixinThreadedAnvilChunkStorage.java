package com.misanthropy.fastchunkgen.rewrites.chunk_serializer.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.misanthropy.fastchunkgen.rewrites.chunk_serializer.common.GcFreeChunk;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkMap.class)
public abstract class MixinThreadedAnvilChunkStorage {

    @WrapOperation(method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/storage/ChunkSerializer;write(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;)Lnet/minecraft/nbt/CompoundTag;"))
    private CompoundTag fcg$serializeGcFree(ServerLevel level, ChunkAccess chunk, Operation<CompoundTag> original, @Share("serialized") LocalRef<GcFreeChunk> serialized) {
        // NbtCompound nbtCompound = ChunkSerializer.serialize(this.world, chunk);
        serialized.set(GcFreeChunk.serialize(level, chunk));
        return serialized.get().eventData();
    }

    @WrapOperation(method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;write(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/CompoundTag;)V"))
    private void fcg$storeGcFree(ChunkMap self, ChunkPos pos, CompoundTag tag, Operation<Void> original, @Share("serialized") LocalRef<GcFreeChunk> serialized) {
        // this.setNbt(chunkPos, nbtCompound);
        // temp fix, idk,
//            var storageWorker = (StorageIoWorkerAccessor) this.getIoWorker();
//            var storage = (RegionBasedStorageAccessor) (Object) storageWorker.getStorage();
//            storageWorker.invokeRun(() -> {
//                try {
//                    DataOutputStream chunkOutputStream = storage.invokeGetRegionFile(chunkPos).getChunkOutputStream(chunkPos);
//                    chunkOutputStream.write(nbtWriter.toByteArray());
//                    chunkOutputStream.close();
//                    nbtWriter.release();
//                    return Either.left((Void) null);
//                } catch (Exception t) {
//                    return Either.right(t);
//                }
//            });
        serialized.get().store(self, pos);
    }

}
