package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.density_function_identity;

import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.MappedHolders;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Map;

@Mixin(DensityFunctions.HolderHolder.class)
public abstract class MixinHolderHolder {

    @Shadow
    @Final
    private Holder<DensityFunction> function;

    /**
     * @author Misanthropy
     * @reason NoiseChunk unwraps the holder pair straight away, so map each holder once per NoiseChunk and skip the pair
     */
    @Overwrite
    public DensityFunction mapAll(DensityFunction.Visitor visitor) {
        if (visitor instanceof MappedHolders holders) {
            final Map<DensityFunction, DensityFunction> known = holders.fcg$mappedHolders();
            DensityFunction mapped = known.get((DensityFunction) (Object) this);
            if (mapped == null) {
                mapped = this.function.value().mapAll(visitor);
                known.put((DensityFunction) (Object) this, mapped);
            }
            return mapped;
        }
        DensityFunction mapped = this.function.value().mapAll(visitor);
        return visitor.apply(new DensityFunctions.HolderHolder(new Holder.Direct<>(mapped)));
    }

}
