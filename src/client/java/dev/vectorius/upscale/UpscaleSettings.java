/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import dev.vectorius.compat.Loader;
import dev.vectorius.frames.FrameMethod;
import dev.vectorius.latency.LatencyMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/** What the player chose, in {@code config/vectorius.properties}. */
public final class UpscaleSettings {
	private static final Logger LOG = LoggerFactory.getLogger("Vectorius");
	/** Where every upscaler comes closest to the real picture. */
	public static final float DEFAULT_SHARPNESS = 0.5F;

	public enum Method {
		OFF, AUTO, FSR, FSR3, XESS, DLSS, BUILT_IN, FSR1;

		/** Whether it builds the picture out of many moved ones, instead of only enlarging it. */
		public boolean isTemporal() {
			return this != OFF && this != FSR1;
		}
	}

	/** Names and ratios are the usual ones of every upscaler. */
	public enum Quality {
		NATIVE(1), QUALITY(1.5F), BALANCED(1.7F), PERFORMANCE(2), ULTRA_PERFORMANCE(3),
		/** Any scale that none of the others has. */
		CUSTOM(Float.NaN);

		/** All that say how many pixels they are. */
		public static final List<Quality> PRESETS = List.of(NATIVE, QUALITY, BALANCED, PERFORMANCE, ULTRA_PERFORMANCE);

		private final float ratio;

		Quality(float ratio) {
			this.ratio = ratio;
		}

		/** Of the width and the height of the screen. */
		public int percent() {
			return Math.round(100 / ratio);
		}

		public static Quality of(int percent) {
			for (Quality preset : PRESETS) {
				if (preset.percent() == percent) {
					return preset;
				}
			}
			return CUSTOM;
		}
	}

	public static final int MIN_SCALE = Quality.ULTRA_PERFORMANCE.percent();

	public Method method = Method.AUTO;
	public Quality quality = Quality.QUALITY;
	/** In percent, while the quality is {@link Quality#CUSTOM}. */
	private int customScale = Quality.QUALITY.percent();
	/** 0 to 1. Any upscaler leaves the edges inside the textures of the game softer than they were; with this the picture gets closest to one drawn with more pixels. */
	public float sharpness = DEFAULT_SHARPNESS;

	public LatencyMode latency = LatencyMode.AUTO;

	/** Who makes the picture to show between every two frames. */
	public FrameMethod frames = FrameMethod.OFF;

	/** Whether shader packs may darken the corners of a picture that is then upscaled, which leaves trails of them. */
	public boolean shaderVignette;

	/** Screen pixels for every rendered one, in each direction. */
	public float ratio() {
		return quality == Quality.CUSTOM ? 100F / customScale : quality.ratio;
	}

	/** In percent of the width and the height of the screen. */
	public int scale() {
		return quality == Quality.CUSTOM ? customScale : quality.percent();
	}

	/** Takes the quality along: it is the one with that scale, or a custom one. */
	public void setScale(int percent) {
		customScale = Math.clamp(percent, MIN_SCALE, 100);
		quality = Quality.of(customScale);
	}

	/**
	 * Where the scale goes in a menu when another quality is picked there. "Custom" is the one that is saved; if there
	 * is none it means nothing, and the next one in the direction of the player is taken.
	 *
	 * @param now the scale in the menu
	 */
	public int scaleFor(Quality picked, int now) {
		if (picked != Quality.CUSTOM) {
			return picked.percent();
		}
		if (Quality.of(now) == Quality.CUSTOM) {
			return now;
		}
		return quality == Quality.CUSTOM ? customScale : now == 100 ? MIN_SCALE : 100;
	}

	private static Path file() {
		return Loader.configDirectory().resolve("vectorius.properties");
	}

	public static UpscaleSettings load() {
		UpscaleSettings settings = new UpscaleSettings();
		Properties properties = new Properties();
		if (Files.exists(file())) {
			try (var reader = Files.newBufferedReader(file())) {
				properties.load(reader);
			} catch (IOException | IllegalArgumentException e) {
				LOG.warn("Could not read {}", file(), e);
			}
		}
		settings.method = read(properties, "upscaler", settings.method);
		settings.quality = read(properties, "quality", settings.quality);
		String scale = System.getProperty("vectorius.scale", settings.quality == Quality.CUSTOM ? properties.getProperty("scale", "") : "");
		if (!scale.isEmpty() || settings.quality == Quality.CUSTOM) {
			try {
				settings.setScale(Integer.parseInt(scale.trim()));
			} catch (NumberFormatException e) {
				LOG.warn("Not a scale: {}", scale);
				settings.quality = Quality.QUALITY;
			}
		}
		try {
			settings.sharpness = Math.clamp(Float.parseFloat(properties.getProperty("sharpness", Float.toString(settings.sharpness))), 0, 1);
		} catch (NumberFormatException e) {
			LOG.warn("Not a sharpness: {}", properties.getProperty("sharpness"));
		}
		settings.latency = read(properties, "latency", settings.latency);
		String frames = System.getProperty("vectorius.frameGeneration", properties.getProperty("frameGeneration"));
		if (frames != null) {
			try {
				settings.frames = FrameMethod.read(frames);
			} catch (IllegalArgumentException e) {
				LOG.warn("Unknown frameGeneration: {}", frames);
			}
		}
		settings.shaderVignette = Boolean.parseBoolean(properties.getProperty("shaderVignette"));
		return settings;
	}

	/** System properties win, for the tests. */
	private static <T extends Enum<T>> T read(Properties properties, String key, T fallback) {
		String value = System.getProperty("vectorius." + key, properties.getProperty(key));
		if (value == null) {
			return fallback;
		}
		try {
			return Enum.valueOf(fallback.getDeclaringClass(), value.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			LOG.warn("Unknown {}: {}", key, value);
			return fallback;
		}
	}

	public void save() {
		Properties properties = new Properties();
		properties.setProperty("upscaler", method.name().toLowerCase(Locale.ROOT));
		properties.setProperty("quality", quality.name().toLowerCase(Locale.ROOT));
		properties.setProperty("scale", Integer.toString(scale()));
		properties.setProperty("sharpness", String.format(Locale.ROOT, "%.2f", sharpness));
		properties.setProperty("latency", latency.name().toLowerCase(Locale.ROOT));
		properties.setProperty("frameGeneration", frames.name().toLowerCase(Locale.ROOT));
		properties.setProperty("shaderVignette", Boolean.toString(shaderVignette));
		try (var writer = Files.newBufferedWriter(file())) {
			properties.store(writer, "Vectorius");
		} catch (IOException e) {
			LOG.warn("Could not write {}", file(), e);
		}
	}
}
