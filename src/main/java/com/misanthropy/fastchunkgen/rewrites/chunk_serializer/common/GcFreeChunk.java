package com.misanthropy.fastchunkgen.rewrites.chunk_serializer.common;

import com.misanthropy.fastchunkgen.base.common.registry.SerializerAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.storage.ChunkStorage;

public record GcFreeChunk(NbtWriter writer, CompoundTag eventData) implements SerializerAccess.SerializedChunk {

    public static GcFreeChunk serialize(ServerLevel level, ChunkAccess chunk) {
        final CompoundTag header = NbtUtils.addCurrentDataVersion(new CompoundTag());
        header.putInt("xPos", chunk.getPos().x);
        header.putInt("yPos", chunk.getMinSection());
        header.putInt("zPos", chunk.getPos().z);
        header.putLong("LastUpdate", level.getGameTime());
        header.putLong("InhabitedTime", chunk.getInhabitedTime());
        header.putString("Status", chunk.getStatus().toString());
        final NbtWriter writer = new NbtWriter();
        writer.start(Tag.TAG_COMPOUND);
        ChunkDataSerializer.write(level, chunk, writer);
        return new GcFreeChunk(writer, header);
    }

    @Override
    public void store(ChunkStorage storage, ChunkPos pos) {
        this.writer.getVisitor().visitCompound(this.eventData);
        SerializerAccess.SerializedChunk.right(this.writer.toByteArray()).store(storage, pos);
    }

}
