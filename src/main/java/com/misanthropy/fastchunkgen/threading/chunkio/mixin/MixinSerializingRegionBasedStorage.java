package com.misanthropy.fastchunkgen.threading.chunkio.mixin;

import com.misanthropy.fastchunkgen.threading.chunkio.common.ISerializingRegionBasedStorage;
import com.mojang.serialization.DynamicOps;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Optional;

@Mixin(SectionStorage.class)
public abstract class MixinSerializingRegionBasedStorage implements ISerializingRegionBasedStorage {

    @Shadow
    protected abstract <T> void readColumn(ChunkPos pos, DynamicOps<T> dynamicOps, @Nullable T data);

    @Shadow @Nullable protected abstract Optional<?> get(long sectionPos);

    @Shadow @Final private RegistryAccess registryAccess;

    @Shadow @Final protected LevelHeightAccessor levelHeightAccessor;

    @Override
    public void update(ChunkPos pos, CompoundTag tag) {
        if (this.get(SectionPos.asLong(pos.x, this.levelHeightAccessor.getMinSection(), pos.z)) != null) return;
        this.readColumn(pos, RegistryOps.create(NbtOps.INSTANCE, this.registryAccess), tag);
    }

}
