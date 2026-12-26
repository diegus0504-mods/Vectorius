/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import com.mojang.blaze3d.platform.NativeImage;
import dev.vectorius.Vectorius;
import dev.vectorius.compat.iris.PackAntiAliasing;
import dev.vectorius.test.FramePath.Shot;
import dev.vectorius.upscale.Jitter;
import dev.vectorius.upscale.UpscaleSettings;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Takes the pictures {@code tools/quality.py} compares. The world is frozen, so that two of them only differ in what
 * drew them. There are two references: "views" adds up sixteen
 * moved views of the normal game and "truth" does the same with textures as sharp as that many views can show. The
 * one with four times the pixels is only for how much pixels change from one frame to the next.
 */
public final class QualityTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");
	private static final int WIDTH = 1920;
	private static final int HEIGHT = 1080;
	private static final boolean SHADER = Boolean.getBoolean("vectorius.test.shader");
	private static final Path OUT = Path.of("quality");
	private static final float SHARPNESS = Float.parseFloat(System.getProperty("vectorius.test.sharpness", "" + UpscaleSettings.DEFAULT_SHARPNESS));
	private static final Shot[] SHOTS = {Shot.STILL, Shot.MOVE, Shot.TURN, Shot.TILT, Shot.CROSS};
	private static final int KEEP = 4;

	private static final double[] TO_LINEAR = new double[256];

	static {
		for (int i = 0; i < 256; i++) {
			double c = i / 255.0;
			TO_LINEAR[i] = c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		boolean night = Boolean.getBoolean("vectorius.test.night");
		context.runOnClient(mc -> {
			mc.options.enableVsync().set(false);
			mc.options.framerateLimit().set(260);
			mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
			mc.options.cloudStatus().set(CloudStatus.OFF);
		});
		String seed = System.getProperty("vectorius.test.natural");
		var builder = context.worldBuilder();
		if (seed != null) {
			builder.setUseConsistentSettings(false).adjustSettings(settings -> {
				settings.setSeed(seed);
				settings.setGenerateStructures(false);
			});
		}
		try (TestSingleplayerContext world = builder.create()) {
			Files.createDirectories(OUT);
			if (seed == null) {
				TestScene.build(world);
			} else {
				TestScene.natural(context, world);
			}
			var server = world.getServer();
			if (night && seed != null) {
				server.runCommand("time set 18000");
			} else if (night) {
				server.runCommand("time set 18000");
				for (int x = -12; x <= 12; x += 6) {
					server.runCommand("setblock %d -60 3 sea_lantern".formatted(x));
					server.runCommand("setblock %d -60 0 torch".formatted(x + 1));
				}
				server.runCommand("fill 4 -61 10 7 -61 13 lava");
			}
			world.getConnection().waitForChunksRender();
			context.waitTicks(SHADER ? 200 : 60);
			server.runCommand("tick freeze");
			ShaderClock.strength = 0;
			context.waitTicks(20);

			context.getInput().resizeWindow(WIDTH * 2, HEIGHT * 2);
			context.runOnClient(mc -> PackAntiAliasing.override(true));
			use(context, Method.OFF, Quality.NATIVE, 0, Upscaler.Fault.NONE);
			context.waitTicks(SHADER ? 60 : 1);
			for (Shot shot : SHOTS) {
				int index = 0;
				for (NativeImage big : pictures(context, shot, KEEP)) {
					save(half(big), "big", shot, index++);
				}
			}
			context.getInput().resizeWindow(WIDTH, HEIGHT);
			context.waitTicks(SHADER ? 40 : 1);
			use(context, Method.BUILT_IN, Quality.NATIVE, 0, Upscaler.Fault.NONE);
			// Sixteen views can show textures two levels sharper than one without any of them flickering.
			for (boolean sharp : new boolean[] {false, true}) {
				context.runOnClient(mc -> Vectorius.upscaler().setExtraMipBias(sharp ? -2F : null));
				double[] sum = new double[WIDTH * HEIGHT * 3];
				for (int i = 0; i < 16; i++) {
					Jitter jitter = new Jitter((i % 4 + 0.5F) / 4 - 0.5F, (i / 4 + 0.5F) / 4 - 0.5F, WIDTH, HEIGHT);
					context.runOnClient(mc -> Vectorius.upscaler().setPlain(jitter));
					add(sum, pictures(context, Shot.STILL, 1).getFirst());
				}
				save(average(sum, 16), sharp ? "truth" : "views", Shot.STILL, KEEP - 1);
			}
			context.runOnClient(mc -> {
				Vectorius.upscaler().setPlain(null);
				Vectorius.upscaler().setExtraMipBias(Upscaler.MIP_BIAS);
			});
			context.runOnClient(mc -> PackAntiAliasing.override(null));

			if (System.getProperty("vectorius.test.ways", "").equals("reference")) {
				return;
			}
			take(context, "off", Method.OFF, Quality.NATIVE, 0, Upscaler.Fault.NONE);
			Map<String, Method> methods = new LinkedHashMap<>();
			methods.put("fsr4", Method.FSR);
			methods.put("fsr3", Method.FSR3);
			methods.put("xess", Method.XESS);
			methods.put("own", Method.BUILT_IN);
			methods.put("fsr1", Method.FSR1);
			String only = System.getProperty("vectorius.test.ways", "all");
			// Methods, as in "fsr4", or only one of their qualities, as in "fsr4-quality,own-quality".
			List<String> chosen = List.of(only.split(","));
			if (only.equals("signs")) {
				for (String name : List.of("fsr4", "fsr3", "xess", "own")) {
					for (Upscaler.Fault fault : List.of(Upscaler.Fault.NONE, Upscaler.Fault.JITTER_X_REVERSED, Upscaler.Fault.JITTER_Y_REVERSED, Upscaler.Fault.NO_VECTORS)) {
						take(context, name + "-" + fault.name().toLowerCase(Locale.ROOT), methods.get(name), Quality.QUALITY, 0.7F, fault);
					}
				}
				return;
			}
			if (only.equals("jump")) {
				for (String name : List.of("fsr4", "fsr3", "xess", "own")) {
					use(context, methods.get(name), Quality.QUALITY, UpscaleSettings.DEFAULT_SHARPNESS, Upscaler.Fault.NONE);
					for (Shot shot : List.of(Shot.JUMP, Shot.JUMP_RESET)) {
						int index = 0;
						for (NativeImage image : pictures(context, shot, 16)) {
							save(image.getPixels(), name, shot, index++);
						}
					}
					save(pictures(context, Shot.STILL, 1).getFirst().getPixels(), name, Shot.STILL, KEEP - 1);
				}
				return;
			}
			if (only.equals("taa")) {
				// "off" above had the filter of the pack. Without it, and with ours in its place:
				context.runOnClient(mc -> PackAntiAliasing.override(true));
				take(context, "none", Method.OFF, Quality.NATIVE, 0, Upscaler.Fault.NONE);
				context.runOnClient(mc -> PackAntiAliasing.override(null));
				for (String name : List.of("fsr4", "fsr3", "xess", "own")) {
					take(context, name + "-native-s0", methods.get(name), Quality.NATIVE, 0, Upscaler.Fault.NONE);
					take(context, name + "-native", methods.get(name), Quality.NATIVE, UpscaleSettings.DEFAULT_SHARPNESS, Upscaler.Fault.NONE);
					take(context, name + "-quality", methods.get(name), Quality.QUALITY, UpscaleSettings.DEFAULT_SHARPNESS, Upscaler.Fault.NONE);
				}
				return;
			}
			if (only.equals("tune")) {
				for (String name : List.of("fsr4", "fsr3", "xess", "own")) {
					for (Quality quality : List.of(Quality.QUALITY, Quality.PERFORMANCE)) {
						for (Float bias : new Float[] {null, 0F, -0.5F, -1F, -1.5F}) {
							context.runOnClient(mc -> Vectorius.upscaler().setExtraMipBias(bias));
							take(context, name + "-" + quality.name().toLowerCase(Locale.ROOT) + "-mip" + bias, methods.get(name), quality, 0, Upscaler.Fault.NONE);
						}
					}
				}
				return;
			}
			if (only.equals("sharpness")) {
				for (String name : methods.keySet()) {
					for (float sharpness : new float[] {0, 0.3F, 0.5F, 0.7F, 0.85F, 1}) {
						take(context, name + "-quality-s" + Math.round(sharpness * 100), methods.get(name), Quality.QUALITY, sharpness, Upscaler.Fault.NONE);
					}
				}
				return;
			}
			Map<Integer, String> seen = new LinkedHashMap<>();
			for (var method : methods.entrySet()) {
				for (Quality quality : Quality.PRESETS) {
					String name = method.getKey() + "-" + quality.name().toLowerCase(Locale.ROOT);
					if (!only.equals("all") && !chosen.contains(name) && !chosen.contains(method.getKey())) {
						continue;
					}
					int hash = take(context, name, method.getValue(), quality, SHARPNESS, Upscaler.Fault.NONE);
					String same = seen.put(hash, name);
					if (same != null) {
						throw new AssertionError(name + " and " + same + " gave the very same picture: one of them did nothing");
					}
				}
			}
		} catch (IOException e) {
			throw new AssertionError(e);
		} finally {
			ShaderClock.strength = 1;
		}
	}

	/** Returns something that two different pictures do not share. */
	private static int take(ClientGameTestContext context, String name, Method method, Quality quality, float sharpness, Upscaler.Fault fault) {
		use(context, method, quality, sharpness, fault);
		int hash = 0;
		for (Shot shot : SHOTS) {
			int index = 0;
			for (NativeImage image : pictures(context, shot, KEEP)) {
				int[] pixels = image.getPixels();
				hash = 31 * hash + Arrays.hashCode(pixels);
				save(pixels, name, shot, index++);
			}
		}
		LOG.info("RESULT quality: {} with {}", name, context.<String, RuntimeException>computeOnClient(mc -> Vectorius.upscaler().methodName()));
		return hash;
	}

	private static void use(ClientGameTestContext context, Method method, Quality quality, float sharpness, Upscaler.Fault fault) {
		context.runOnClient(mc -> {
			Upscaler upscaler = Vectorius.upscaler();
			upscaler.settings().method = method;
			upscaler.settings().quality = quality;
			upscaler.settings().sharpness = sharpness;
			upscaler.setFault(fault);
			upscaler.settingsChanged();
		});
		context.waitTicks(SHADER ? 40 : 10);
	}

	private static List<NativeImage> pictures(ClientGameTestContext context, Shot shot, int keep) {
		context.runOnClient(mc -> FramePath.start(90 + keep, shot, keep));
		context.waitFor(mc -> FramePath.pictures() != null, 600);
		return FramePath.pictures();
	}

	private static void add(double[] sum, NativeImage image) {
		int[] pixels = image.getPixels();
		for (int i = 0; i < pixels.length; i++) {
			for (int c = 0; c < 3; c++) {
				sum[i * 3 + c] += TO_LINEAR[pixels[i] >> 8 * c & 255];
			}
		}
	}

	private static int[] average(double[] sum, int count) {
		int[] result = new int[sum.length / 3];
		for (int i = 0; i < result.length; i++) {
			for (int c = 0; c < 3; c++) {
				double linear = sum[i * 3 + c] / count;
				double encoded = linear <= 0.0031308 ? linear * 12.92 : 1.055 * Math.pow(linear, 1 / 2.4) - 0.055;
				result[i] |= (int) Math.round(encoded * 255) << 8 * c;
			}
		}
		return result;
	}

	/** Added up as light, not as the numbers that stand for it. */
	private static int[] half(NativeImage big) {
		int[] from = big.getPixels();
		if (big.getWidth() != WIDTH * 2) {
			throw new AssertionError("The window did not grow: " + big.getWidth());
		}
		double[] sum = new double[WIDTH * HEIGHT * 3];
		for (int i = 0; i < from.length; i++) {
			int to = i / (WIDTH * 2) / 2 * WIDTH + i % (WIDTH * 2) / 2;
			for (int c = 0; c < 3; c++) {
				sum[to * 3 + c] += TO_LINEAR[from[i] >> 8 * c & 255];
			}
		}
		return average(sum, 4);
	}

	private static void save(int[] pixels, String name, Shot shot, int index) {
		try (NativeImage image = new NativeImage(WIDTH, HEIGHT, false)) {
			for (int i = 0; i < pixels.length; i++) {
				image.setPixel(i % WIDTH, i / WIDTH, pixels[i] | 0xFF000000);
			}
			image.writeToFile(OUT.resolve(name + "." + shot.name().toLowerCase(Locale.ROOT) + "." + index + ".png"));
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}
}
