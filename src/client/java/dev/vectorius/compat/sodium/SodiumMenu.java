/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.sodium;

import dev.vectorius.Vectorius;
import dev.vectorius.compat.Loader;
import dev.vectorius.frames.FrameMethod;
import dev.vectorius.gui.LibrariesScreen;
import dev.vectorius.gui.UpscaleScreen;
import dev.vectorius.latency.LatencyMode;
import dev.vectorius.upscale.UpscaleSettings;
import dev.vectorius.upscale.UpscaleSettings.Method;
import dev.vectorius.upscale.UpscaleSettings.Quality;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.ConfigState;
import net.caffeinemc.mods.sodium.api.config.StorageEventHandler;
import net.caffeinemc.mods.sodium.api.config.option.OptionImpact;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.caffeinemc.mods.sodium.api.config.structure.OptionGroupBuilder;
import net.caffeinemc.mods.sodium.client.config.ConfigManager;
import net.caffeinemc.mods.sodium.client.config.structure.Config;
import net.caffeinemc.mods.sodium.client.config.structure.EnumOption;
import net.caffeinemc.mods.sodium.client.config.structure.Option;
import net.caffeinemc.mods.sodium.client.config.structure.StatefulOption;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * The settings as a page of the video settings of Sodium, which asks for it by itself: without Sodium nobody loads
 * this. It reads them again every time it opens, so that they are always the ones of {@link UpscaleScreen}.
 */
public final class SodiumMenu implements ConfigEntryPoint {
	private static final String KEY = "options.vectorius.";
	private static final Identifier UPSCALER = id("upscaler");
	private static final Identifier QUALITY = id("quality");
	private static final Identifier SCALE = id("scale");

	private static boolean linking;

	/** One for all, so that several changes are applied together: they may load the shader pack again. */
	private static final StorageEventHandler SAVED = () -> {
		settings().save();
		Vectorius.upscaler().settingsChanged();
	};

	private static Identifier id(String name) {
		return Identifier.fromNamespaceAndPath("vectorius", name);
	}

	private static UpscaleSettings settings() {
		return Vectorius.upscaler().settings();
	}

	private static Method method(ConfigState state) {
		return state.readEnumOption(UPSCALER, Method.class);
	}

	/** Any option of Sodium was given another value, which is not applied yet. The quality and the scale always say the same. */
	public static void changed(Option option, Object value) {
		Config config = ConfigManager.CONFIG;
		if (linking || config == null || !(value instanceof Quality || value instanceof Integer)) {
			return;
		}
		StatefulOption<Object> quality = stateful(config, QUALITY);
		StatefulOption<Object> scale = stateful(config, SCALE);
		if (option != quality && option != scale) {
			return;
		}
		linking = true;
		try {
			int percent = value instanceof Quality picked ? settings().scaleFor(picked, (Integer) scale.getValidatedValue()) : (Integer) value;
			scale.modifyValue(percent);
			quality.modifyValue(Quality.of(percent));
		} finally {
			linking = false;
		}
	}

	static boolean isOurs(EnumOption<?> option) {
		return option.getEnumClass().getName().startsWith("dev.vectorius.");
	}

	/** Whether to have it in a list: a custom scale only if there is one to go back to. */
	static boolean offers(Enum<?> value) {
		return value != Quality.CUSTOM || settings().quality == Quality.CUSTOM
			|| ConfigManager.CONFIG != null && stateful(ConfigManager.CONFIG, QUALITY).getValidatedValue() == Quality.CUSTOM;
	}

	/** What tells it apart from the others in the list, if there is more to say than its name. */
	static @Nullable Component about(Enum<?> value) {
		String option = switch (value) {
			case Method _ -> "upscaler.";
			case FrameMethod _ -> "frames.";
			case LatencyMode _ -> "latency.";
			default -> null;
		};
		return option == null ? null : Component.translatable(KEY + option + value.name().toLowerCase(Locale.ROOT) + ".tooltip");
	}

	@SuppressWarnings("unchecked")
	private static StatefulOption<Object> stateful(Config config, Identifier id) {
		return (StatefulOption<Object>) config.getOption(id);
	}

	@Override
	public void registerConfigLate(ConfigBuilder builder) {
		UpscaleSettings defaults = new UpscaleSettings();
		OptionGroupBuilder picture = builder.createOptionGroup()
			.addOption(builder.createEnumOption(UPSCALER, Method.class)
				.setName(Component.translatable(KEY + "upscaler"))
				.setTooltip(UpscaleScreen::about)
				.setElementNameProvider(UpscaleScreen::name)
				.setImpact(OptionImpact.VARIES)
				.setDefaultValue(defaults.method)
				.setStorageHandler(SAVED)
				.setBinding(value -> settings().method = value, () -> settings().method))
			.addOption(builder.createEnumOption(QUALITY, Quality.class)
				.setName(Component.translatable(KEY + "quality"))
				.setTooltip(Component.translatable(KEY + "quality.tooltip"))
				.setElementNameProvider(UpscaleScreen::name)
				.setImpact(OptionImpact.HIGH)
				.setDefaultValue(defaults.quality)
				.setEnabledProvider(state -> method(state) != Method.OFF, UPSCALER)
				.setStorageHandler(SAVED)
				// The scale says it all, and changes with it.
				.setBinding(value -> {
					if (value != Quality.CUSTOM) {
						settings().quality = value;
					}
				}, () -> settings().quality))
			.addOption(builder.createIntegerOption(SCALE)
				.setName(Component.translatable(KEY + "scale"))
				.setTooltip(Component.translatable(KEY + "scale.tooltip"))
				.setRange(UpscaleSettings.MIN_SCALE, 100, 1)
				.setValueFormatter(value -> Component.literal(value + " %"))
				.setImpact(OptionImpact.HIGH)
				.setDefaultValue(defaults.scale())
				.setEnabledProvider(state -> method(state) != Method.OFF, UPSCALER)
				.setStorageHandler(SAVED)
				.setBinding(value -> settings().setScale(value), () -> settings().scale()))
			.addOption(builder.createIntegerOption(id("sharpness"))
				.setName(Component.translatable(KEY + "sharpness"))
				.setTooltip(Component.translatable(KEY + "sharpness.tooltip"))
				.setRange(0, 100, 1)
				.setValueFormatter(value -> Component.literal(value + " %"))
				.setImpact(OptionImpact.LOW)
				.setDefaultValue(Math.round(defaults.sharpness * 100))
				.setEnabledProvider(state -> method(state) != Method.OFF, UPSCALER)
				.setStorageHandler(SAVED)
				.setBinding(value -> settings().sharpness = value / 100F, () -> Math.round(settings().sharpness * 100)));
		if (Loader.isLoaded("iris")) {
			picture.addOption(builder.createBooleanOption(id("shader_vignette"))
				.setName(Component.translatable(KEY + "shader_vignette"))
				.setTooltip(Component.translatable(KEY + "shader_vignette.tooltip"))
				.setDefaultValue(defaults.shaderVignette)
				.setEnabledProvider(state -> method(state).isTemporal(), UPSCALER)
				.setStorageHandler(SAVED)
				.setBinding(value -> settings().shaderVignette = value, () -> settings().shaderVignette));
		}
		OptionGroupBuilder latency = builder.createOptionGroup()
			.addOption(builder.createEnumOption(id("frames"), FrameMethod.class)
				.setName(Component.translatable(KEY + "frames"))
				.setTooltip(UpscaleScreen::about)
				.setElementNameProvider(UpscaleScreen::name)
				.setImpact(OptionImpact.VARIES)
				.setDefaultValue(defaults.frames)
				.setEnabledProvider(state -> Vectorius.frames().isAvailable())
				.setStorageHandler(() -> settings().save())
				.setBinding(value -> settings().frames = value, () -> settings().frames))
			.addOption(builder.createEnumOption(id("latency"), LatencyMode.class)
				.setName(Component.translatable(KEY + "latency"))
				.setTooltip(UpscaleScreen::about)
				.setElementNameProvider(UpscaleScreen::name)
				.setImpact(OptionImpact.LOW)
				.setDefaultValue(defaults.latency)
				// Nothing has to start over for this one.
				.setStorageHandler(() -> settings().save())
				.setBinding(value -> settings().latency = value, () -> settings().latency));
		OptionGroupBuilder files = builder.createOptionGroup()
			.addOption(builder.createExternalButtonOption(id("libraries"))
				.setName(Component.translatable(KEY + "libraries.short"))
				.setTooltip(Component.translatable(KEY + "libraries.about"))
				.setScreenConsumer(screen -> {
					Minecraft minecraft = Minecraft.getInstance();
					minecraft.gui.setScreen(new LibrariesScreen(screen, minecraft.options));
				}));
		builder.registerOwnModOptions()
			.formatVersion(version -> version.split("\\+")[0])
			.setIcon(id("textures/gui/icon.png"))
			.setColorTheme(builder.createColorTheme().setBaseThemeRGB(0xFF9A5C))
			.addPage(builder.createOptionPage().setName(Component.translatable(KEY + "page")).addOptionGroup(picture).addOptionGroup(latency).addOptionGroup(files));
	}
}
