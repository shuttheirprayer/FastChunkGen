package com.misanthropy.fastchunkgen.opts.chunkio.common;

import com.misanthropy.fastchunkgen.base.common.util.Log;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common.ShortcutVerify;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public final class DirectBlockStates {

    private static final ThreadLocal<int[]> IDS = ThreadLocal.withInitial(() -> new int[PalettedContainer.Strategy.SECTION_STATES.size()]);

    private static final Map<BlockState, CompoundTag> STATE_TAGS = new ConcurrentHashMap<>();

    private static final ThreadLocal<Deferred> DEFERRED = new ThreadLocal<>();

    private static final AtomicLong ENCODED = new AtomicLong();
    private static volatile boolean off;

    private DirectBlockStates() {
    }

    public static boolean shouldCompare() {
        final long n = ENCODED.incrementAndGet();
        return n <= 200L || (n & 1023L) == 0L;
    }

    public static void switchOff() {
        if (!off) {
            off = true;
            Log.MAIN.error("Direct block state encoding switched off for this run: a section's encoded block palette differed from the vanilla codec's");
        }
    }

    private static CompoundTag stateTag(BlockState state) {
        final CompoundTag known = STATE_TAGS.get(state);
        if (known != null) return known;
        final CompoundTag made = frozen(NbtUtils.writeBlockState(state));
        final CompoundTag raced = STATE_TAGS.putIfAbsent(state, made);
        return raced == null ? made : raced;
    }

    private static CompoundTag frozen(CompoundTag tag) {
        final Map<String, Tag> entries = new HashMap<>();
        for (String key : tag.getAllKeys()) {
            final Tag value = tag.get(key);
            entries.put(key, value instanceof CompoundTag inner ? frozen(inner) : value);
        }
        return new CompoundTag(Collections.unmodifiableMap(entries));
    }

    public static boolean sameBlocks(CompoundTag a, CompoundTag b) {
        if (a.equals(b)) return true;
        final ListTag first = a.getList("palette", 10), second = b.getList("palette", 10);
        for (int i = 0; i < PalettedContainer.Strategy.SECTION_STATES.size(); i++) {
            if (!first.get(id(a, first.size(), i)).equals(second.get(id(b, second.size(), i)))) return false;
        }
        return true;
    }

    private static int id(CompoundTag tag, int entries, int index) {
        final int bits = PalettedContainer.Strategy.SECTION_STATES.calculateBitsForSerialization(Block.BLOCK_STATE_REGISTRY, entries);
        return bits == 0 ? 0 : new SimpleBitStorage(bits, PalettedContainer.Strategy.SECTION_STATES.size(), tag.getLongArray("data")).get(index);
    }

    public static CompoundTag encode(PalettedContainer<BlockState> container) {
        if (off || container.getClass() != PalettedContainer.class) return null;
        final int size = PalettedContainer.Strategy.SECTION_STATES.size();
        final int[] ids = IDS.get();
        final List<BlockState> values = new ArrayList<>();
        container.acquire();
        try {
            final PalettedContainer.Data<BlockState> data = container.data;
            final Palette<BlockState> palette = data.palette();
            if (data.storage() instanceof ZeroBitStorage) {
                values.add(palette.valueFor(0));
                return tagFor(values, ids, size);
            }
            if (data.storage() instanceof SimpleBitStorage storage && storage.getBits() == 4 && storage.getSize() == size) {
                final CompoundTag tag = nibbles(storage.getRaw(), palette, values);
                if (tag != null) return tag;
                values.clear();
            }
            data.storage().unpack(ids);
            final int[] remap = new int[palette.getSize()];
            Arrays.fill(remap, -1);
            final Map<BlockState, Integer> byValue = new IdentityHashMap<>();
            int lastOld = -1;
            int lastNew = -1;
            for (int i = 0; i < size; i++) {
                final int old = ids[i];
                if (old != lastOld) {
                    lastOld = old;
                    if (old < 0 || old >= remap.length) return null;
                    int mapped = remap[old];
                    if (mapped < 0) {
                        final BlockState value = palette.valueFor(old);
                        final Integer known = byValue.get(value);
                        if (known == null) {
                            mapped = values.size();
                            values.add(value);
                            byValue.put(value, mapped);
                        } else {
                            mapped = known;
                        }
                        remap[old] = mapped;
                    }
                    lastNew = mapped;
                }
                ids[i] = lastNew;
            }
        } finally {
            container.release();
        }
        return tagFor(values, ids, size);
    }

    private static CompoundTag nibbles(long[] raw, Palette<BlockState> palette, List<BlockState> values) {
        final int paletteSize = palette.getSize();
        if (paletteSize > 16) return null;
        final int[] pairs = new int[256];
        final long[] mapped = new long[raw.length];
        long lut = 0L;
        int seen = 0;
        for (int i = 0; i < raw.length; i++) {
            final long word = raw[i];
            long out = 0L;
            for (int shift = 0; shift < 64; shift += 8) {
                final int pair = (int) (word >>> shift) & 255;
                int known = pairs[pair];
                if (known == 0) {
                    for (int half = 0; half < 8; half += 4) {
                        final int old = pair >>> half & 15;
                        if ((seen & 1 << old) != 0) continue;
                        if (old >= paletteSize) return null;
                        final BlockState value = palette.valueFor(old);
                        if (values.contains(value)) return null;
                        seen |= 1 << old;
                        lut |= (long) values.size() << (old << 2);
                        values.add(value);
                    }
                    known = ((int) (lut >>> ((pair & 15) << 2) & 15L) | (int) (lut >>> ((pair >>> 4) << 2) & 15L) << 4) + 1;
                    pairs[pair] = known;
                }
                out |= (long) (known - 1) << shift;
            }
            mapped[i] = out;
        }
        final CompoundTag tag = paletteTag(values);
        final int bits = PalettedContainer.Strategy.SECTION_STATES.calculateBitsForSerialization(Block.BLOCK_STATE_REGISTRY, values.size());
        if (bits == 0) return tag;
        if (bits != 4) return null;
        tag.putLongArray("data", mapped);
        return tag;
    }

    private static CompoundTag paletteTag(List<BlockState> values) {
        final ListTag entries = new ListTag();
        for (BlockState value : values) entries.add(stateTag(value));
        final CompoundTag tag = new CompoundTag();
        tag.put("palette", entries);
        return tag;
    }

    private static CompoundTag tagFor(List<BlockState> values, int[] ids, int size) {
        final CompoundTag tag = paletteTag(values);
        final int bits = PalettedContainer.Strategy.SECTION_STATES.calculateBitsForSerialization(Block.BLOCK_STATE_REGISTRY, values.size());
        if (bits != 0) tag.putLongArray("data", new SimpleBitStorage(bits, size, ids).getRaw());
        return tag;
    }

    public static Tag encodeChecked(PalettedContainer<BlockState> container, Codec<PalettedContainer<BlockState>> codec) {
        final CompoundTag tag = encode(container);
        if (tag == null) return null;
        if (ShortcutVerify.ENABLED || shouldCompare()) {
            final Tag vanilla = vanilla(container, codec);
            final boolean same = vanilla instanceof CompoundTag && sameBlocks(tag, (CompoundTag) vanilla);
            if (ShortcutVerify.ENABLED) ShortcutVerify.BLOCK_STATES.record(same, vanilla);
            if (!same) {
                switchOff();
                return vanilla;
            }
        }
        return tag;
    }

    private static Tag vanilla(PalettedContainer<BlockState> container, Codec<PalettedContainer<BlockState>> codec) {
        return codec.encodeStart(NbtOps.INSTANCE, container).getOrThrow(false, Log.MAIN::error);
    }

    public static Deferred deferFor(ChunkAccess chunk) {
        final Deferred deferred = new Deferred(DEFERRED.get());
        for (LevelChunkSection section : chunk.getSections()) deferred.containers.add(section.getStates());
        DEFERRED.set(deferred);
        return deferred;
    }

    public static void stopDeferring(Deferred deferred) {
        if (deferred.previous == null) DEFERRED.remove();
        else DEFERRED.set(deferred.previous);
    }

    public static CompoundTag encodeLater(PalettedContainer<BlockState> container, Codec<PalettedContainer<BlockState>> codec) {
        final Deferred deferred = DEFERRED.get();
        if (deferred == null || off || container.getClass() != PalettedContainer.class || !deferred.containers.contains(container)) return null;
        final PalettedContainer<BlockState> copy;
        container.acquire();
        try {
            copy = container.copy();
        } finally {
            container.release();
        }
        final CompoundTag placeholder = new CompoundTag();
        deferred.jobs.add(() -> {
            Tag encoded = encodeChecked(copy, codec);
            if (encoded == null) encoded = vanilla(copy, codec);
            final CompoundTag filled = (CompoundTag) encoded;
            for (String key : filled.getAllKeys()) placeholder.put(key, filled.get(key));
        });
        return placeholder;
    }

    public static void fillPlaceholders(CompoundTag tag, Collection<CompoundTag> sources) {
        if (!tag.contains("sections", Tag.TAG_LIST)) return;
        final ListTag sections = tag.getList("sections", Tag.TAG_COMPOUND);
        for (int i = 0; i < sections.size(); i++) {
            final CompoundTag section = sections.getCompound(i);
            if (!section.contains("block_states", Tag.TAG_COMPOUND) || !section.getCompound("block_states").isEmpty()) continue;
            final CompoundTag filled = filledBlockStates(sources, section.getByte("Y"));
            if (filled != null) section.put("block_states", filled.copy());
        }
    }

    private static CompoundTag filledBlockStates(Collection<CompoundTag> sources, byte y) {
        for (CompoundTag source : sources) {
            final ListTag sections = source.getList("sections", Tag.TAG_COMPOUND);
            for (int i = 0; i < sections.size(); i++) {
                final CompoundTag section = sections.getCompound(i);
                if (section.getByte("Y") != y || !section.contains("block_states", Tag.TAG_COMPOUND)) continue;
                final CompoundTag states = section.getCompound("block_states");
                if (!states.isEmpty()) return states;
            }
        }
        return null;
    }

    public static final class Deferred {
        private final Deferred previous;
        private final Set<PalettedContainer<BlockState>> containers = Collections.newSetFromMap(new IdentityHashMap<>());
        private final List<Runnable> jobs = new ArrayList<>();

        private Deferred(Deferred previous) {
            this.previous = previous;
        }

        public List<Runnable> jobs() {
            return this.jobs;
        }
    }
}
