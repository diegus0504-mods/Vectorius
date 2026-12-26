/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris;

import dev.vectorius.Vectorius;
import dev.vectorius.compat.Loader;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.shaderpack.include.AbsolutePackPath;
import net.irisshaders.iris.shaderpack.include.IncludeGraph;
import net.irisshaders.iris.shaderpack.option.OptionSet;
import net.irisshaders.iris.shaderpack.option.values.MutableOptionValues;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * A temporal upscaler has to be the only one that smooths edges and moves the picture by fractions of a pixel. Packs
 * have an option for that, and nearly all give it one of a few names. While upscaling those options are off,
 * without touching what the player chose: the file with the options of the pack never hears of it.
 *
 * <p>The same goes for the darker corners many packs paint, unless the player wants them: they stay with the screen
 * while the vectors say that everything moves with the world, so the upscaler drags them along. The ones of the game
 * itself are painted later, with the interface, and do no harm.
 *
 * <p>And for their sharpening: before upscaling it makes the steps of the edges stronger, and ours comes afterwards.
 */
public final class PackAntiAliasing {
	private static final Logger LOG = LoggerFactory.getLogger("Vectorius");
	private static final boolean PRESENT = Loader.isLoaded("iris");
	private static final Pattern NAME = Pattern.compile(
		"(ENABLED?_|USE_)?(TAA|TAAU|TXAA|FXAA|SMAA|CMAA2?|MLAA|(TEMPORAL_?)?(AA|ANTI_?ALIASING)|(TAA|TEMPORAL)_?(UPSCAL(E|ING|ER)|JITTER))"
			+ "(_(ENABLED?|DEFINE|MODE|TOGGLE|ON))?");
	/** Not how strong it is, which has no value for "none" in some packs. */
	private static final Pattern VIGNETTE = Pattern.compile("(ENABLED?_|USE_)?VIGNETT(E|ING)(_(R|ENABLED?|DEFINE|MODE|TOGGLE|ON))?");
	private static final Pattern SHARPENING = Pattern.compile("(ENABLED?_|USE_)?(((CONTRAST_)?ADAPT(IVE|ATIVE)_)?(IMAGE_|FINAL_)?SHARPEN(ING)?(_?FILTER)?|F?CAS|RCAS)"
		+ "(_(STRENGTH|AMOUNT|INTENSITY|ENABLED?|DEFINE|MODE|TOGGLE|ON))?");
	private static final List<String> OFF = List.of("0", "0.0", "0.00", "off", "none", "false", "-1");

	private static @Nullable Boolean override;
	private static boolean loadedOff;
	private static boolean loadedPlain;

	/** Test hook: decides whether packs keep their own; null for what the settings ask. */
	public static void override(@Nullable Boolean off) {
		override = off;
		refresh();
	}

	private static boolean wantedOff() {
		return override != null ? override : Vectorius.upscaler().settings().method.isTemporal();
	}

	private static boolean wantedPlain() {
		return wantedOff() && !Vectorius.upscaler().settings().shaderVignette;
	}

	/** Whether the pack was loaded to be upscaled. */
	public static boolean isOff() {
		return loadedOff;
	}

	/** After changing the settings: the pack is only loaded again if it matters. */
	public static void refresh() {
		if (PRESENT) {
			Reload.ifNeeded();
		}
	}

	/** The options of a pack being loaded that have to be off, with that value. */
	public static Map<String, String> toTurnOff(OptionSet options) {
		loadedOff = wantedOff();
		loadedPlain = wantedPlain();
		Map<String, String> result = new HashMap<>();
		if (!loadedOff) {
			return result;
		}
		options.getBooleanOptions().keySet().forEach(name -> {
			if (hasToGo(name)) {
				result.put(name, "false");
			}
		});
		options.getStringOptions().forEach((name, option) -> {
			if (hasToGo(name)) {
				String off = offValue(option.getOption().getAllowedValues());
				if (off != null) {
					result.put(name, off);
				}
			}
		});
		LOG.info("Off in the shader pack while upscaling: {}", result.keySet());
		return result;
	}

	/** Goes with {@link #toTurnOff}: what the filter of the pack did for its noise is still needed. */
	public static IncludeGraph keepNoiseChanging(IncludeGraph graph) {
		if (!loadedOff) {
			return graph;
		}
		Map<AbsolutePackPath, List<String>> changed = new HashMap<>();
		graph.getNodes().forEach((path, node) -> {
			List<String> lines = PackNoise.keepChanging(node.getLines());
			if (lines != null) {
				changed.put(path, lines);
			}
		});
		LOG.info("Noise of the shader pack kept changing in {} files", changed.size());
		return graph.map(path -> {
			List<String> lines = changed.get(path);
			return (index, line) -> lines == null ? line : lines.get(index);
		});
	}

	/** What the player chose, to be saved. Options may have been changed since the pack was loaded. */
	public static MutableOptionValues chosen(MutableOptionValues now, Map<String, String> turnedOff, Map<String, String> before) {
		MutableOptionValues result = now.mutableCopy();
		turnedOff.forEach((name, off) -> {
			String current = now.getOptionSet().isBooleanOption(name)
				? Boolean.toString(now.getBooleanValueOrDefault(name)) : now.getStringValueOrDefault(name);
			if (current.equals(off)) {
				result.addAll(Map.of(name, before.get(name)));
			}
		});
		return result;
	}

	private static boolean hasToGo(String option) {
		return isAntiAliasing(option) || isSharpening(option) || loadedPlain && isVignette(option);
	}

	static boolean isVignette(String option) {
		return VIGNETTE.matcher(option.toUpperCase(Locale.ROOT)).matches();
	}

	static boolean isSharpening(String option) {
		return SHARPENING.matcher(option.toUpperCase(Locale.ROOT)).matches();
	}

	static boolean isAntiAliasing(String option) {
		return NAME.matcher(option.toUpperCase(Locale.ROOT)).matches();
	}

	static @Nullable String offValue(List<String> allowed) {
		for (String off : OFF) {
			for (String value : allowed) {
				if (value.equalsIgnoreCase(off)) {
					return value;
				}
			}
		}
		return null;
	}

	/** Separate class so that Iris is never loaded when it is not installed. */
	private static final class Reload {
		static void ifNeeded() {
			if (Iris.getCurrentPack().isEmpty() || loadedOff == wantedOff() && loadedPlain == wantedPlain()) {
				return;
			}
			try {
				Iris.reload();
			} catch (IOException e) {
				LOG.error("Could not load the shader pack again", e);
			}
		}
	}
}
