package com.misanthropy.fastchunkgen.parity;

import com.misanthropy.fastchunkgen.opts.worldgen.general.common.random_instances.SimplifiedAtomicSimpleRandom;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.carver.CarvingContext;
import net.minecraft.world.level.levelgen.carver.ConfiguredWorldCarver;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraftforge.data.event.GatherDataEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Stream;

@Mod.EventBusSubscriber(modid = "fastchunkgen", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class VanillaParity {

    private static final long SEED = 1234567L;
    private static final int CHUNKS = 120, STARTS_PER_STRUCTURE = 24, PARALLEL_ROUNDS = 3;

    private static final Path REFERENCE = Path.of(System.getProperty("fastchunkgen.parity.reference"));
    private static final boolean RECORD = Boolean.getBoolean("fastchunkgen.parity.record");

    private static final Map<BlockState, Integer> STATE_HASHES = new ConcurrentHashMap<>();

    private final Map<String, String> results = new ConcurrentSkipListMap<>();
    private final Set<String> failures = new ConcurrentSkipListSet<>();
    private final ExecutorService pool = Executors.newFixedThreadPool(Math.max(2, Runtime.getRuntime().availableProcessors() / 2));

    private RegistryAccess registries;
    private ResourceManager resources;
    private StructureTemplateManager templates;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void run(GatherDataEvent event) {
        int exitCode = 2;
        try {
            exitCode = new VanillaParity().run() ? 0 : 1;
        } catch (Throwable t) {
            t.printStackTrace(System.out);
        }
        System.out.flush();
        Runtime.getRuntime().halt(exitCode);
    }

    private boolean run() throws Exception {
        this.loadRegistries();
        for (Class<?> type : List.of(NoiseChunk.class, SurfaceSystem.class, Beardifier.class)) {
            if (hasModMixins(type) == RECORD) this.failures.add(type.getSimpleName() + (RECORD ? " is modified, this is not vanilla" : " is not modified, the mod is switched off"));
        }
        if (!RECORD) {
            this.checkRandoms();
            this.checkReferences();
        }

        final Path world = Files.createTempDirectory("fastchunkgen-parity");
        try (LevelStorageSource.LevelStorageAccess access = LevelStorageSource.createDefault(world).createAccess("parity")) {
            this.templates = new StructureTemplateManager(this.resources, access, DataFixers.getDataFixer(), this.registries.lookupOrThrow(Registries.BLOCK));
            final List<CompletableFuture<Void>> dimensions = new ArrayList<>();
            for (ResourceKey<LevelStem> key : List.of(LevelStem.OVERWORLD, LevelStem.NETHER, LevelStem.END)) {
                dimensions.add(CompletableFuture.runAsync(() -> this.checkDimension(key), command -> new Thread(command, "parity " + key.location().getPath()).start()));
            }
            CompletableFuture.allOf(dimensions.toArray(CompletableFuture[]::new)).join();
        } finally {
            try (Stream<Path> files = Files.walk(world)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
        return RECORD ? this.record() : this.compare();
    }

    private boolean record() throws Exception {
        if (this.reportFailures()) return false;
        final List<String> lines = new ArrayList<>();
        this.results.forEach((name, value) -> lines.add(name + " = " + value));
        Files.write(REFERENCE, lines);
        System.out.println("Parity: recorded " + lines.size() + " values to " + REFERENCE);
        return true;
    }

    private boolean compare() throws Exception {
        final Map<String, String> expected = new TreeMap<>();
        for (String line : Files.readAllLines(REFERENCE)) {
            final String[] parts = line.split(" = ");
            expected.put(parts[0], parts[1]);
        }
        final Set<String> names = new TreeSet<>(expected.keySet());
        names.addAll(this.results.keySet());
        for (String name : names) {
            if (!Objects.equals(expected.get(name), this.results.get(name))) {
                this.failures.add(name + ": vanilla " + expected.get(name) + ", got " + this.results.get(name));
            }
        }
        if (this.reportFailures()) return false;
        System.out.println("Parity: all " + names.size() + " values match vanilla");
        return true;
    }

    private boolean reportFailures() {
        for (String failure : this.failures) System.out.println("Parity FAILED: " + failure);
        return !this.failures.isEmpty();
    }

    private void loadRegistries() throws Exception {
        final WorldLoader.PackConfig packs = new WorldLoader.PackConfig(new PackRepository(new ServerPacksSource()), WorldDataConfiguration.DEFAULT, false, false);
        WorldLoader.load(new WorldLoader.InitConfig(packs, Commands.CommandSelection.DEDICATED, 2), context -> {
            final WorldDimensions.Complete dimensions = context.datapackWorldgen().registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value()
                    .createWorldDimensions().bake(context.datapackDimensions().registryOrThrow(Registries.LEVEL_STEM));
            return new WorldLoader.DataLoadOutput<>("", dimensions.dimensionsRegistryAccess());
        }, (resources, server, layers, cookie) -> {
            this.registries = layers.compositeAccess();
            this.resources = resources;
            return "";
        }, this.pool, Runnable::run).get(2, TimeUnit.MINUTES);
    }

    private static boolean hasModMixins(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods()).anyMatch(method -> method.getName().contains("fcg$") || method.getName().contains("fastchunkgen"));
    }

    private void checkRandoms() {
        for (long seed : new long[]{0, 1, -1, SEED, Long.MIN_VALUE, 987654321987L}) {
            final RandomSource expected = new LegacyRandomSource(seed), actual = new SimplifiedAtomicSimpleRandom(seed);
            final NormalNoise expectedNoise = NormalNoise.create(new WorldgenRandom(new LegacyRandomSource(seed)), -4, 1.0D);
            final NormalNoise actualNoise = NormalNoise.create(new WorldgenRandom(new SimplifiedAtomicSimpleRandom(seed)), -4, 1.0D);
            for (int i = 0; i < 50; i++) {
                if (expected.nextInt() != actual.nextInt()) this.failures.add("random numbers for seed " + seed);
                if (expectedNoise.getValue(i, i * 3, -i) != actualNoise.getValue(i, i * 3, -i)) this.failures.add("geode noise for seed " + seed);
            }
        }
    }

    private void checkReferences() {
        final StructureStart start = new StructureStart(null, ChunkPos.ZERO, 3, new PiecesContainer(List.of()));
        start.addReference();
        if (start.getReferences() != 4) this.failures.add("structure references after loading 3 and adding 1: " + start.getReferences());
    }

    private void checkDimension(ResourceKey<LevelStem> key) {
        try {
            new Dimension(key).check();
        } catch (Exception e) {
            throw new CompletionException(e);
        }
    }

    private final class Dimension {
        private final String name;
        private final NoiseBasedChunkGenerator generator;
        private final NoiseGeneratorSettings settings;
        private final RandomState random;
        private final LevelHeightAccessor height;
        private final Registry<Biome> biomes = registries.registryOrThrow(Registries.BIOME);
        private final Registry<Structure> structureNames = registries.registryOrThrow(Registries.STRUCTURE);
        private final List<Structure> structures;
        private final Aquifer.FluidPicker fluids;
        private final BiomeManager biomeManager;

        Dimension(ResourceKey<LevelStem> key) {
            final LevelStem stem = registries.registryOrThrow(Registries.LEVEL_STEM).getOrThrow(key);
            this.name = key.location().getPath();
            this.generator = (NoiseBasedChunkGenerator) stem.generator();
            this.settings = this.generator.generatorSettings().value();
            this.random = RandomState.create(this.settings, registries.lookupOrThrow(Registries.NOISE), SEED);
            this.height = LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
            this.structures = this.structureNames.stream()
                    .filter(structure -> structure.biomes().stream().anyMatch(this.generator.getBiomeSource().possibleBiomes()::contains))
                    .sorted(Comparator.comparing(structure -> this.structureNames.getKey(structure).toString()))
                    .toList();

            final Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
            final Aquifer.FluidStatus sea = new Aquifer.FluidStatus(this.settings.seaLevel(), this.settings.defaultFluid());
            this.fluids = (x, y, z) -> y < Math.min(-54, this.settings.seaLevel()) ? lava : sea;

            final Map<Long, ProtoChunk> biomeChunks = new ConcurrentHashMap<>();
            this.biomeManager = new BiomeManager((x, y, z) -> biomeChunks.computeIfAbsent(ChunkPos.asLong(x >> 2, z >> 2), pos -> {
                final ProtoChunk chunk = this.newChunk(new ChunkPos(pos));
                this.forgetLastBiome();
                chunk.fillBiomesFromNoise(this.generator.getBiomeSource(), this.random.sampler());
                chunk.setStatus(ChunkStatus.BIOMES);
                return chunk;
            }).getNoiseBiome(x, y, z), BiomeManager.obfuscateSeed(SEED));
        }

        void check() throws Exception {
            this.structures();
            this.placement();
            this.terrain();
            this.columns();
        }

        private void put(String what, long hash) {
            results.put(this.name + "/" + what, String.format("%016x", hash));
        }

        private ProtoChunk newChunk(ChunkPos pos) {
            return new ProtoChunk(pos, UpgradeData.EMPTY, this.height, this.biomes, null);
        }

        // Vanilla breaks exact ties in the biome search by the last result of the thread
        private void forgetLastBiome() {
            this.generator.getBiomeSource().getNoiseBiome(0, 0, 0, this.random.sampler());
        }

        private StructureStart start(Structure structure, ChunkPos pos) {
            return structure.generate(registries, this.generator, this.generator.getBiomeSource(), this.random, templates, SEED, pos, 0, this.height, biome -> true);
        }

        private void structures() throws Exception {
            final List<Callable<Integer>> jobs = new ArrayList<>();
            for (Structure structure : this.structures) {
                for (int i = 0; i < STARTS_PER_STRUCTURE; i++) {
                    final ChunkPos pos = new ChunkPos(i * 37 - 300, i * -53 + 211);
                    jobs.add(() -> this.savedAndReloaded(structure, pos));
                }
            }
            final List<Integer> sequential = new ArrayList<>();
            for (Callable<Integer> job : jobs) sequential.add(job.call());
            for (int i = 0; i < this.structures.size(); i++) {
                int hash = 1;
                for (int start : sequential.subList(i * STARTS_PER_STRUCTURE, (i + 1) * STARTS_PER_STRUCTURE)) hash = hash * 31 + start;
                this.put("structure/" + this.nameOf(i), hash);
            }
            // Vanilla itself is not thread safe here
            if (RECORD) return;
            for (int round = 0; round < PARALLEL_ROUNDS; round++) {
                final List<Future<Integer>> parallel = pool.invokeAll(jobs);
                for (int i = 0; i < parallel.size(); i++) {
                    if (!sequential.get(i).equals(resultOrNull(parallel.get(i)))) {
                        failures.add(this.name + "/structure/" + this.nameOf(i / STARTS_PER_STRUCTURE) + " differs when generated in parallel");
                    }
                }
            }
        }

        private String nameOf(int structure) {
            return this.structureNames.getKey(this.structures.get(structure)).getPath();
        }

        private int savedAndReloaded(Structure structure, ChunkPos pos) {
            final StructurePieceSerializationContext context = new StructurePieceSerializationContext(resources, registries, templates);
            final StructureStart start = this.start(structure, pos);
            if (!start.isValid()) return 0;
            final CompoundTag tag = start.createTag(context, pos);
            final int fresh = tag.toString().hashCode();
            tag.putInt("references", 3);
            for (Tag child : tag.getList("Children", Tag.TAG_COMPOUND)) {
                final CompoundTag piece = (CompoundTag) child;
                for (String key : List.copyOf(piece.getAllKeys())) {
                    if (key.startsWith("hasPlaced") || key.startsWith("placed")) piece.putBoolean(key, true);
                }
            }
            return fresh * 31 + StructureStart.loadStaticStart(context, tag, SEED).createTag(context, pos).toString().hashCode();
        }

        private void placement() {
            final var state = this.generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), this.random, SEED);
            state.ensureStructuresGenerated();
            final Registry<StructureSet> names = registries.registryOrThrow(Registries.STRUCTURE_SET);
            for (StructureSet set : names) {
                long hash = 1;
                for (int x = -120; x < 120; x++) {
                    for (int z = -120; z < 120; z++) {
                        if (set.placement().isStructureChunk(state, x, z)) hash = (hash * 31 + x) * 31 + z;
                    }
                }
                this.put("placement/" + names.getKey(set).getPath(), hash);
            }
        }

        private void terrain() throws Exception {
            final List<Callable<Map<String, Long>>> jobs = new ArrayList<>();
            for (int i = 0; i < CHUNKS; i++) {
                final int index = i;
                jobs.add(() -> this.chunk(index));
            }
            final Map<String, Long> total = new TreeMap<>();
            for (Future<Map<String, Long>> chunk : pool.invokeAll(jobs)) {
                chunk.get().forEach((stage, hash) -> total.merge(stage, hash, (a, b) -> a * 1000003 + b));
            }
            total.forEach(this::put);
        }

        private Map<String, Long> chunk(int index) {
            final int group = index / 40;
            final ChunkPos pos = new ChunkPos(index % 10 + group * 61 - 100, index / 10 % 10 - group * 47 + 60);
            final ProtoChunk chunk = this.newChunk(pos);
            final Beardifier beardifier = this.beardifier(index, pos);
            final NoiseChunk noise = chunk.getOrCreateNoiseChunk(access -> NoiseChunk.forChunk(access, this.random, beardifier, this.settings, this.fluids, Blender.empty()));
            final Map<String, Long> hashes = new HashMap<>();

            this.forgetLastBiome();
            this.generator.createBiomes(Runnable::run, this.random, Blender.empty(), null, chunk).join();
            chunk.setStatus(ChunkStatus.BIOMES);
            hashes.put("biomes", this.hashBiomes(chunk));
            this.generator.fillFromNoise(Runnable::run, Blender.empty(), this.random, null, chunk).join();
            hashes.put("noise", hashBlocks(chunk));
            this.generator.buildSurface(chunk, new WorldGenerationContext(this.generator, this.height), this.random, null, this.biomeManager, this.biomes, Blender.empty());
            hashes.put("surface", hashBlocks(chunk));
            this.carve(chunk, noise);
            hashes.put("carvers", hashBlocks(chunk));
            hashes.put("heightmaps", hashHeightmaps(chunk));
            hashes.put("postprocessing", hashPostProcessing(chunk));
            return hashes;
        }

        private Beardifier beardifier(int index, ChunkPos pos) {
            final ObjectArrayList<Beardifier.Rigid> pieces = new ObjectArrayList<>();
            final ObjectArrayList<JigsawJunction> junctions = new ObjectArrayList<>();
            final List<Structure> adapting = this.structures.stream().filter(structure -> structure.terrainAdaptation() != TerrainAdjustment.NONE).toList();
            if (!adapting.isEmpty() && index % 3 == 0) {
                final Structure structure = adapting.get(index / 3 % adapting.size());
                final StructureStart start;
                synchronized (VanillaParity.this) {
                    start = this.start(structure, pos);
                }
                for (StructurePiece piece : start.getPieces()) {
                    if (!piece.isCloseToChunk(pos, 12)) continue;
                    if (!(piece instanceof PoolElementStructurePiece element)) {
                        pieces.add(new Beardifier.Rigid(piece.getBoundingBox(), structure.terrainAdaptation(), 0));
                        continue;
                    }
                    if (element.getElement().getProjection() == StructureTemplatePool.Projection.RIGID) {
                        pieces.add(new Beardifier.Rigid(element.getBoundingBox(), structure.terrainAdaptation(), element.getGroundLevelDelta()));
                    }
                    for (JigsawJunction junction : element.getJunctions()) {
                        final int x = junction.getSourceX() - pos.getMinBlockX(), z = junction.getSourceZ() - pos.getMinBlockZ();
                        if (x > -12 && z > -12 && x < 27 && z < 27) junctions.add(junction);
                    }
                }
            }
            return new Beardifier(pieces.iterator(), junctions.iterator());
        }

        private void carve(ProtoChunk chunk, NoiseChunk noise) {
            final WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
            final CarvingContext context = new CarvingContext(this.generator, registries, chunk.getHeightAccessorForGeneration(), noise, this.random, this.settings.surfaceRule());
            final CarvingMask mask = chunk.getOrCreateCarvingMask(GenerationStep.Carving.AIR);
            for (int dx = -8; dx <= 8; dx++) {
                for (int dz = -8; dz <= 8; dz++) {
                    final ChunkPos origin = new ChunkPos(chunk.getPos().x + dx, chunk.getPos().z + dz);
                    this.forgetLastBiome();
                    final Holder<Biome> biome = this.generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(origin.getMinBlockX()), 0, QuartPos.fromBlock(origin.getMinBlockZ()), this.random.sampler());
                    int i = 0;
                    for (Holder<ConfiguredWorldCarver<?>> carver : this.generator.getBiomeGenerationSettings(biome).getCarvers(GenerationStep.Carving.AIR)) {
                        random.setLargeFeatureSeed(SEED + i++, origin.x, origin.z);
                        if (carver.value().isStartChunk(random)) carver.value().carve(context, chunk, this.biomeManager::getBiome, random, noise.aquifer(), origin, mask);
                    }
                }
            }
        }

        private void columns() {
            long heights = 1, blocks = 1;
            for (int i = 0; i < 400; i++) {
                final int x = i * 777 - 9000, z = i * -555 + 4000;
                heights = heights * 31 + this.generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, this.height, this.random);
                final NoiseColumn column = this.generator.getBaseColumn(x, z, this.height, this.random);
                for (int y = this.height.getMinBuildHeight(); y < this.height.getMaxBuildHeight(); y += 3) blocks = blocks * 31 + hash(column.getBlock(y));
            }
            this.put("base_height", heights);
            this.put("base_column", blocks);
        }

        private long hashBiomes(ProtoChunk chunk) {
            long hash = 7;
            for (int section = chunk.getMinSection(); section < chunk.getMaxSection(); section++) {
                for (int i = 0; i < 64; i++) {
                    final Holder<Biome> biome = chunk.getNoiseBiome(QuartPos.fromSection(chunk.getPos().x) + (i & 3), QuartPos.fromSection(section) + (i >> 4), QuartPos.fromSection(chunk.getPos().z) + (i >> 2 & 3));
                    hash = hash * 31 + this.biomes.getKey(biome.value()).hashCode();
                }
            }
            return hash;
        }
    }

    private static Integer resultOrNull(Future<Integer> future) throws InterruptedException {
        try {
            return future.get();
        } catch (ExecutionException e) {
            return null;
        }
    }

    private static int hash(BlockState state) {
        return STATE_HASHES.computeIfAbsent(state, key -> key.toString().hashCode());
    }

    private static long hashBlocks(ProtoChunk chunk) {
        long hash = 7;
        for (LevelChunkSection section : chunk.getSections()) {
            for (int i = 0; i < 4096; i++) hash = hash * 31 + hash(section.getBlockState(i & 15, i >> 8, i >> 4 & 15));
        }
        return hash;
    }

    private static long hashHeightmaps(ProtoChunk chunk) {
        long hash = 7;
        for (Heightmap.Types type : List.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG)) {
            for (int i = 0; i < 256; i++) hash = hash * 31 + chunk.getHeight(type, i & 15, i >> 4);
        }
        return hash;
    }

    private static long hashPostProcessing(ProtoChunk chunk) {
        long hash = 7;
        for (var section : chunk.getPostProcessing()) {
            if (section != null) for (short pos : section) hash = hash * 31 + pos;
        }
        return hash;
    }

}
