package com.misanthropy.fastchunkgen.client.embeddium;

import com.misanthropy.fastchunkgen.base.common.config.ConfigSystem;
import me.jellysquid.mods.sodium.client.gui.options.OptionFlag;
import me.jellysquid.mods.sodium.client.gui.options.OptionImpl;
import me.jellysquid.mods.sodium.client.gui.options.control.Control;
import me.jellysquid.mods.sodium.client.gui.options.control.ControlValueFormatter;
import me.jellysquid.mods.sodium.client.gui.options.control.CyclingControl;
import me.jellysquid.mods.sodium.client.gui.options.control.SliderControl;
import me.jellysquid.mods.sodium.client.gui.options.control.TickBoxControl;
import net.minecraft.network.chat.Component;

import java.util.function.Function;
import java.util.function.Supplier;

class OptionFactory {

    static Component text(String suffix) {
        return Component.translatable("fastchunkgen.option." + suffix);
    }

    static OptionImpl<Void, Boolean> bool(String key) {
        return create(key, boolean.class, TickBoxControl::new, () -> ConfigSystem.read(key), value -> value);
    }

    static OptionImpl<Void, Integer> slider(String key, int min, int max, int step, ControlValueFormatter formatter) {
        return create(key, int.class, option -> new SliderControl(option, min, max, step, formatter),
                () -> (int) Math.min(max, Math.max(min, ConfigSystem.<Long>read(key))), Integer::longValue);
    }

    static OptionImpl<Void, Integer> sliderDisabledAtZero(String key, int max, int step, ControlValueFormatter formatter) {
        return create(key, int.class, option -> new SliderControl(option, 0, max, step, formatter),
                () -> (int) Math.min(max, Math.max(0, ConfigSystem.<Long>read(key))), value -> value == 0 ? -1L : value.longValue());
    }

    static <E extends Enum<E>> OptionImpl<Void, E> cycling(String key, Class<E> type) {
        final E[] values = type.getEnumConstants();
        final Component[] labels = new Component[values.length];
        for (int i = 0; i < values.length; i++) {
            labels[i] = text(key + "." + values[i].name());
        }
        return create(key, type, option -> new CyclingControl<>(option, type, labels), () -> ConfigSystem.read(key), Enum::name);
    }

    private static <T> OptionImpl<Void, T> create(String key, Class<T> type, Function<OptionImpl<Void, T>, Control<T>> control,
                                                  Supplier<T> stored, Function<T, Object> toStored) {
        return OptionImpl.createBuilder(type, OptionStore.INSTANCE)
                .setName(text(key))
                .setTooltip(text(key + ".tooltip"))
                .setControl(control)
                .setBinding((data, value) -> ConfigSystem.write(key, toStored.apply(value)), data -> stored.get())
                .setFlags(OptionFlag.REQUIRES_GAME_RESTART)
                .build();
    }
}
