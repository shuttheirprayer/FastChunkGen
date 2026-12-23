package com.misanthropy.fastchunkgen.rewrites.chunk_serializer.common;

import com.misanthropy.fastchunkgen.rewrites.chunk_serializer.common.utils.StringBytesConvertible;
import it.unimi.dsi.fastutil.longs.LongCollection;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;

public class NbtWriter {
    private static final VarHandle SHORTS = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.BIG_ENDIAN);
    private static final VarHandle INTS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.BIG_ENDIAN);
    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.BIG_ENDIAN);

    private static final int MAX_STRING_BYTES = 65535;
    private static final byte[] EMPTY_STRING = new byte[2];

    private final NbtWriterVisitor visitor = new NbtWriterVisitor(this);
    private byte[] buffer = new byte[1024 * 64];
    private int size = 0;

    private int claim(int bytes) {
        final int start = this.size;
        final int end = Math.addExact(start, bytes);
        if (end > this.buffer.length) this.buffer = Arrays.copyOf(this.buffer, Math.max(end, this.buffer.length << 1));
        this.size = end;
        return start;
    }

    private void putHeader(byte type, byte[] name) {
        final int start = this.claim(1 + name.length);
        this.buffer[start] = type;
        System.arraycopy(name, 0, this.buffer, start + 1, name.length);
    }

    public void start(byte type) {
        this.putByteEntry(type);
        //assert getOffset() == 1;
        if (type != Tag.TAG_END) {
            this.putShortEntry((short) 0);
            //assert getOffset() == 5;
        }
    }

    public void putByteEntry(byte value) {
        final int start = this.claim(1);
        this.buffer[start] = value;
    }

    public void putShortEntry(short value) {
        final int start = this.claim(2);
        SHORTS.set(this.buffer, start, value);
    }

    public void putIntEntry(int value) {
        final int start = this.claim(4);
        INTS.set(this.buffer, start, value);
    }

    public void putLongEntry(long value) {
        final int start = this.claim(8);
        LONGS.set(this.buffer, start, value);
    }

    public void putFloatEntry(float value) {
        this.putIntEntry(Float.floatToRawIntBits(value));
    }

    public void putDoubleEntry(double value) {
        this.putLongEntry(Double.doubleToRawLongBits(value));
    }

    public void putByteArrayEntry(byte[] value) {
        this.putIntEntry(value.length);
        this.putStringEntry(value);
    }

    public void putIntArrayEntry(int[] value) {
        this.putIntEntry(value.length);
        int index = this.claim(Math.multiplyExact(value.length, 4));
        for (int i : value) {
            INTS.set(this.buffer, index, i);
            index += 4;
        }
    }

    public void putLongArrayEntry(long[] value) {
        this.putIntEntry(value.length);
        int index = this.claim(Math.multiplyExact(value.length, 8));
        for (long l : value) {
            LONGS.set(this.buffer, index, l);
            index += 8;
        }
    }

    public void putStringEntry(byte[] s) {
        final int start = this.claim(s.length);
        System.arraycopy(s, 0, this.buffer, start, s.length);
    }

    public <T> void putRegistryEntry(Holder<T> registryEntry) {
        this.putStringEntry(getNameBytesFromRegistry(registryEntry));
    }

    public void putElementEntry(Tag data) {
        data.accept(this.visitor);
    }

    public void startFixedListEntry(int size, byte heldType) {
        this.putByteEntry(heldType);
        this.putIntEntry(size);
    }

    public void putBoolean(byte[] name, boolean value) {
        this.putByte(name, value ? (byte) 1 : 0);
    }

    public void putByte(byte[] name, byte value) {
        this.putHeader(Tag.TAG_BYTE, name);
        this.putByteEntry(value);
    }

    public void putInt(byte[] name, int value) {
        this.putHeader(Tag.TAG_INT, name);
        this.putIntEntry(value);
    }

    public void putString(byte[] name, byte[] value) {
        this.putHeader(Tag.TAG_STRING, name);
        this.putStringEntry(value);
    }

    public void startCompound(byte[] name) {
        this.putHeader(Tag.TAG_COMPOUND, name);
    }

    public void finishCompound() {
        this.putByteEntry(Tag.TAG_END);
    }

    public void putDoubles(byte[] name, double[] value) {
        this.startFixedList(name, value.length, Tag.TAG_DOUBLE);
        for (double d : value) {
            this.putDoubleEntry(d);
        }
    }

    public <T> void putRegistry(byte[] name, Registry<T> registry, T value) {
        this.putString(name, getNameBytesFromRegistry(registry, value));
    }

    public int startList(byte[] name, byte type) {
        this.putHeader(Tag.TAG_LIST, name);
        this.putByteEntry(type);
        return this.claim(4);
    }

    public void finishList(int sizeIndex, int listSize) {
        INTS.set(this.buffer, sizeIndex, listSize);
    }

    public void startFixedList(byte[] name, int size, byte type) {
        this.putHeader(Tag.TAG_LIST, name);
        this.startFixedListEntry(size, type);
    }

    public void putByteArray(byte[] name, byte[] value) {
        this.putHeader(Tag.TAG_BYTE_ARRAY, name);
        this.putByteArrayEntry(value);
    }

    public void putLongArray(byte[] name, long[] value) {
        this.putHeader(Tag.TAG_LONG_ARRAY, name);
        this.putLongArrayEntry(value);
    }

    public void putLongArray(byte[] name, LongCollection value) {
        this.putHeader(Tag.TAG_LONG_ARRAY, name);
        this.putIntEntry(value.size());
        for (LongIterator iterator = value.iterator(); iterator.hasNext(); ) {
            this.putLongEntry(iterator.nextLong());
        }
    }

    public void putElement(byte[] name, Tag data) {
        this.putHeader(data.getId(), name);
        this.putElementEntry(data);
    }

    public static byte @NotNull [] getAsciiStringBytes(String string) {
        final int length = string.length();
        byte[] res = new byte[length + 2];
        for (int i = 0; i < length; i++) {
            char c = string.charAt(i);
            if (c == 0 || c > 0x7f) {
                throw new IllegalArgumentException("String contains invalid characters");
            }
            res[i + 2] = (byte) c;
        }
        res[0] = (byte) (length >> 8);
        res[1] = (byte) (length);
        return res;
    }

    public static byte @NotNull [] getStringBytes(String string) {
        final int charCount = string.length();
        if (charCount > MAX_STRING_BYTES) return EMPTY_STRING;
        byte[] res = new byte[charCount * 3 + 2];
        int index = 2;
        for (int i = 0; i < charCount; i++) {
            char c = string.charAt(i);
            if (c >= '\u0001' && c <= '\u007f') {
                res[index++] = (byte) c;
            } else if (c <= '\u07ff') {
                res[index++] = (byte) (0xc0 | (0x1f & (c >> 6)));
                res[index++] = (byte) (0x80 | (0x3f & c));
            } else {
                res[index++] = (byte) (0xe0 | (0x0f & (c >> 12)));
                res[index++] = (byte) (0x80 | (0x3f & (c >> 6)));
                res[index++] = (byte) (0x80 | (0x3f & c));
            }
        }

        int length = index - 2;

        if (length > MAX_STRING_BYTES) return EMPTY_STRING;

        res[0] = (byte) (length >> 8);
        res[1] = (byte) (length);

        return Arrays.copyOf(res, index);
    }

    public static <T> byte @NotNull [] getNameBytesFromRegistry(Registry<T> registry, T value) {
        return getNameBytesFromId(registry.getKey(value));
    }

    public static <T> byte @NotNull [] getNameBytesFromRegistry(Holder<T> value) {
        return getNameBytesFromId(value.unwrapKey().get().location());
    }

    public static byte @NotNull [] getNameBytesFromId(ResourceLocation id) {
        if (id instanceof StringBytesConvertible stringBytesConvertible) {
            return stringBytesConvertible.getStringBytes();
        }
        return getAsciiStringBytes(id.toString());
    }

    public NbtWriterVisitor getVisitor() {
        return this.visitor;
    }

    public byte[] toByteArray() {
        return Arrays.copyOf(this.buffer, this.size);
    }
}
