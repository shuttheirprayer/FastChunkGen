package com.misanthropy.fastchunkgen.fixes.worldgen.threading_issues.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "superlord.prehistoricfauna.common.feature.trees.PFAbstractTreeFeature", remap = false)
public abstract class MixinPrehistoricFaunaTreeFeature {

    @WrapMethod(method = "m_142674_", require = 0)
    private boolean fastchunkgen$oneTreeAtATime(FeaturePlaceContext<?> context, Operation<Boolean> original) {
        synchronized (this) {
            return original.call(context);
        }
    }
}
