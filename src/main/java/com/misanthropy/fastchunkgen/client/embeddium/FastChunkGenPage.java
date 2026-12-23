package com.misanthropy.fastchunkgen.client.embeddium;

import com.google.common.collect.ImmutableList;
import com.misanthropy.fastchunkgen.base.ModuleEntryPoint;
import com.misanthropy.fastchunkgen.opts.scheduling.common.Config.AutoSaveMode;
import me.jellysquid.mods.sodium.client.gui.options.Option;
import me.jellysquid.mods.sodium.client.gui.options.OptionGroup;
import me.jellysquid.mods.sodium.client.gui.options.OptionPage;
import me.jellysquid.mods.sodium.client.gui.options.control.ControlValueFormatter;
import net.minecraft.network.chat.Component;

import static com.misanthropy.fastchunkgen.client.embeddium.OptionFactory.bool;
import static com.misanthropy.fastchunkgen.client.embeddium.OptionFactory.cycling;
import static com.misanthropy.fastchunkgen.client.embeddium.OptionFactory.slider;
import static com.misanthropy.fastchunkgen.client.embeddium.OptionFactory.sliderDisabledAtZero;
import static com.misanthropy.fastchunkgen.client.embeddium.OptionFactory.text;

public class FastChunkGenPage extends OptionPage {

    public FastChunkGenPage() {
        super(Component.translatable("fastchunkgen.options.page"), build());
    }

    private static ImmutableList<OptionGroup> build() {
        return ImmutableList.of(
                group(
                        slider("globalExecutorParallelism", 1, Math.max(32, ModuleEntryPoint.defaultParallelism), 1, ControlValueFormatter.number()),
                        bool("threadedWorldGen.enabled"),
                        bool("threadedWorldGen.allowThreadedFeatures"),
                        bool("threadedWorldGen.reduceLockRadius"),
                        bool("threadedWorldGen.asyncScheduling"),
                        bool("threadedLighting.enabled"),
                        slider("maxViewDistance", 32, 125, 1, ControlValueFormatter.number())),
                group(
                        bool("ioSystem.async"),
                        bool("ioSystem.replaceImpl"),
                        bool("ioSystem.optimizations"),
                        bool("ioSystem.fireForgeChunkDataEvents"),
                        bool("ioSystem.forgeChunkDataEventsOnMainThread")),
                group(
                        slider("ioSystem.chunkDataCacheSoftLimit", 512, 32768, 512, ControlValueFormatter.number()),
                        slider("ioSystem.chunkDataCacheLimit", 1024, 65536, 1024, ControlValueFormatter.number()),
                        sliderDisabledAtZero("ioSystem.chunkStreamVersion", 3, 1, value -> text("ioSystem.chunkStreamVersion." + value))),
                group(
                        bool("generalOptimizations.optimizeScheduling"),
                        bool("generalOptimizations.optimizeAsyncChunkRequest"),
                        bool("generalOptimizations.reduceAllocations"),
                        bool("generalOptimizations.overrideModernFixWorldGenAllocations"),
                        sliderDisabledAtZero("generalOptimizations.midTickChunkTasksInterval", 1_000_000, 10_000,
                                ControlValueFormatter.quantityOrDisabled("ns", "Off"))),
                group(
                        cycling("generalOptimizations.autoSave.mode", AutoSaveMode.class),
                        slider("generalOptimizations.autoSave.delay", 1_000, 120_000, 1_000, ControlValueFormatter.quantityOrDisabled("ms", "Disabled"))),
                group(
                        bool("vanillaWorldGenOptimizations.enabled"),
                        bool("vanillaWorldGenOptimizations.optimizeAquifer"),
                        bool("vanillaWorldGenOptimizations.useEndBiomeCache"),
                        bool("vanillaWorldGenOptimizations.optimizeRandomInstances")),
                group(
                        bool("fixes.generalThreadingIssues"),
                        bool("fixes.chunkIoThreadingIssues"),
                        bool("fixes.worldGenThreadingIssues"),
                        bool("fixes.vanillaWorldGenBugs"),
                        bool("fixes.disableLoggingShutdownHook"),
                        bool("fixes.enforceSafeWorldRandomAccess")),
                group(
                        bool("ioSystem.gcFreeChunkSerializer"),
                        bool("ioSystem.recoverFromErrors")));
    }

    private static OptionGroup group(Option<?>... options) {
        final OptionGroup.Builder builder = OptionGroup.createBuilder();
        for (Option<?> option : options) {
            builder.add(option);
        }
        return builder.build();
    }
}
