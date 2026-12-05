package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.Holder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Predicate;

@Mixin(targets = "net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource$1BiomeCondition")
public abstract class MixinBiomeCondition {

    @Unique private Holder<?> fcg$knownIn;
    @Unique private Holder<?> fcg$knownOut;

    @WrapOperation(method = "compute", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Holder;is(Ljava/util/function/Predicate;)Z"), require = 0)
    private boolean fcg$sameBiome(Holder<?> biome, Predicate<?> test, Operation<Boolean> original) {
        if (biome == this.fcg$knownIn) return true;
        if (biome == this.fcg$knownOut) return false;
        final boolean in = original.call(biome, test);
        if (in) this.fcg$knownIn = biome;
        else this.fcg$knownOut = biome;
        return in;
    }
}
