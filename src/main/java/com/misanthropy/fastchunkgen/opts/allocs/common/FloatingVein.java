package com.misanthropy.fastchunkgen.opts.allocs.common;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;

public final class FloatingVein {

    private static final Heightmap.Types GROUND = Heightmap.Types.OCEAN_FLOOR_WG;

    private FloatingVein() {
    }

    public static boolean isAboveGround(WorldGenLevel level, BlockPos origin, int size) {
        if (level.getClass() != WorldGenRegion.class) return false;
        final int radius = Mth.ceil(((float) size / 16.0F * 2.0F + 1.0F) / 2.0F);
        final int reach = Mth.ceil((float) size / 8.0F) + radius;
        final int bottom = origin.getY() - 2 - radius;
        final int minX = origin.getX() - reach, maxX = origin.getX() + reach;
        final int minZ = origin.getZ() - reach, maxZ = origin.getZ() + reach;
        for (int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++) {
            for (int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++) {
                final ChunkAccess chunk = level.getChunk(chunkX, chunkZ);
                if (chunk.getClass() != ProtoChunk.class) return false;
                final int fromX = Math.max(minX, chunkX << 4), toX = Math.min(maxX, (chunkX << 4) + 15);
                final int fromZ = Math.max(minZ, chunkZ << 4), toZ = Math.min(maxZ, (chunkZ << 4) + 15);
                if (bottom <= chunk.getHeight(GROUND, fromX, fromZ) + 1) return false;
                final Heightmap ground = chunk.getOrCreateHeightmapUnprimed(GROUND);
                for (int x = fromX; x <= toX; x++) {
                    for (int z = fromZ; z <= toZ; z++) {
                        if (bottom <= ground.getFirstAvailable(x & 15, z & 15)) return false;
                    }
                }
            }
        }
        return true;
    }
}
