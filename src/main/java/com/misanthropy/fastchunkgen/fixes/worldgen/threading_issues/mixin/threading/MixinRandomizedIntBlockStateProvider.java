package com.misanthropy.fastchunkgen.fixes.worldgen.threading_issues.mixin.threading;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.levelgen.feature.stateproviders.RandomizedIntStateProvider;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(RandomizedIntStateProvider.class)
public class MixinRandomizedIntBlockStateProvider {

    @WrapOperation(method = "getState", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/levelgen/feature/stateproviders/RandomizedIntStateProvider;property:Lnet/minecraft/world/level/block/state/properties/IntegerProperty;", opcode = Opcodes.GETFIELD))
    private IntegerProperty fcg$readOnce(RandomizedIntStateProvider provider, Operation<IntegerProperty> original, @Share("fcg$property") LocalRef<IntegerProperty> own) {
        IntegerProperty property = own.get();
        if (property == null) {
            property = original.call(provider);
            own.set(property);
        }
        return property;
    }

    @WrapOperation(method = "getState", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/levelgen/feature/stateproviders/RandomizedIntStateProvider;property:Lnet/minecraft/world/level/block/state/properties/IntegerProperty;", opcode = Opcodes.PUTFIELD))
    private void fcg$keepOwn(RandomizedIntStateProvider provider, IntegerProperty value, Operation<Void> original, @Share("fcg$property") LocalRef<IntegerProperty> own) {
        own.set(value);
        original.call(provider, value);
    }

}
