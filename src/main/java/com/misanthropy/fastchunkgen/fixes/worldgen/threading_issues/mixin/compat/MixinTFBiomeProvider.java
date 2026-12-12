package com.misanthropy.fastchunkgen.fixes.worldgen.threading_issues.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "twilightforest.world.components.biomesources.TFBiomeProvider", remap = false)
public abstract class MixinTFBiomeProvider {

    @WrapMethod(method = "m_203407_", require = 0)
    private Holder<Biome> fastchunkgen$noiseBiomeOneAtATime(int x, int y, int z, Climate.Sampler sampler, Operation<Holder<Biome>> original) {
        synchronized (this) {
            return original.call(x, y, z, sampler);
        }
    }

    @WrapMethod(method = "getBiomeDepth(II)F", require = 0)
    private float fastchunkgen$depthOneAtATime(int x, int z, Operation<Float> original) {
        synchronized (this) {
            return original.call(x, z);
        }
    }

    @WrapMethod(method = "getTerrainColumn(II)Ljava/util/Optional;", require = 0)
    private Optional<?> fastchunkgen$columnOneAtATime(int x, int z, Operation<Optional<?>> original) {
        synchronized (this) {
            return original.call(x, z);
        }
    }
}
