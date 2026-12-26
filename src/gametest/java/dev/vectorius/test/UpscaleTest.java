/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.vectorius.Vectorius;
import dev.vectorius.compat.iris.FixedCost;
import dev.vectorius.compat.iris.PackAntiAliasing;
import dev.vectorius.upscale.UpscaleSettings.Method;
import dev.vectorius.upscale.UpscaleSettings.Quality;
import dev.vectorius.upscale.Upscaler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.InactivityFpsLimit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Compares every way of upscaling with the same picture drawn with four times the pixels. */
public final class UpscaleTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");
	private static final int WIDTH = 1920;
	private static final int HEIGHT = 1080;
	private static final int FRAMES = 90;
	/** Only what a frame costs, in 4K. */
	private static final boolean SPEED = Boolean.getBoolean("vectorius.test.speed");

	/** 0 to 1, for every way that upscales. */
	private static final float SHARPNESS = Float.parseFloat(System.getProperty("vectorius.test.sharpness", "0"));

	private record Way(String name, Method method, Quality quality, Upscaler.Fault fault, Float mipBias) {
		Way(String name, Method method, Quality quality, Upscaler.Fault fault) {
			this(name, method, quality, fault, Upscaler.MIP_BIAS);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		LOG.info("RESULT backend: {}", context.<String, RuntimeException>computeOnClient(mc -> RenderSystem.getDevice().getDeviceInfo().backendName()));
		context.runOnClient(mc -> {
			mc.options.enableVsync().set(false);
			mc.options.framerateLimit().set(260);
			mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
			mc.options.cloudStatus().set(CloudStatus.OFF);
		});
		boolean shader = Boolean.getBoolean("vectorius.test.shader");
		// -Pnatural=seed: a world as people play it, where shadows and everything else have something to draw.
		String seed = System.getProperty("vectorius.test.natural");
		var builder = context.worldBuilder();
		if (seed != null) {
			builder.setUseConsistentSettings(false).adjustSettings(settings -> {
				settings.setSeed(seed);
				settings.setGenerateStructures(false);
			});
		}
		boolean map = Boolean.getBoolean("vectorius.test.map");
		try (TestSingleplayerContext world = map ? TestScene.map(context) : builder.create()) {
			if (map) {
				context.waitTicks(500);
			} else if (seed == null) {
				TestScene.build(world);
			} else {
				TestScene.natural(context, world);
				context.runOnClient(mc -> mc.options.renderDistance().set(16));
				context.waitTicks(500);
			}
			context.waitTicks(shader ? 200 : 60);

			Map<Boolean, int[]> reference = new LinkedHashMap<>();
			if (!SPEED) {
				context.getInput().resizeWindow(WIDTH * 2, HEIGHT * 2);
				// Four times the pixels need no help of the pack, which would only blur them.
				context.runOnClient(mc -> PackAntiAliasing.override(true));
				context.waitTicks(shader ? 100 : 1);
				use(context, new Way("reference", Method.OFF, Quality.NATIVE, Upscaler.Fault.NONE));
				for (boolean move : new boolean[] {false, true}) {
					try (NativeImage big = picture(context, move)) {
						reference.put(move, half(big));
					}
					save(reference.get(move), "reference" + (move ? "-move" : ""));
				}
			}
			String[] size = System.getProperty("vectorius.test.size", WIDTH * 2 + "x" + HEIGHT * 2).split("x");
			context.getInput().resizeWindow(SPEED ? Integer.parseInt(size[0]) : WIDTH, SPEED ? Integer.parseInt(size[1]) : HEIGHT);
			context.runOnClient(mc -> PackAntiAliasing.override(null));

			Way[] ways = {
				new Way("native", Method.OFF, Quality.NATIVE, Upscaler.Fault.NONE),
				new Way("fsr-native", Method.FSR, Quality.NATIVE, Upscaler.Fault.NONE),
				new Way("fsr-quality", Method.FSR, Quality.QUALITY, Upscaler.Fault.NONE),
				new Way("fsr-performance", Method.FSR, Quality.PERFORMANCE, Upscaler.Fault.NONE),
				new Way("fsr-quality-jitter-reversed", Method.FSR, Quality.QUALITY, Upscaler.Fault.JITTER_REVERSED),
				new Way("fsr-quality-no-vectors", Method.FSR, Quality.QUALITY, Upscaler.Fault.NO_VECTORS),
				new Way("fsr3-native", Method.FSR3, Quality.NATIVE, Upscaler.Fault.NONE),
				new Way("fsr3-quality", Method.FSR3, Quality.QUALITY, Upscaler.Fault.NONE),
				new Way("fsr3-performance", Method.FSR3, Quality.PERFORMANCE, Upscaler.Fault.NONE),
				new Way("xess-native", Method.XESS, Quality.NATIVE, Upscaler.Fault.NONE),
				new Way("xess-quality", Method.XESS, Quality.QUALITY, Upscaler.Fault.NONE),
				new Way("xess-balanced", Method.XESS, Quality.BALANCED, Upscaler.Fault.NONE),
				new Way("xess-performance", Method.XESS, Quality.PERFORMANCE, Upscaler.Fault.NONE),
				new Way("xess-ultra", Method.XESS, Quality.ULTRA_PERFORMANCE, Upscaler.Fault.NONE),
				new Way("xess-quality-jitter-reversed", Method.XESS, Quality.QUALITY, Upscaler.Fault.JITTER_REVERSED),
				new Way("xess-quality-no-vectors", Method.XESS, Quality.QUALITY, Upscaler.Fault.NO_VECTORS),
				new Way("dlss-quality", Method.DLSS, Quality.QUALITY, Upscaler.Fault.NONE),
				new Way("fsr1-native", Method.FSR1, Quality.NATIVE, Upscaler.Fault.NONE),
				new Way("fsr1-quality", Method.FSR1, Quality.QUALITY, Upscaler.Fault.NONE),
				new Way("fsr1-performance", Method.FSR1, Quality.PERFORMANCE, Upscaler.Fault.NONE),
				new Way("own-native", Method.BUILT_IN, Quality.NATIVE, Upscaler.Fault.NONE),
				new Way("own-quality", Method.BUILT_IN, Quality.QUALITY, Upscaler.Fault.NONE),
				new Way("own-performance", Method.BUILT_IN, Quality.PERFORMANCE, Upscaler.Fault.NONE),
				new Way("own-quality-no-vectors", Method.BUILT_IN, Quality.QUALITY, Upscaler.Fault.NO_VECTORS),
				new Way("own-quality-no-history", Method.BUILT_IN, Quality.QUALITY, Upscaler.Fault.NO_HISTORY),
				new Way("own-performance-no-history", Method.BUILT_IN, Quality.PERFORMANCE, Upscaler.Fault.NO_HISTORY),
				new Way("fsr-native-no-jitter", Method.FSR, Quality.NATIVE, Upscaler.Fault.NO_JITTER),
				new Way("fsr-quality-no-jitter", Method.FSR, Quality.QUALITY, Upscaler.Fault.NO_JITTER),
				new Way("fsr-quality-mip-none", Method.FSR, Quality.QUALITY, Upscaler.Fault.NONE, null),
				new Way("fsr-quality-mip-0", Method.FSR, Quality.QUALITY, Upscaler.Fault.NONE, 0F),
				new Way("fsr-quality-mip-05", Method.FSR, Quality.QUALITY, Upscaler.Fault.NONE, -0.5F),
				new Way("fsr-performance-mip-none", Method.FSR, Quality.PERFORMANCE, Upscaler.Fault.NONE, null),
				new Way("own-quality-mip-none", Method.BUILT_IN, Quality.QUALITY, Upscaler.Fault.NONE, null),
				new Way("own-quality-mip-05", Method.BUILT_IN, Quality.QUALITY, Upscaler.Fault.NONE, -0.5F),
				new Way("native-again", Method.OFF, Quality.NATIVE, Upscaler.Fault.NONE),
			};
			// -Pways=all: every upscaler with every quality, and nothing else.
			if (System.getProperty("vectorius.test.ways", "").equals("all")) {
				List<Way> all = new ArrayList<>();
				all.add(ways[0]);
				Map<String, Method> methods = new LinkedHashMap<>();
				methods.put("fsr", Method.FSR);
				methods.put("fsr3", Method.FSR3);
				methods.put("xess", Method.XESS);
				methods.put("own", Method.BUILT_IN);
				methods.put("fsr1", Method.FSR1);
				methods.forEach((name, method) -> {
					for (Quality quality : Quality.PRESETS) {
						all.add(new Way(name + "-" + quality.name().toLowerCase(Locale.ROOT), method, quality, Upscaler.Fault.NONE));
					}
				});
				ways = all.toArray(Way[]::new);
				System.setProperty("vectorius.test.ways", "");
			}
			String only = System.getProperty("vectorius.test.ways", "");
			context.waitTicks(shader ? 100 : 20);
			for (Way way : ways) {
				if (!only.isEmpty() && !List.of(only.split(",")).contains(way.name)) {
					continue;
				}
				use(context, way);
				double[] detail = new double[2];
				double[] quality = new double[2];
				for (boolean move : SPEED ? new boolean[0] : new boolean[] {false, true}) {
					try (NativeImage image = picture(context, move)) {
						int[] pixels = image.getPixels();
						quality[move ? 1 : 0] = psnr(pixels, reference.get(move));
						detail[move ? 1 : 0] = 100 * detail(pixels) / detail(reference.get(move));
						save(pixels, way.name + (SHARPNESS == 0 ? "" : "-s" + SHARPNESS) + (move ? "-move" : ""));
					}
				}
				FrameTimer.Bucket bucket = new FrameTimer.Bucket();
				context.runOnClient(mc -> {
					FixedCost.setOn(SPEED);
					Vectorius.upscaler().timer().setOn(SPEED);
				});
				context.runOnClient(mc -> FrameTimer.record(bucket));
				context.waitTicks(SPEED ? 60 : 20);
				context.runOnClient(mc -> FrameTimer.record(null));
				double[] fixed = context.computeOnClient(mc -> new double[] {FixedCost.all().milliseconds(), FixedCost.light().milliseconds()});
				double upscaling = context.computeOnClient(mc -> Vectorius.upscaler().timer().milliseconds());
				if (upscaling > 0) {
					LOG.info(String.format(Locale.ROOT, "RESULT %s: upscaling takes the card %.3f ms", way.name, upscaling));
				}
				if (fixed[0] > 0) {
					LOG.info(String.format(Locale.ROOT, "RESULT %s: the pack takes %.2f ms at sizes of its own, %.2f of them calculating", way.name, fixed[0], fixed[1]));
				}
				LOG.info(String.format(Locale.ROOT, "RESULT %-28s still %.2f dB, moving %.2f dB, detail %.0f %% and %.0f %%, frame %.2f ms, drawing %.2f ms, %d frames (%s)", way.name, quality[0], quality[1], detail[0], detail[1],
					FrameTimer.percentile(bucket.frameMs, 0.5), FrameTimer.percentile(bucket.renderMs, 0.5), bucket.frameMs.size(), context.<String, RuntimeException>computeOnClient(mc -> Vectorius.upscaler().methodName())));
			}
		}
	}

	private static void use(ClientGameTestContext context, Way way) {
		context.runOnClient(mc -> {
			Upscaler upscaler = Vectorius.upscaler();
			upscaler.settings().method = way.method;
			upscaler.settings().quality = way.quality;
			upscaler.settings().sharpness = SHARPNESS;
			upscaler.setFault(way.fault);
			upscaler.setExtraMipBias(way.mipBias);
			upscaler.settingsChanged();
		});
		context.waitTicks(Boolean.getBoolean("vectorius.test.shader") ? 40 : 10);
	}

	private static NativeImage picture(ClientGameTestContext context, boolean move) {
		context.runOnClient(mc -> FramePath.start(FRAMES, move));
		context.waitFor(mc -> FramePath.picture() != null, 600);
		return FramePath.picture();
	}

	private static int[] half(NativeImage big) {
		int[] from = big.getPixels();
		int width = big.getWidth();
		if (width != WIDTH * 2) {
			throw new AssertionError("The window did not grow: " + width);
		}
		int[] to = new int[WIDTH * HEIGHT];
		for (int y = 0; y < HEIGHT; y++) {
			for (int x = 0; x < WIDTH; x++) {
				int result = 0xFF000000;
				for (int shift = 0; shift < 24; shift += 8) {
					int at = y * 2 * width + x * 2;
					int sum = (from[at] >> shift & 255) + (from[at + 1] >> shift & 255) + (from[at + width] >> shift & 255) + (from[at + width + 1] >> shift & 255);
					result |= (sum + 2) / 4 << shift;
				}
				to[y * WIDTH + x] = result;
			}
		}
		return to;
	}

	/** How much neighbours differ: what a soft picture has less of. */
	private static double detail(int[] pixels) {
		double sum = 0;
		for (int y = 1; y < HEIGHT; y++) {
			for (int x = 1; x < WIDTH; x++) {
				int at = pixels[y * WIDTH + x] >> 8 & 255;
				int dx = at - (pixels[y * WIDTH + x - 1] >> 8 & 255);
				int dy = at - (pixels[(y - 1) * WIDTH + x] >> 8 & 255);
				sum += dx * dx + dy * dy;
			}
		}
		return Math.sqrt(sum);
	}

	static double psnr(int[] a, int[] b) {
		double sum = 0;
		for (int i = 0; i < a.length; i++) {
			for (int shift = 0; shift < 24; shift += 8) {
				int d = (a[i] >> shift & 255) - (b[i] >> shift & 255);
				sum += d * d;
			}
		}
		return 10 * Math.log10(255.0 * 255.0 * a.length * 3 / Math.max(sum, 1));
	}

	static void save(int[] pixels, String name) {
		try (NativeImage image = new NativeImage(WIDTH, HEIGHT, false)) {
			for (int i = 0; i < pixels.length; i++) {
				image.setPixel(i % WIDTH, i / WIDTH, pixels[i] | 0xFF000000);
			}
			image.writeToFile(Path.of("upscale-" + name + ".png"));
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}
}
