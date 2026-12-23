package com.misanthropy.fastchunkgen.threading.chunkio.common;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.ChunkDataEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.IEventListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

public class ForgeChunkDataEvents {

    private static final Logger LOGGER = LoggerFactory.getLogger("FastChunkGen Chunk Data Events");

    private static final int ATTEMPTS = 2;

    public static CompletableFuture<Void> fireSave(ServerLevel level, ChunkAccess chunk, CompoundTag tag, Executor mainThreadExecutor) {
        if (!Config.fireForgeChunkDataEvents) {
            return CompletableFuture.completedFuture(null);
        }
        final LevelAccessor levelAccessor = chunk.getWorldForge() != null ? chunk.getWorldForge() : level;
        final Runnable task = () -> postSafely(MinecraftForge.EVENT_BUS, new ChunkDataEvent.Save(chunk, levelAccessor, tag));
        if (Config.forgeChunkDataEventsOnMainThread) {
            return CompletableFuture.runAsync(task, mainThreadExecutor);
        }
        task.run();
        return CompletableFuture.completedFuture(null);
    }

    public static boolean postSafely(IEventBus bus, Event event) {
        return bus.post(event, ForgeChunkDataEvents::invokeSafely);
    }

    private static void invokeSafely(IEventListener listener, Event event) {
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                listener.invoke(event);
                return;
            } catch (Throwable t) {
                LOGGER.error("{} failed to add its data to chunk {}, attempt {} of {}", listener.listenerName(), ((ChunkDataEvent.Save) event).getChunk().getPos(), attempt, ATTEMPTS, t);
            }
        }
    }
}
