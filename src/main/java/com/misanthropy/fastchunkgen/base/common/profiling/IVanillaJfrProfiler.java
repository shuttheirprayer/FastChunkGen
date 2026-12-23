package com.misanthropy.fastchunkgen.base.common.profiling;

import net.minecraft.resources.ResourceKey;
import net.minecraft.util.profiling.jfr.callback.ProfiledDuration;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkStatus;

public interface IVanillaJfrProfiler {

    public ProfiledDuration startChunkLoadSchedule(ChunkPos chunkPos, ResourceKey<Level> world, ChunkStatus targetStatus);

}
