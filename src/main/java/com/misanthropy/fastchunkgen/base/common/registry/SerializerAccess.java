package com.misanthropy.fastchunkgen.base.common.registry;

import com.misanthropy.fastchunkgen.base.common.theinterface.IDirectStorage;
import com.misanthropy.fastchunkgen.base.mixin.access.IVersionedChunkStorage;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.chunk.storage.ChunkStorage;

/**
 * Only used for c2me-threading-chunkio
 */
public class SerializerAccess {

    private final static Serializer VANILLA = (world, chunk) -> new VanillaChunk(ChunkSerializer.write(world, chunk));

    private static Serializer activeSerializer = null;

    public static void registerSerializer(Serializer serializer) {
        if (serializer == null) {
            throw new NullPointerException("serializer");
        } else if (activeSerializer != null) {
            throw new IllegalStateException("Serializer already registered");
        } else {
            activeSerializer = serializer;
        }
    }

    public static Serializer getSerializer() {
        return activeSerializer == null ? VANILLA : activeSerializer;
    }

    public interface Serializer {

        SerializedChunk serialize(ServerLevel world, ChunkAccess chunk);

    }

    public interface SerializedChunk {

        static SerializedChunk right(Object bytes) {
            return new RawChunk(new CompoundTag(), (byte[]) bytes);
        }

        CompoundTag eventData();

        void store(ChunkStorage storage, ChunkPos pos);

    }

    private record VanillaChunk(CompoundTag eventData) implements SerializedChunk {

        @Override
        public void store(ChunkStorage storage, ChunkPos pos) {
            storage.write(pos, this.eventData);
        }

    }

    private record RawChunk(CompoundTag eventData, byte[] bytes) implements SerializedChunk {

        @Override
        public void store(ChunkStorage storage, ChunkPos pos) {
            ((IDirectStorage) ((IVersionedChunkStorage) storage).getWorker()).setRawChunkData(pos, this.bytes);
        }

    }

}
