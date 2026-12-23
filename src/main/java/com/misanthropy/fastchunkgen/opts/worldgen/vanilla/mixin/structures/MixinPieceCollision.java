package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.structures;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.ShortcutVerify;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import org.spongepowered.asm.mixin.Mixin;

import java.util.ArrayList;
import java.util.List;

@Mixin(StructurePiece.class)
public abstract class MixinPieceCollision {
    @WrapMethod(method = "findCollisionPiece")
    private static StructurePiece fcg$firstIntersection(List<StructurePiece> pieces, BoundingBox box, Operation<StructurePiece> original) {
        if (pieces.getClass() != ArrayList.class) return original.call(pieces, box);
        StructurePiece result = null;
        for (int i = 0, n = pieces.size(); i < n; i++) {
            StructurePiece piece = pieces.get(i);
            if (piece.getBoundingBox().intersects(box)) {
                result = piece;
                break;
            }
        }
        if (ShortcutVerify.ENABLED) {
            StructurePiece expected = original.call(pieces, box);
            ShortcutVerify.COLLISION.record(result == expected, box);
            return expected;
        }
        return result;
    }
}
