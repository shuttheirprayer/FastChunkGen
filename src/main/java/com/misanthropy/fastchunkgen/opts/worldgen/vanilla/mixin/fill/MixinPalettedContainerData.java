package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.fill;

import net.minecraft.util.BitStorage;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.SingleValuePalette;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PalettedContainer.Data.class)
public abstract class MixinPalettedContainerData<T> {

    @Shadow @Final private BitStorage storage;
    @Shadow @Final private Palette<T> palette;

    @Inject(method = "copyFrom", at = @At("HEAD"), cancellable = true)
    private void fcg$copySingleValue(Palette<T> from, BitStorage fromStorage, CallbackInfo ci) {
        if (!(from instanceof SingleValuePalette<T>) || !(fromStorage instanceof ZeroBitStorage)) return;
        final int size = fromStorage.getSize();
        if (size <= 0 || size != this.storage.getSize()) return;
        if (this.palette.idFor(from.valueFor(0)) != 0) return;
        for (long word : this.storage.getRaw()) {
            if (word != 0L) return;
        }
        ci.cancel();
    }
}
