package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.structures;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.ShortcutVerify;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.SpreadRegions;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.Optional;

@Mixin(RandomSpreadStructurePlacement.class)
public abstract class MixinRandomSpread extends StructurePlacement {
    @Shadow @Final private int spacing;
    @Shadow @Final private int separation;
    @Shadow @Final private RandomSpreadType spreadType;
    @Unique private final SpreadRegions fcg$regions = new SpreadRegions();

    protected MixinRandomSpread(Vec3i offset, FrequencyReductionMethod method, float frequency, int salt, Optional<ExclusionZone> zone) {
        super(offset, method, frequency, salt, zone);
    }

    @WrapMethod(method = "getPotentialStructureChunk")
    private ChunkPos fcg$candidate(long seed, int x, int z, Operation<ChunkPos> original) {
        if (((Object) this).getClass() != RandomSpreadStructurePlacement.class || spacing <= 1) {
            return original.call(seed, x, z);
        }
        ChunkPos result = fcg$regions.candidate(seed, x, z, spacing, separation, salt(), spreadType);
        if (ShortcutVerify.ENABLED) {
            ChunkPos expected = original.call(seed, x, z);
            ShortcutVerify.SPREAD.record(expected.equals(result), result);
            return expected;
        }
        return result;
    }
}
