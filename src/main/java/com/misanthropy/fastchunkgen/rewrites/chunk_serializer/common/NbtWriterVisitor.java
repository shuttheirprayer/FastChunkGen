package com.misanthropy.fastchunkgen.rewrites.chunk_serializer.common;

import com.misanthropy.fastchunkgen.base.mixin.access.INbtCompound;
import net.minecraft.nbt.*;

import java.util.Map;

public class NbtWriterVisitor implements TagVisitor {
    private final NbtWriter writer;

    public NbtWriterVisitor(NbtWriter writer) {
        this.writer = writer;
    }

    @Override
    public void visitString(StringTag element) {
        this.writer.putStringEntry(NbtWriter.getStringBytes(element.getAsString()));
    }

    @Override
    public void visitByte(ByteTag element) {
        this.writer.putByteEntry(element.getAsByte());
    }

    @Override
    public void visitShort(ShortTag element) {
        this.writer.putShortEntry(element.getAsShort());
    }

    @Override
    public void visitInt(IntTag element) {
        this.writer.putIntEntry(element.getAsInt());
    }

    @Override
    public void visitLong(LongTag element) {
        this.writer.putLongEntry(element.getAsLong());
    }

    @Override
    public void visitFloat(FloatTag element) {
        this.writer.putFloatEntry(element.getAsFloat());
    }

    @Override
    public void visitDouble(DoubleTag element) {
        this.writer.putDoubleEntry(element.getAsDouble());
    }

    @Override
    public void visitByteArray(ByteArrayTag element) {
        this.writer.putByteArrayEntry(element.getAsByteArray());
    }

    @Override
    public void visitIntArray(IntArrayTag element) {
        this.writer.putIntArrayEntry(element.getAsIntArray());
    }

    @Override
    public void visitLongArray(LongArrayTag element) {
        this.writer.putLongArrayEntry(element.getAsLongArray());
    }

    @Override
    public void visitList(ListTag element) {
        this.writer.startFixedListEntry(element.size(), element.getElementType());
        for (Tag elementBase : element) {
            elementBase.accept(this);
        }
    }

    @Override
    public void visitCompound(CompoundTag compound) {
        for (Map.Entry<String, Tag> entry : ((INbtCompound) (Object) compound).invokeToMap().entrySet()) {
            this.writer.putElement(NbtWriter.getStringBytes(entry.getKey()), entry.getValue());
        }
        this.writer.finishCompound();
    }

    @Override
    public void visitEnd(EndTag element) {
        throw new IllegalArgumentException("Cannot visit null element");
    }
}
