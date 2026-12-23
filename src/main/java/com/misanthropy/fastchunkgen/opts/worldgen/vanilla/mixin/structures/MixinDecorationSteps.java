package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.structures;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.ShortcutVerify;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.StructureSteps;
import net.minecraft.core.Registry;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.Map;
import java.util.stream.Collector;
import java.util.stream.Stream;

@Mixin(ChunkGenerator.class)
public abstract class MixinDecorationSteps {
    @Unique private volatile StructureSteps fcg$steps;

    @WrapOperation(method = "applyBiomeDecoration", require = 0, at = @At(value = "INVOKE",
            target = "Ljava/util/stream/Stream;collect(Ljava/util/stream/Collector;)Ljava/lang/Object;", ordinal = 0))
    private Object fcg$groupStructures(Stream<Structure> stream, Collector<?, ?, ?> collector,
                                       Operation<Map<Integer, List<Structure>>> original,
                                       @Local(ordinal = 0) Registry<Structure> registry) {
        if (ShortcutVerify.STEPS.broken()) return original.call(stream, collector);
        StructureSteps cached = fcg$steps;
        if (cached == null || cached.registry() != registry || cached.size() != registry.size()) {
            cached = StructureSteps.freeze(registry, original.call(stream, collector));
            fcg$steps = cached;
        } else if (ShortcutVerify.due()) {
            Map<Integer, List<Structure>> expected = original.call(stream, collector);
            ShortcutVerify.STEPS.check(expected.equals(cached.groups()), registry.key());
            return expected;
        }
        return cached.groups();
    }
}
