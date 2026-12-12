package com.misanthropy.fastchunkgen.fixes.worldgen.threading_issues.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = "twilightforest.world.components.structures.TFMaze", remap = false)
public abstract class MixinTFMaze {

    @Shadow
    @Final
    public RandomSource rand;

    @WrapMethod(method = "shouldTorch", require = 0)
    private boolean fastchunkgen$torchOneAtATime(int x, int z, Operation<Boolean> original) {
        synchronized (this.rand) {
            return original.call(x, z);
        }
    }

    @WrapMethod(method = "shouldTree", require = 0)
    private boolean fastchunkgen$treeOneAtATime(int x, int z, Operation<Boolean> original) {
        synchronized (this.rand) {
            return original.call(x, z);
        }
    }
}
