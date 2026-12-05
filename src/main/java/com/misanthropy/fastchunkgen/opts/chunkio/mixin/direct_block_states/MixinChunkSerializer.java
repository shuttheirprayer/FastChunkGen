package com.misanthropy.fastchunkgen.opts.chunkio.mixin.direct_block_states;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.misanthropy.fastchunkgen.opts.chunkio.common.DirectBlockStates;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkSerializer.class)
public abstract class MixinChunkSerializer {

    @Shadow
    @Final
    private static Codec<PalettedContainer<BlockState>> BLOCK_STATE_CODEC;

    @SuppressWarnings({"unchecked", "rawtypes"})
    @WrapOperation(method = "write", at = @At(value = "INVOKE", target = "Lcom/mojang/serialization/Codec;encodeStart(Lcom/mojang/serialization/DynamicOps;Ljava/lang/Object;)Lcom/mojang/serialization/DataResult;", remap = false))
    private static DataResult fcg$directBlockStates(Codec codec, DynamicOps ops, Object value, Operation<DataResult> original) {
        if (codec == BLOCK_STATE_CODEC && ops == NbtOps.INSTANCE && value instanceof PalettedContainer<?> container) {
            final PalettedContainer<BlockState> states = (PalettedContainer<BlockState>) container;
            final CompoundTag later = DirectBlockStates.encodeLater(states, BLOCK_STATE_CODEC);
            if (later != null) return DataResult.success(later);
            final Tag tag = DirectBlockStates.encodeChecked(states, BLOCK_STATE_CODEC);
            if (tag != null) return DataResult.success(tag);
        }
        return original.call(codec, ops, value);
    }
}
