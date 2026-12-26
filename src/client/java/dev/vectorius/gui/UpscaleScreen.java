/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.gui;

import com.mojang.serialization.Codec;
import dev.vectorius.Vectorius;
import dev.vectorius.frames.FrameMethod;
import dev.vectorius.frames.Generators;
import dev.vectorius.latency.LatencyMode;
import dev.vectorius.latency.LowLatency;
import dev.vectorius.upscale.OfficialLibrary;
import dev.vectorius.upscale.Scalers;
import dev.vectorius.upscale.UpscaleSettings;
import dev.vectorius.upscale.UpscaleSettings.Method;
import dev.vectorius.upscale.UpscaleSettings.Quality;
import net.minecraft.ChatFormatting;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** Everything is applied when leaving: turning the upscaler on or off may load the shader pack again. */
public final class UpscaleScreen extends OptionsSubScreen {
	private final OptionInstance<Method> method;
	private final OptionInstance<Quality> quality;
	private final OptionInstance<Integer> scale;
	private final OptionInstance<Double> sharpness;
	private final OptionInstance<Boolean> shaderVignette;
	private final OptionInstance<FrameMethod> frames;
	private final OptionInstance<LatencyMode> latency;
	private Button libraries;
	private boolean linking;

	public UpscaleScreen(@Nullable Screen last, Options options) {
		super(last, options, title());
		UpscaleSettings settings = Vectorius.upscaler().settings();
		method = methods(settings.method);
		quality = qualities(settings.quality, picked -> link(settings.scaleFor(picked, scale().get()), true));
		scale = new OptionInstance<>("options.vectorius.scale", OptionInstance.cachedConstantTooltip(Component.translatable("options.vectorius.scale.tooltip")),
			(caption, value) -> Options.genericValueLabel(caption, Component.literal(value + " %")),
			new OptionInstance.IntRange(UpscaleSettings.MIN_SCALE, 100), settings.scale(), percent -> link(percent, false));
		sharpness = new OptionInstance<>("options.vectorius.sharpness", OptionInstance.cachedConstantTooltip(Component.translatable("options.vectorius.sharpness.tooltip")),
			(caption, value) -> Options.genericValueLabel(caption, Component.literal(Math.round(value * 100) + " %")),
			OptionInstance.UnitDouble.INSTANCE, (double) settings.sharpness, OptionInstance.NO_ACTION);
		shaderVignette = OptionInstance.createBoolean("options.vectorius.shader_vignette",
			OptionInstance.cachedConstantTooltip(Component.translatable("options.vectorius.shader_vignette.tooltip")), settings.shaderVignette);
		frames = generators(settings.frames);
		latency = latencies(settings.latency);
	}

	private OptionInstance<Integer> scale() {
		return scale;
	}

	/** The quality and the scale always say the same. */
	private void link(int percent, boolean moveSlider) {
		if (linking) {
			return;
		}
		linking = true;
		scale.set(percent);
		quality.set(Quality.of(percent));
		linking = false;
		if (moveSlider) {
			resetOption(scale);
		}
		resetOption(quality);
	}

	private static Component title() {
		String active = Vectorius.upscaler().methodName();
		return Component.literal(active.equals("-") ? "Vectorius" : "Vectorius (" + active + ")");
	}

	/** Each has something to tell, and those that do not work here can be seen but say so. */
	private static OptionInstance<Method> methods(Method now) {
		List<Method> values = List.of(Method.values());
		return new OptionInstance<>("options.vectorius.upscaler", value -> Tooltip.create(about(value)), (caption, value) -> name(value),
			new OptionInstance.Enum<>(values, Codec.INT.xmap(values::get, Enum::ordinal)), now, OptionInstance.NO_ACTION);
	}

	public static Component name(Method method) {
		return name(Component.translatable("options.vectorius.upscaler." + method.name().toLowerCase(Locale.ROOT)), Scalers.status(method));
	}

	private static Component name(Component name, Scalers.Status status) {
		return status == Scalers.Status.WORKS ? name
			: Component.translatable("options.vectorius." + status.name().toLowerCase(Locale.ROOT), name).withStyle(ChatFormatting.GRAY);
	}

	public static Component name(Quality quality) {
		return Component.translatable("options.vectorius.quality." + quality.name().toLowerCase(Locale.ROOT));
	}

	public static Component about(Method method) {
		return Component.translatable("options.vectorius.upscaler.tooltip").append("\n\n")
			.append(Component.translatable("options.vectorius.upscaler." + method.name().toLowerCase(Locale.ROOT) + ".tooltip"));
	}

	private static OptionInstance<FrameMethod> generators(FrameMethod now) {
		List<FrameMethod> values = List.of(FrameMethod.values());
		return new OptionInstance<>("options.vectorius.frames", value -> Tooltip.create(about(value)), (caption, value) -> name(value),
			new OptionInstance.Enum<>(values, Codec.INT.xmap(values::get, Enum::ordinal)), now, OptionInstance.NO_ACTION);
	}

	public static Component name(FrameMethod method) {
		return name(Component.translatable("options.vectorius.frames." + method.name().toLowerCase(Locale.ROOT)), Generators.status(method));
	}

	/** Says why it does nothing where it does not work. */
	public static Component about(FrameMethod method) {
		Component about = Component.translatable("options.vectorius.frames.tooltip").append("\n\n")
			.append(Component.translatable("options.vectorius.frames." + method.name().toLowerCase(Locale.ROOT) + ".tooltip"));
		return Vectorius.frames().isAvailable() ? about
			: Component.empty().append(Component.translatable("options.vectorius.frames.not_here").withStyle(ChatFormatting.YELLOW)).append("\n\n").append(about);
	}

	private static OptionInstance<LatencyMode> latencies(LatencyMode now) {
		List<LatencyMode> values = List.of(LatencyMode.values());
		return new OptionInstance<>("options.vectorius.latency", value -> Tooltip.create(about(value)), (caption, value) -> name(value),
			new OptionInstance.Enum<>(values, Codec.INT.xmap(values::get, Enum::ordinal)), now, OptionInstance.NO_ACTION);
	}

	public static Component name(LatencyMode mode) {
		Component name = Component.translatable("options.vectorius.latency." + mode.name().toLowerCase(Locale.ROOT));
		return LowLatency.isAvailable(mode) ? name : Component.translatable("options.vectorius.not_here", name).withStyle(ChatFormatting.GRAY);
	}

	public static Component about(LatencyMode mode) {
		return Component.translatable("options.vectorius.latency.tooltip").append("\n\n")
			.append(Component.translatable("options.vectorius.latency." + mode.name().toLowerCase(Locale.ROOT) + ".tooltip"));
	}

	private static OptionInstance<Quality> qualities(Quality now, Consumer<Quality> picked) {
		List<Quality> values = List.of(Quality.values());
		return new OptionInstance<>("options.vectorius.quality", OptionInstance.cachedConstantTooltip(Component.translatable("options.vectorius.quality.tooltip")),
			(caption, value) -> name(value), new OptionInstance.Enum<>(values, Codec.INT.xmap(values::get, Enum::ordinal)), now, picked::accept);
	}

	@Override
	protected void addOptions() {
		list.addBig(method);
		list.addBig(quality);
		list.addBig(scale);
		list.addBig(sharpness);
		list.addBig(shaderVignette);
		list.addBig(frames);
		list.addBig(latency);
		libraries = Button.builder(Component.empty(), button -> minecraft.gui.setScreen(new LibrariesScreen(this, options))).build();
		list.addBig(libraries);
		update();
	}

	@Override
	public void tick() {
		super.tick();
		update();
	}

	/** Says so when what is chosen would need, or be better with, a file that is not there. */
	private void update() {
		OfficialLibrary library = Stream.concat(Stream.ofNullable(Scalers.library(method.get())), Generators.libraries(frames.get()).stream())
			.filter(needed -> Scalers.canUse(needed) && !needed.isReady()).findFirst().orElse(null);
		boolean missing = library != null;
		libraries.setMessage(missing && library.isDownloading() ? LibrariesScreen.state(library)
			: missing ? Component.translatable("options.vectorius.libraries.missing", library.maker()).withStyle(ChatFormatting.YELLOW)
			: Component.translatable("options.vectorius.libraries.open"));
	}

	@Override
	public void removed() {
		super.removed();
		UpscaleSettings settings = Vectorius.upscaler().settings();
		if (settings.latency != latency.get() || settings.frames != frames.get()) {
			settings.latency = latency.get();
			settings.frames = frames.get();
			settings.save();
		}
		float sharp = sharpness.get().floatValue();
		if (settings.method == method.get() && settings.scale() == scale.get() && settings.sharpness == sharp && settings.shaderVignette == shaderVignette.get()) {
			return;
		}
		settings.method = method.get();
		settings.setScale(scale.get());
		settings.sharpness = sharp;
		settings.shaderVignette = shaderVignette.get();
		settings.save();
		Vectorius.upscaler().settingsChanged();
	}
}
