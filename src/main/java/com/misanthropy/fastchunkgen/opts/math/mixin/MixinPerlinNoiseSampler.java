package com.misanthropy.fastchunkgen.opts.math.mixin;

import com.misanthropy.fastchunkgen.opts.math.common.Gradients;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import org.spongepowered.asm.mixin.*;

@Mixin(value = ImprovedNoise.class, priority = 1090)
public abstract class MixinPerlinNoiseSampler {

    @Shadow @Final private byte[] p;
    @Shadow @Final public double xo;
    @Shadow @Final public double yo;
    @Shadow @Final public double zo;

    /**
     * @author Misanthropy
     * @reason faster floor
     */
    @Overwrite
    public double noise(double x, double y, double z, double yScale, double yMax) {
        final double shiftedX = x + this.xo;
        final double shiftedY = y + this.yo;
        final double shiftedZ = z + this.zo;
        final int sectionX = fcg$floor(shiftedX);
        final int sectionY = fcg$floor(shiftedY);
        final int sectionZ = fcg$floor(shiftedZ);
        final double localX = shiftedX - (double) sectionX;
        final double localY = shiftedY - (double) sectionY;
        final double localZ = shiftedZ - (double) sectionZ;
        final double yFloor;
        if (yScale != 0.0D) {
            final double clampedY = yMax >= 0.0D && yMax < localY ? yMax : localY;
            yFloor = (double) fcg$floor(clampedY / yScale + (double) 1.0E-7F) * yScale;
        } else {
            yFloor = 0.0D;
        }
        return this.sampleAndLerp(sectionX, sectionY, sectionZ, localX, localY - yFloor, localZ, localY);
    }

    @Unique
    private static int fcg$floor(double value) {
        return value < -2147483648.0D ? Integer.MAX_VALUE : (int) Math.floor(value);
    }

    /**
     * @author ishland
     * @reason inline math and remove frequent type conversions and redundant ops
     */
    @Overwrite
    private double sampleAndLerp(int gridX, int gridY, int gridZ, double x, double y, double z, double smoothY) {
        // TODO [VanillaCopy] but optimized
        final byte[] p = this.p;
        final int west = (p[gridX & 255] & 255) + gridY;
        final int east = (p[gridX + 1 & 255] & 255) + gridY;
        final int westLow = (p[west & 255] & 255) + gridZ;
        final int eastLow = (p[east & 255] & 255) + gridZ;
        final int westHigh = (p[west + 1 & 255] & 255) + gridZ;
        final int eastHigh = (p[east + 1 & 255] & 255) + gridZ;
        return Mth.lerp3(Mth.smoothstep(x), Mth.smoothstep(smoothY), Mth.smoothstep(z),
                Gradients.dot(p[westLow & 255], x, y, z),
                Gradients.dot(p[eastLow & 255], x - 1.0D, y, z),
                Gradients.dot(p[westHigh & 255], x, y - 1.0D, z),
                Gradients.dot(p[eastHigh & 255], x - 1.0D, y - 1.0D, z),
                Gradients.dot(p[westLow + 1 & 255], x, y, z - 1.0D),
                Gradients.dot(p[eastLow + 1 & 255], x - 1.0D, y, z - 1.0D),
                Gradients.dot(p[westHigh + 1 & 255], x, y - 1.0D, z - 1.0D),
                Gradients.dot(p[eastHigh + 1 & 255], x - 1.0D, y - 1.0D, z - 1.0D));
    }

}
