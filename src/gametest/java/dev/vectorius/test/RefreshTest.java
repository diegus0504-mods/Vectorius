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
import dev.vectorius.upscale.UpscaleSettings.Method;
import dev.vectorius.upscale.UpscaleSettings.Quality;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.irisshaders.iris.Iris;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** After changing anything, turning the upscaler off and on again must not make the picture any better. */
public final class RefreshTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");
	private static final boolean SHADER = Boolean.getBoolean("vectorius.test.shader");
	private static final int LOADING = SHADER ? 80 : 30;

	private final List<String> failures = new ArrayList<>();
	private Method method = Method.AUTO;
	private double untouched;

	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(mc -> mc.options.cloudStatus().set(CloudStatus.OFF));
		context.getInput().resizeWindow(1280, 720);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			var server = world.getServer();
			server.runCommand("gamemode creative @a");
			server.runCommand("time set 3000");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("item replace entity @a weapon.mainhand with diamond_sword");
			server.runCommand("fill -8 -60 12 8 -54 12 bookshelf");
			server.runCommand("fill -7 -61 3 7 -61 9 water");
			server.runCommand("fill -7 -62 3 7 -62 9 sand");
			server.runCommand("fill -3 -60 5 -2 -58 5 light_blue_stained_glass");
			server.runCommand("fill 2 -62 5 3 -58 6 oak_log");
			server.runCommand("tp @a 0.5 -60 0.5 0 12");
			world.getConnection().waitForChunksRender();
			context.waitTicks(40);

			// Both take long: each can go in a game of its own.
			Method[] all = switch (System.getProperty("vectorius.test.ways", "")) {
				case "auto" -> new Method[] {Method.AUTO};
				case "own" -> new Method[] {Method.BUILT_IN};
				default -> new Method[] {Method.AUTO, Method.BUILT_IN};
			};
			for (Method tried : all) {
				method = tried;
				use(context, Method.OFF, Quality.QUALITY);
				use(context, tried, Quality.QUALITY);
				check(context, "nothing", mc -> { });
				check(context, "video settings", mc -> {
					mc.options.renderDistance().set(6);
				});
				if (SHADER) {
					check(context, "shader settings", mc -> reload());
					check(context, "shaders off and on", mc -> {
						Iris.getIrisConfig().setShadersEnabled(false);
						reload();
						Iris.getIrisConfig().setShadersEnabled(true);
						reload();
					});
				}
				check(context, "quality", mc -> {
					Vectorius.upscaler().settings().quality = Quality.PERFORMANCE;
					Vectorius.upscaler().settingsChanged();
				});
				check(context, "native", mc -> {
					Vectorius.upscaler().settings().quality = Quality.NATIVE;
					Vectorius.upscaler().settingsChanged();
				});
				if (SHADER) {
					check(context, "shader vignette", RefreshTest::toggleVignette);
					check(context, "no shader vignette", RefreshTest::toggleVignette);
					check(context, "native, shader settings", mc -> reload());
				}
				check(context, "resource packs", mc -> mc.reloadResourcePacks());
				server.runCommand("execute in the_nether run tp @a 0.5 80 0.5");
				context.waitTicks(60);
				server.runCommand("execute in overworld run tp @a 0.5 -60 0.5 0 12");
				context.waitTicks(40);
				check(context, "travelling", mc -> { });
			}
		}
		if (!failures.isEmpty()) {
			throw new AssertionError("turning it off and on helps after: " + failures);
		}
	}

	private static void toggleVignette(Minecraft mc) {
		Vectorius.upscaler().settings().shaderVignette ^= true;
		Vectorius.upscaler().settingsChanged();
	}

	private static void reload() {
		try {
			Iris.reload();
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private void check(ClientGameTestContext context, String name, Consumer<Minecraft> change) {
		context.runOnClient(change::accept);
		context.waitTicks(2);
		context.waitFor(mc -> mc.gui.overlay() == null, 20 * 60);
		context.waitTicks(LOADING);
		String file = "refresh-" + method.name().toLowerCase(Locale.ROOT) + "-" + name.replaceAll("[^a-z]+", "-");
		Quality quality = context.computeOnClient(mc -> Vectorius.upscaler().settings().quality);
		Path changed = picture(context, file);
		use(context, Method.OFF, quality);
		use(context, method, quality);
		Path fresh = picture(context, file + "-fresh");
		use(context, Method.OFF, quality);
		use(context, method, quality);
		Path again = picture(context, file + "-again");
		double usual = likeness(fresh, again);
		double after = likeness(changed, fresh);
		// Water, clouds and leaves go on moving, and the first pair says how much that is.
		if (name.equals("nothing")) {
			untouched = after;
		}
		boolean good = after > untouched - 4;
		LOG.info(String.format(Locale.ROOT, "RESULT refresh %s, %s: %.1f dB from a fresh start, %.1f dB between two of those%s", method, name, after, usual, good ? "" : " FAILED"));
		if (!good) {
			failures.add(method + " " + name);
		}
	}

	private static Path picture(ClientGameTestContext context, String name) {
		context.runOnClient(mc -> mc.gui.hud.getChat().clearMessages(false));
		context.waitTicks(1);
		return context.takeScreenshot(name);
	}

	private static void use(ClientGameTestContext context, Method method, Quality quality) {
		context.runOnClient(mc -> {
			Vectorius.upscaler().settings().method = method;
			Vectorius.upscaler().settings().quality = quality;
			Vectorius.upscaler().settingsChanged();
		});
		context.waitTicks(method == Method.OFF ? 5 : LOADING);
	}

	private static double likeness(Path one, Path other) {
		try (NativeImage a = NativeImage.read(Files.newInputStream(one)); NativeImage b = NativeImage.read(Files.newInputStream(other))) {
			int[] first = a.getPixels();
			int[] second = b.getPixels();
			double sum = 0;
			for (int i = 0; i < first.length; i++) {
				for (int shift = 0; shift < 24; shift += 8) {
					int d = (first[i] >> shift & 255) - (second[i] >> shift & 255);
					sum += d * d;
				}
			}
			return 10 * Math.log10(255.0 * 255.0 * first.length * 3 / Math.max(sum, 1));
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}
}
