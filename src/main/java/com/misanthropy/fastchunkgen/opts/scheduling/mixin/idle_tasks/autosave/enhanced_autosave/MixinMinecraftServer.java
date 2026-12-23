package com.misanthropy.fastchunkgen.opts.scheduling.mixin.idle_tasks.autosave.enhanced_autosave;

import com.misanthropy.fastchunkgen.opts.scheduling.common.idle_tasks.IThreadedAnvilChunkStorage;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.thread.ReentrantBlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(MinecraftServer.class)
public abstract class MixinMinecraftServer extends ReentrantBlockableEventLoop<TickTask> {

    @Shadow protected abstract boolean haveTime();

    @Shadow public abstract Iterable<ServerLevel> getAllLevels();

    @Shadow protected long nextTickTime;

    @Shadow private int tickCount;

    @Unique
    private int lastLateAutoSave = -1;

    public MixinMinecraftServer(String string) {
        super(string);
    }

    /**
     * @author ishland
     * @reason improve task execution when waiting for next tick
     */
    @Overwrite
    private boolean pollTaskInternal() {
        if (super.pollTask()) {
            return true;
        } else {
            boolean hasWork = false;
            if (this.haveTime()) {
                for(ServerLevel serverWorld : this.getAllLevels()) {
                    if (serverWorld.getChunkSource().pollTask()) hasWork = true;
                }
            }

            if (!hasWork && this.fcg$canAutoSave()) {
                for (ServerLevel serverWorld : this.getAllLevels()) {
                    if (((IThreadedAnvilChunkStorage) serverWorld.getChunkSource().chunkMap).runOneChunkAutoSave()) hasWork = true;
                }
            }

            return hasWork;
        }
    }

    @Unique
    private boolean fcg$canAutoSave() {
        if (Util.getMillis() < this.nextTickTime) return true;
        if (this.lastLateAutoSave == this.tickCount) return false;
        this.lastLateAutoSave = this.tickCount;
        return true;
    }

}
