package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import com.misanthropy.fastchunkgen.base.common.util.Log;
import net.minecraft.world.level.biome.Climate;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class FlatClimateTree {

    private static final int PARAMETERS = 7;
    private static final int DEPTH = 4;
    private static final int MAX_BUCKETS = 8;
    private static final int SLOTS = 64;
    private static final int[] BOUND_ORDER = {4, 6, 3, 2, 0, 1, 5};
    private static final Field INDEX, ROOT, CHILDREN, VALUE, PARAMETER_SPACE;
    private static final int METRIC_CHECKS = 256;
    private static final Map<Class<?>, AtomicInteger> METRICS = new ConcurrentHashMap<>();
    private static final Class<?> SUB_TREE, LEAF;

    static {
        Field index = null, root = null, children = null, value = null, space = null;
        Class<?> subTree = null, leaf = null;
        try {
            final Class<?> rTree = Class.forName("net.minecraft.world.level.biome.Climate$RTree");
            subTree = Class.forName("net.minecraft.world.level.biome.Climate$RTree$SubTree");
            leaf = Class.forName("net.minecraft.world.level.biome.Climate$RTree$Leaf");
            final Class<?> node = Class.forName("net.minecraft.world.level.biome.Climate$RTree$Node");
            index = ObfuscationReflectionHelper.findField(Climate.ParameterList.class, "f_186847_");
            root = ObfuscationReflectionHelper.findField(rTree, "f_186910_");
            children = ObfuscationReflectionHelper.findField(subTree, "f_186965_");
            value = ObfuscationReflectionHelper.findField(leaf, "f_186948_");
            space = ObfuscationReflectionHelper.findField(node, "f_186956_");
        } catch (Throwable t) {
            index = null;
        }
        INDEX = index;
        ROOT = root;
        CHILDREN = children;
        VALUE = value;
        PARAMETER_SPACE = space;
        SUB_TREE = subTree;
        LEAF = leaf;
    }

    private static final class Search {
        final long[] target = new long[PARAMETERS];
        int last = -1;
        long[] keys;
        boolean[] filled;
        int used;
        int[] winners;
        long[] distances;
    }

    private final long[] min;
    private final long[] max;
    private final int[] firstChild;
    private final int[] childCount;
    private final Object[] values;
    private Object[] nodes;
    private Map<Object, Integer> leaves;
    private final ThreadLocal<Search> searches = ThreadLocal.withInitial(Search::new);
    private int[] rank;
    private FlatClimateTree[] buckets;
    private int[][] origins;
    private long[] depthMin;
    private long[] depthMax;

    private FlatClimateTree(long[] min, long[] max, int[] firstChild, int[] childCount, Object[] values) {
        this.min = min;
        this.max = max;
        this.firstChild = firstChild;
        this.childCount = childCount;
        this.values = values;
    }

    private void buildBuckets() {
        final List<long[]> intervals = new ArrayList<>();
        final int[] bucketOf = this.sortByDepth(intervals);
        if (bucketOf == null || intervals.size() < 2) return;
        final FlatClimateTree[] buckets = new FlatClimateTree[intervals.size()];
        final int[][] origins = new int[buckets.length][];
        for (int b = 0; b < buckets.length; b++) {
            final boolean[] kept = new boolean[this.childCount.length];
            this.keep(0, b, bucketOf, kept);
            origins[b] = this.breadthFirst(kept);
            buckets[b] = this.withoutDepth(origins[b], kept);
        }
        this.rank = this.searchOrder();
        this.depthMin = intervals.stream().mapToLong(interval -> interval[0]).toArray();
        this.depthMax = intervals.stream().mapToLong(interval -> interval[1]).toArray();
        this.origins = origins;
        this.buckets = buckets;
    }

    private int[] sortByDepth(List<long[]> intervals) {
        final int[] bucketOf = new int[this.childCount.length];
        for (int node = 0; node < bucketOf.length; node++) {
            if (this.childCount[node] != 0) continue;
            final long low = this.min[node * PARAMETERS + DEPTH];
            final long high = this.max[node * PARAMETERS + DEPTH];
            int bucket = 0;
            while (bucket < intervals.size() && (intervals.get(bucket)[0] != low || intervals.get(bucket)[1] != high)) bucket++;
            if (bucket == MAX_BUCKETS) return null;
            if (bucket == intervals.size()) intervals.add(new long[]{low, high});
            bucketOf[node] = bucket;
        }
        return bucketOf;
    }

    private int[] searchOrder() {
        final int[] rank = new int[this.childCount.length];
        final int[] stack = new int[rank.length];
        int top = 1;
        for (int next = 0; top > 0; next++) {
            final int node = stack[--top];
            rank[node] = next;
            for (int child = this.childCount[node] - 1; child >= 0; child--) stack[top++] = this.firstChild[node] + child;
        }
        return rank;
    }

    private int[] breadthFirst(boolean[] kept) {
        final int[] order = new int[kept.length];
        int size = 1;
        for (int i = 0; i < size; i++) {
            final int first = this.firstChild[order[i]];
            for (int child = first; child < first + this.childCount[order[i]]; child++) {
                if (kept[child]) order[size++] = child;
            }
        }
        return Arrays.copyOf(order, size);
    }

    private FlatClimateTree withoutDepth(int[] order, boolean[] kept) {
        final int size = order.length;
        final int[] firstChild = new int[size];
        final int[] childCount = new int[size];
        int next = 1;
        for (int i = 0; i < size; i++) {
            final int first = this.firstChild[order[i]];
            for (int child = first; child < first + this.childCount[order[i]]; child++) {
                if (kept[child]) childCount[i]++;
            }
            if (childCount[i] > 0) firstChild[i] = next;
            next += childCount[i];
        }
        final long[] min = new long[size * PARAMETERS];
        final long[] max = new long[size * PARAMETERS];
        for (int i = size - 1; i >= 0; i--) {
            for (int p = 0; p < PARAMETERS; p++) {
                if (p == DEPTH) continue;
                final boolean leaf = childCount[i] == 0;
                long low = leaf ? this.min[order[i] * PARAMETERS + p] : Long.MAX_VALUE;
                long high = leaf ? this.max[order[i] * PARAMETERS + p] : Long.MIN_VALUE;
                for (int child = firstChild[i]; child < firstChild[i] + childCount[i]; child++) {
                    low = Math.min(low, min[child * PARAMETERS + p]);
                    high = Math.max(high, max[child * PARAMETERS + p]);
                }
                min[i * PARAMETERS + p] = low;
                max[i * PARAMETERS + p] = high;
            }
        }
        return new FlatClimateTree(min, max, firstChild, childCount, new Object[size]);
    }

    private boolean keep(int node, int bucket, int[] bucketOf, boolean[] kept) {
        kept[node] = this.childCount[node] == 0 && bucketOf[node] == bucket;
        for (int child = this.firstChild[node]; child < this.firstChild[node] + this.childCount[node]; child++) {
            kept[node] |= this.keep(child, bucket, bucketOf, kept);
        }
        return kept[node];
    }

    public static FlatClimateTree build(Climate.ParameterList<?> list) {
        if (INDEX == null) return null;
        try {
            return fromRoot(ROOT.get(INDEX.get(list)));
        } catch (Throwable t) {
            return null;
        }
    }

    public static FlatClimateTree buildTree(Object rTree) {
        if (INDEX == null) return null;
        try {
            final FlatClimateTree tree = fromRoot(ROOT.get(rTree));
            if (tree == null) return null;
            final Map<Object, Integer> leaves = new IdentityHashMap<>();
            for (int i = 0; i < tree.nodes.length; i++) {
                if (tree.childCount[i] == 0) leaves.put(tree.nodes[i], i);
            }
            tree.leaves = leaves;
            return tree;
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean trustedMetric(Object metric) {
        return metricChecks(metric).get() >= METRIC_CHECKS;
    }

    public static void checkedMetric(Object metric, boolean same) {
        final AtomicInteger checks = metricChecks(metric);
        if (same) {
            checks.updateAndGet(n -> n < 0 ? n : n + 1);
        } else if (checks.getAndSet(Integer.MIN_VALUE) >= 0) {
            Log.MAIN.warn("Flat biome search is not used for distance metric {}: it disagreed with the vanilla search", metric.getClass().getName());
        }
    }

    public static boolean failedMetric(Object metric) {
        return metricChecks(metric).get() < 0;
    }

    private static AtomicInteger metricChecks(Object metric) {
        final AtomicInteger checks = METRICS.get(metric.getClass());
        if (checks != null) return checks;
        return METRICS.computeIfAbsent(metric.getClass(), type -> new AtomicInteger(stateless(type) ? 0 : Integer.MIN_VALUE));
    }

    private static boolean stateless(Class<?> type) {
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers())) return false;
            }
        }
        return true;
    }

    public int leafIndex(Object leaf) {
        if (leaf == null) return -1;
        final Integer index = this.leaves.get(leaf);
        return index == null ? -1 : index;
    }

    public Object node(int index) {
        return this.nodes[index];
    }

    public Object value(int index) {
        return this.values[index];
    }

    private static FlatClimateTree fromRoot(Object root) throws IllegalAccessException {
        final List<Object> nodes = new ArrayList<>();
        nodes.add(root);
        final List<int[]> links = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++) {
            final Object node = nodes.get(i);
            if (SUB_TREE.isInstance(node)) {
                final Object[] children = (Object[]) CHILDREN.get(node);
                links.add(new int[]{nodes.size(), children.length});
                for (Object child : children) nodes.add(child);
            } else if (LEAF.isInstance(node)) {
                links.add(new int[]{0, 0});
            } else {
                return null;
            }
        }
        final int n = nodes.size();
        final long[] min = new long[n * PARAMETERS];
        final long[] max = new long[n * PARAMETERS];
        final int[] firstChild = new int[n];
        final int[] childCount = new int[n];
        final Object[] values = new Object[n];
        for (int i = 0; i < n; i++) {
            final Object node = nodes.get(i);
            final Climate.Parameter[] space = (Climate.Parameter[]) PARAMETER_SPACE.get(node);
            if (space.length != PARAMETERS) return null;
            for (int p = 0; p < PARAMETERS; p++) {
                min[i * PARAMETERS + p] = space[p].min();
                max[i * PARAMETERS + p] = space[p].max();
            }
            firstChild[i] = links.get(i)[0];
            childCount[i] = links.get(i)[1];
            if (childCount[i] == 0) values[i] = VALUE.get(node);
        }
        final FlatClimateTree tree = new FlatClimateTree(min, max, firstChild, childCount, values);
        tree.nodes = nodes.toArray();
        tree.buildBuckets();
        return tree;
    }

    public Object find(Climate.TargetPoint point) {
        final Search search = this.searches.get();
        final int found = this.findIndex(search, point, search.last);
        search.last = found;
        return this.values[found];
    }

    public int findIndex(Climate.TargetPoint point, int last) {
        return this.findIndex(this.searches.get(), point, last);
    }

    private int findIndex(Search search, Climate.TargetPoint point, int last) {
        final long[] target = search.target;
        target[0] = point.temperature();
        target[1] = point.humidity();
        target[2] = point.continentalness();
        target[3] = point.erosion();
        target[4] = point.depth();
        target[5] = point.weirdness();
        if (this.childCount[0] == 0) return 0;
        if (this.buckets != null) return this.bucketed(search, target, last);
        return this.search(0, target, last);
    }

    private int bucketed(Search search, long[] target, int last) {
        if (last >= 0 && this.distance(last, target) == 0L) return last;
        final FlatClimateTree[] buckets = this.buckets;
        if (search.keys == null) {
            search.keys = new long[SLOTS * PARAMETERS];
            search.filled = new boolean[SLOTS];
            search.winners = new int[SLOTS * buckets.length];
            search.distances = new long[SLOTS * buckets.length];
        }
        long hash = 0L;
        for (int p = 0; p < PARAMETERS; p++) {
            if (p != DEPTH) hash = hash * 31L + target[p];
        }
        final long[] keys = search.keys;
        int slot = (int) (hash ^ hash >>> 32) & (SLOTS - 1);
        boolean hit = false;
        while (search.filled[slot]) {
            hit = true;
            for (int p = 0; hit && p < PARAMETERS; p++) {
                if (p != DEPTH) hit = keys[slot * PARAMETERS + p] == target[p];
            }
            if (hit) break;
            slot = slot + 1 & (SLOTS - 1);
        }
        if (!hit && search.used >= SLOTS / 2) {
            Arrays.fill(search.filled, false);
            search.used = 0;
            slot = (int) (hash ^ hash >>> 32) & (SLOTS - 1);
        }
        final int base = slot * buckets.length;
        final long depth = target[DEPTH];
        if (!hit) {
            search.used++;
            target[DEPTH] = 0L;
            for (int b = 0; b < buckets.length; b++) {
                final FlatClimateTree bucket = buckets[b];
                final int leaf = bucket.childCount[0] == 0 ? 0 : bucket.search(0, target, -1);
                search.winners[base + b] = this.origins[b][leaf];
                search.distances[base + b] = bucket.distance(leaf, target);
            }
            target[DEPTH] = depth;
            System.arraycopy(target, 0, keys, slot * PARAMETERS, PARAMETERS);
            search.filled[slot] = true;
        }
        long best = Long.MAX_VALUE;
        int winner = -1;
        for (int b = 0; b < buckets.length; b++) {
            final long above = depth - this.depthMax[b];
            final long d = above > 0L ? above : Math.max(this.depthMin[b] - depth, 0L);
            final long total = search.distances[base + b] + d * d;
            final int leaf = search.winners[base + b];
            if (total < best || total == best && this.rank[leaf] < this.rank[winner]) {
                best = total;
                winner = leaf;
            }
        }
        if (last >= 0 && this.distance(last, target) == best) return last;
        return winner;
    }

    private int search(int node, long[] target, int candidate) {
        long best = candidate < 0 ? Long.MAX_VALUE : this.distance(candidate, target);
        int leaf = candidate;
        if (best == 0L) return leaf;
        final int end = this.firstChild[node] + this.childCount[node];
        for (int child = this.firstChild[node]; child < end; child++) {
            final long distance = this.distanceBelow(child, target, best);
            if (best > distance) {
                final int found = this.childCount[child] == 0 ? child : this.search(child, target, leaf);
                final long foundDistance = found == child ? distance : this.distance(found, target);
                if (best > foundDistance) {
                    best = foundDistance;
                    leaf = found;
                    if (best == 0L) return leaf;
                }
            }
        }
        return leaf;
    }

    private long distanceBelow(int node, long[] target, long bound) {
        final long[] min = this.min;
        final long[] max = this.max;
        final int base = node * PARAMETERS;
        long sum = 0L;
        for (int p : BOUND_ORDER) {
            final long value = target[p];
            final long above = value - max[base + p];
            final long d = above > 0L ? above : Math.max(min[base + p] - value, 0L);
            sum += d * d;
            if (sum >= bound) return bound;
        }
        return sum;
    }

    private long distance(int node, long[] target) {
        final long[] min = this.min;
        final long[] max = this.max;
        final int base = node * PARAMETERS;
        long sum = 0L;
        for (int p = 0; p < PARAMETERS; p++) {
            final long value = target[p];
            final long above = value - max[base + p];
            final long d = above > 0L ? above : Math.max(min[base + p] - value, 0L);
            sum += d * d;
        }
        return sum;
    }
}
