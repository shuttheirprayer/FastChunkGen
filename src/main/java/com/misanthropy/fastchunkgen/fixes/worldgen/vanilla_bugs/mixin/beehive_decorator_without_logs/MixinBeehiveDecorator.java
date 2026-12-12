package com.misanthropy.fastchunkgen.fixes.worldgen.vanilla_bugs.mixin.beehive_decorator_without_logs;

import net.minecraft.world.level.levelgen.feature.treedecorators.BeehiveDecorator;
import net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecorator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BeehiveDecorator.class)
public class MixinBeehiveDecorator {

    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void fastchunkgen$skipTreeWithoutLogs(TreeDecorator.Context context, CallbackInfo ci) {
        if (context.logs().isEmpty()) {
            context.random().nextFloat();
            ci.cancel();
        }
    }
}
