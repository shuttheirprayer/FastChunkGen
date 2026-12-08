package com.misanthropy.fastchunkgen.base.mixin.scheduler;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.misanthropy.fastchunkgen.base.common.scheduler.IVanillaChunkManager;
import com.misanthropy.fastchunkgen.base.common.scheduler.SchedulingManager;
import com.misanthropy.fastchunkgen.base.mixin.access.IThreadedAnvilChunkStorage;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.DistanceManager;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(DistanceManager.class)
public class MixinDistanceManager {

    @WrapMethod(method = "runAllUpdates")
    private boolean batchPriorityUpdates(ChunkMap chunkMap, Operation<Boolean> original) {
        if (!((IThreadedAnvilChunkStorage) chunkMap).getWorld().getServer().isSameThread()) {
            return original.call(chunkMap);
        }
        final SchedulingManager schedulingManager = ((IVanillaChunkManager) chunkMap).fcg$getSchedulingManager();
        schedulingManager.beginLevelBatch();
        try {
            return original.call(chunkMap);
        } finally {
            schedulingManager.endLevelBatch();
        }
    }

}
