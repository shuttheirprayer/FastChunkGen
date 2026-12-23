package com.misanthropy.fastchunkgen.threading.chunkio.common;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

public class AsyncSerializationManager {

    private static final Logger LOGGER = LoggerFactory.getLogger("FastChunkGen Async Serialization Manager");

    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    private static final LightLayer[] LIGHT_LAYERS = LightLayer.values();

    public static <T> T runInScope(Scope scope, Supplier<T> action) {
        final Scope outer = CURRENT.get();
        CURRENT.set(scope);
        try {
            return action.get();
        } finally {
            CURRENT.set(outer);
        }
    }

    public static Scope getScope(ChunkPos pos) {
        final Scope scope = CURRENT.get();
        if (pos == null) return scope;
        if (scope != null) {
            if (scope.pos.equals(pos))
                return scope;
            LOGGER.error("Scope position mismatch! Expected: {} but got {}. This will impact stability. Incompatible mods?", scope.pos, pos, new Throwable());
        }
        return null;
    }

    public static Set<BlockPos> blockEntityPositions(ChunkAccess chunk) {
        final Scope scope = getScope(chunk.getPos());
        return scope != null ? scope.blockEntityPositions : chunk.getBlockEntitiesPos();
    }

    @Nullable
    public static CompoundTag blockEntityNbt(ChunkAccess chunk, BlockPos pos) {
        final Scope scope = getScope(chunk.getPos());
        return scope != null ? scope.blockEntityNbts.get(pos) : chunk.getBlockEntityNbtForSaving(pos);
    }

    @Nullable
    @SuppressWarnings("deprecation")
    public static CompoundTag capabilities(LevelChunk chunk) {
        final Scope scope = getScope(chunk.getPos());
        return scope != null ? scope.capabilities : chunk.writeCapsToNBT();
    }

    public static LayerLightEventListener lightListener(LevelLightEngine lightEngine, LightLayer layer) {
        final Scope scope = getScope(null);
        return scope != null ? scope.lighting.get(layer) : lightEngine.getLayerListener(layer);
    }

    public static class Scope {
        private final ChunkPos pos;
        private final Map<LightLayer, LayerLightEventListener> lighting = new EnumMap<>(LightLayer.class);
        public final Set<BlockPos> blockEntityPositions;
        public final Map<BlockPos, CompoundTag> blockEntityNbts;
        @Nullable
        private final CompoundTag capabilities;

        public Scope(ChunkAccess chunk, ServerLevel world) {
            this.pos = chunk.getPos();
            for (LightLayer layer : LIGHT_LAYERS) {
                this.lighting.put(layer, new CachedLightingView(world.getLightEngine(), this.pos, layer));
            }
            this.blockEntityPositions = chunk.getBlockEntitiesPos();
            this.blockEntityNbts = new Object2ObjectOpenHashMap<>(this.blockEntityPositions.size());
            for (BlockPos blockPos : this.blockEntityPositions) {
                final CompoundTag nbt = saveBlockEntity(chunk, blockPos);
                if (nbt != null) this.blockEntityNbts.put(blockPos, nbt);
            }
            this.capabilities = chunk instanceof LevelChunk levelChunk ? saveCapabilities(levelChunk) : null;
        }

        @Nullable
        private static CompoundTag saveBlockEntity(ChunkAccess chunk, BlockPos pos) {
            try {
                return chunk.getBlockEntityNbtForSaving(pos);
            } catch (Throwable t) {
                LOGGER.error("Failed to save the block entity at {} in chunk {}, it will not persist", pos, chunk.getPos(), t);
                return null;
            }
        }

        @Nullable
        @SuppressWarnings("deprecation")
        private static CompoundTag saveCapabilities(LevelChunk chunk) {
            try {
                return chunk.writeCapsToNBT();
            } catch (Throwable t) {
                LOGGER.error("Failed to save the capabilities of chunk {}, they will not persist", chunk.getPos(), t);
                return null;
            }
        }

        private static final class CachedLightingView implements LayerLightEventListener {

            private static final DataLayer EMPTY = new DataLayer();

            private final int minSection;
            private final DataLayer[] layers;

            CachedLightingView(LevelLightEngine provider, ChunkPos pos, LightLayer type) {
                final LayerLightEventListener listener = provider.getLayerListener(type);
                this.minSection = provider.getMinLightSection();
                this.layers = new DataLayer[provider.getMaxLightSection() - this.minSection];
                for (int i = 0; i < this.layers.length; i++) {
                    final DataLayer lighting = listener.getDataLayerData(SectionPos.of(pos, this.minSection + i));
                    this.layers[i] = lighting != null ? lighting.copy() : null;
                }
            }

            @Override
            public void checkBlock(BlockPos blockPos) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean hasLightWork() {
                throw new UnsupportedOperationException();
            }

            @Override
            public int runLightUpdates() {
                throw new UnsupportedOperationException();
            }

            @Override
            public void updateSectionStatus(SectionPos pos, boolean notReady) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void setLightEnabled(ChunkPos chunkPos, boolean bl) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void propagateLightSources(ChunkPos chunkPos) {
                throw new UnsupportedOperationException();
            }

            @NotNull
            @Override
            public DataLayer getDataLayerData(SectionPos pos) {
                final int index = pos.y() - this.minSection;
                return index >= 0 && index < this.layers.length ? this.layers[index] : EMPTY;
            }

            @Override
            public int getLightValue(BlockPos pos) {
                throw new UnsupportedOperationException();
            }
        }
    }

}
