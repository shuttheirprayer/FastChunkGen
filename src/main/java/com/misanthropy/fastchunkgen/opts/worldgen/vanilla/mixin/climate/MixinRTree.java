package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.climate;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.FlatClimateTree;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.ShortcutVerify;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.ThreadLocalRandom;

@Mixin(targets = "net.minecraft.world.level.biome.Climate$RTree")
public abstract class MixinRTree {

    @Unique
    private static final Object FCG$UNSUPPORTED = new Object();

    @Shadow @Final private ThreadLocal<Object> lastResult;

    @Unique
    private volatile Object fcg$flat;

    @Inject(method = "search", at = @At("HEAD"), cancellable = true)
    private void fcg$flatSearch(Climate.TargetPoint target, @Coerce Object metric, CallbackInfoReturnable<Object> cir,
                                @Share("fcg$expected") LocalRef<Object> expected) {
        if (ShortcutVerify.CLIMATE.broken() || FlatClimateTree.failedMetric(metric)) return;
        Object flat = this.fcg$flat;
        if (flat == null) flat = this.fcg$buildFlat();
        if (flat == FCG$UNSUPPORTED) return;
        final FlatClimateTree tree = (FlatClimateTree) flat;
        final int found = tree.findIndex(target, tree.leafIndex(this.lastResult.get()));
        if (!ShortcutVerify.ENABLED && FlatClimateTree.trustedMetric(metric) && ThreadLocalRandom.current().nextInt(4096) != 0) {
            this.lastResult.set(tree.node(found));
            cir.setReturnValue(tree.value(found));
            return;
        }
        expected.set(tree.node(found));
    }

    @Inject(method = "search", at = @At("RETURN"))
    private void fcg$checkFlat(Climate.TargetPoint target, @Coerce Object metric, CallbackInfoReturnable<Object> cir,
                               @Share("fcg$expected") LocalRef<Object> expected) {
        final Object want = expected.get();
        if (want == null) return;
        final boolean same = this.lastResult.get() == want;
        if (ShortcutVerify.ENABLED) ShortcutVerify.CLIMATE.record(same, target);
        FlatClimateTree.checkedMetric(metric, same);
    }

    @Unique
    private synchronized Object fcg$buildFlat() {
        if (this.fcg$flat == null) {
            final FlatClimateTree tree = FlatClimateTree.buildTree(this);
            this.fcg$flat = tree == null ? FCG$UNSUPPORTED : tree;
        }
        return this.fcg$flat;
    }
}
