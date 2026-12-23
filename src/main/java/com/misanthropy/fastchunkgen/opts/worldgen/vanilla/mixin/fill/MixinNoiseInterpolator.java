package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.fill;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.CellBounds;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(NoiseChunk.NoiseInterpolator.class)
public abstract class MixinNoiseInterpolator {

    @Shadow private double noise000;
    @Shadow private double noise001;
    @Shadow private double noise100;
    @Shadow private double noise101;
    @Shadow private double noise010;
    @Shadow private double noise011;
    @Shadow private double noise110;
    @Shadow private double noise111;

    @ModifyExpressionValue(method = "compute", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/levelgen/NoiseChunk$NoiseInterpolator;value:D", opcode = Opcodes.GETFIELD))
    private double fcg$lerpWhenRead(double value, @Local(argsOnly = true) DensityFunction.FunctionContext context) {
        return ((CellBounds.Cells) context).fcg$lerp(this.noise000, this.noise010, this.noise100, this.noise110, this.noise001, this.noise011, this.noise101, this.noise111);
    }

}
