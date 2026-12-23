package com.misanthropy.fastchunkgen.base.mixin.theinterface;

import com.misanthropy.fastchunkgen.base.common.theinterface.IDirectStorage;
import com.misanthropy.fastchunkgen.base.common.util.RegionFileUtil;
import com.mojang.datafixers.util.Either;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

@Mixin(IOWorker.class)
public abstract class MixinStorageIoWorker implements IDirectStorage {

    @Shadow protected abstract <T> CompletableFuture<T> submitTask(Supplier<Either<T, Exception>> task);

    @Shadow @Final private Map<ChunkPos, IOWorker.PendingStore> pendingWrites;

    @Shadow @Final private RegionFileStorage storage;

    @Shadow @Final private static Logger LOGGER;

    @Override
    public CompletableFuture<Void> setRawChunkData(ChunkPos pos, byte[] data) {
        return this.submitTask(() -> {
            IOWorker.PendingStore result = this.pendingWrites.remove(pos);
            try {
                final RegionFile regionFile = RegionFileUtil.getRegionFile(this.storage, pos, true);
                try (final DataOutputStream out = regionFile.getChunkDataOutputStream(pos)) {
                    out.write(data);
                }
                if (result != null) result.result.complete(null);
            } catch (IOException e) {
                LOGGER.error("Failed to store chunk {}", pos, e);
                if (result != null) result.result.completeExceptionally(e);
                return Either.right(e);
            }
            return Either.left(null);
        });
    }

}
