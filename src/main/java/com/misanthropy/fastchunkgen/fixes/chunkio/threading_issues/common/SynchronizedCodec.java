package com.misanthropy.fastchunkgen.fixes.chunkio.threading_issues.common;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;

public record SynchronizedCodec<A>(Codec<A> delegate) implements Codec<A> {

    @Override
    public synchronized <T> DataResult<Pair<A, T>> decode(DynamicOps<T> ops, T input) {
        return this.delegate.decode(ops, input);
    }

    @Override
    public synchronized <T> DataResult<T> encode(A input, DynamicOps<T> ops, T prefix) {
        return this.delegate.encode(input, ops, prefix);
    }

}
