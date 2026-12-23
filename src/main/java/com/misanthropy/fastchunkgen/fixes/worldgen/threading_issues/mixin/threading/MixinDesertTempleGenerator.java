package com.misanthropy.fastchunkgen.fixes.worldgen.threading_issues.mixin.threading;

import net.minecraft.world.level.levelgen.structure.structures.DesertPyramidPiece;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.concurrent.atomic.AtomicIntegerArray;

@Mixin(DesertPyramidPiece.class)
public abstract class MixinDesertTempleGenerator {

    private final AtomicIntegerArray hasPlacedChestAtomic = new AtomicIntegerArray(4);

    @Dynamic
    @SuppressWarnings({"InvalidInjectorMethodSignature", "RedundantSuppression"})
    @Redirect(method = "*", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/levelgen/structure/structures/DesertPyramidPiece;hasPlacedChest:[Z", opcode = Opcodes.GETFIELD, args = "array=set"))
    private void redirectSetHasPlacedChest(boolean[] array, int index, boolean value) {
        if (value) this.hasPlacedChestAtomic.set(index, 1);
    }

    @Dynamic
    @SuppressWarnings({"InvalidInjectorMethodSignature", "RedundantSuppression"})
    @Redirect(method = "*", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/levelgen/structure/structures/DesertPyramidPiece;hasPlacedChest:[Z", opcode = Opcodes.GETFIELD, args = "array=get"))
    private boolean redirectGetHasPlacedChest(boolean[] array, int index) {
        return this.hasPlacedChestAtomic.get(index) != 0;
    }

}
