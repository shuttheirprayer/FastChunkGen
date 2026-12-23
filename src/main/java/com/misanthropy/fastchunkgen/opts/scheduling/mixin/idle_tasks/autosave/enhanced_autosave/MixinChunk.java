package com.misanthropy.fastchunkgen.opts.scheduling.mixin.idle_tasks.autosave.enhanced_autosave;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.misanthropy.fastchunkgen.opts.scheduling.common.idle_tasks.IThreadedAnvilChunkStorage;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkAccess.class)
public abstract class MixinChunk {

    @Shadow protected volatile boolean unsaved;

    @WrapOperation(method = "*", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;unsaved:Z", opcode = Opcodes.PUTFIELD))
    private void onSetShouldSave(ChunkAccess chunk, boolean unsaved, Operation<Void> original) {
        final boolean becomesDirty = unsaved && !this.unsaved;
        original.call(chunk, unsaved);
        if (becomesDirty) IThreadedAnvilChunkStorage.enqueue(chunk);
    }

}
