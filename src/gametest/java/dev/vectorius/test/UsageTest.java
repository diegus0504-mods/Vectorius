/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import dev.vectorius.Vectorius;
import dev.vectorius.gui.UpscaleScreen;
import dev.vectorius.upscale.UpscaleSettings;
import dev.vectorius.upscale.UpscaleSettings.Method;
import dev.vectorius.upscale.UpscaleSettings.Quality;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CloudStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** What a player does with the upscaler: change it, resize the window, travel. The picture has to look like the one without it. */
public final class UsageTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");
	private static final int LOADING = Boolean.getBoolean("vectorius.test.shader") ? 60 : 10;

	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(mc -> mc.options.cloudStatus().set(CloudStatus.OFF));
		// The picture without upscaling has it.
		context.runOnClient(mc -> Vectorius.upscaler().settings().shaderVignette = true);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			var server = world.getServer();
			server.runCommand("gamemode creative @a");
			server.runCommand("time set 3000");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("item replace entity @a weapon.mainhand with diamond_sword");
			server.runCommand("fill -8 -60 12 8 -54 12 bookshelf");
			server.runCommand("fill -3 -60 5 -2 -58 5 glass");
			server.runCommand("summon husk 0 -60 6 {NoAI:1b,Silent:1b,Glowing:1b,PersistenceRequired:1b}");
			server.runCommand("summon sheep 3 -60 5 {NoAI:1b,Silent:1b,Glowing:1b,PersistenceRequired:1b}");
			server.runCommand("tp @a 0.5 -60 0.5 0 0");
			world.getConnection().waitForChunksRender();
			context.waitTicks(40);

			int[][] sizes = {{1280, 720}, {1000, 700}, {641, 357}, {1600, 900}, {1280, 720}, {641, 357}, {1000, 700}, {1600, 900}, {1280, 720}, {1000, 700}};
			Method[] methods = {Method.AUTO, Method.BUILT_IN, Method.AUTO, Method.FSR,
				Method.FSR3, Method.XESS, Method.XESS, Method.FSR1, Method.FSR1, Method.DLSS};
			Quality[] qualities = {Quality.QUALITY, Quality.PERFORMANCE, Quality.ULTRA_PERFORMANCE, Quality.NATIVE,
				Quality.BALANCED, Quality.ULTRA_PERFORMANCE, Quality.NATIVE, Quality.QUALITY, Quality.NATIVE, Quality.QUALITY};
			for (int i = 0; i < sizes.length; i++) {
				context.getInput().resizeWindow(sizes[i][0], sizes[i][1]);
				use(context, Method.OFF, Quality.NATIVE);
				Path off = picture(context, "usage-" + i + "-off");
				use(context, methods[i], qualities[i]);
				Path on = picture(context, "usage-" + i + "-on");
				compare("size " + sizes[i][0] + "x" + sizes[i][1] + " " + methods[i] + " " + qualities[i], off, on, qualities[i] == Quality.ULTRA_PERFORMANCE ? 20 : 24);
			}
			// Another size while it works, without turning it off.
			context.getInput().resizeWindow(1280, 720);
			context.waitTicks(LOADING);
			Path resized = picture(context, "usage-resized");
			use(context, Method.OFF, Quality.NATIVE);
			Path plain = picture(context, "usage-resized-off");
			compare("resized while on", plain, resized, 24);

			// From one to another, and another size while each works.
			for (Method method : new Method[] {Method.FSR3, Method.XESS, Method.FSR1, Method.FSR, Method.BUILT_IN}) {
				use(context, method, Quality.QUALITY);
				context.getInput().resizeWindow(1100, 650);
				context.waitTicks(LOADING);
				context.getInput().resizeWindow(1280, 720);
				context.waitTicks(LOADING);
				compare("resized with " + method, plain, picture(context, "usage-resized-" + method), 24);
			}
			use(context, Method.OFF, Quality.NATIVE);

			UpscaleSettings settings = Vectorius.upscaler().settings();
			context.getInput().pressKey(InputConstants.KEY_F8);
			context.waitForScreen(UpscaleScreen.class);
			context.waitTicks(5);
			picture(context, "usage-screen");
			// Off -> Automatic
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(2);
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(LOADING);
			require(context.computeOnClient(mc -> settings.method) == Method.AUTO, "the screen did not change the upscaler");
			require(context.computeOnClient(mc -> Vectorius.upscaler().isDrawing()), "not upscaling after leaving the screen");
			picture(context, "usage-after-screen");

			use(context, Method.DLSS, Quality.QUALITY);
			context.getInput().pressKey(InputConstants.KEY_F8);
			context.waitForScreen(UpscaleScreen.class);
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.waitTicks(20);
			picture(context, "usage-screen-dlss");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			use(context, Method.AUTO, Quality.QUALITY);

			context.runOnClient(mc -> {
				Vectorius.upscaler().settings().setScale(43);
				Vectorius.upscaler().settingsChanged();
			});
			context.getInput().resizeWindow(1600, 900);
			context.waitTicks(LOADING);
			context.getInput().pressKey(InputConstants.KEY_F7);
			context.waitTicks(40);
			context.runOnClient(mc -> LOG.info("RESULT usage: the panel says {}", Vectorius.panel().lines().stream().map(line -> line.getString()).toList()));
			context.runOnClient(mc -> require(Vectorius.panel().lines().size() >= 5, "the panel does not say all"));
			picture(context, "usage-panel");
			context.getInput().pressKey(InputConstants.KEY_F7);
			context.waitTicks(20);
			picture(context, "usage-comparison");
			context.getInput().pressKey(InputConstants.KEY_F7);
			context.waitTicks(5);
			picture(context, "usage-no-panel");
			use(context, Method.AUTO, Quality.QUALITY);

			server.runCommand("weather rain");
			context.waitTicks(60);
			picture(context, "usage-rain");
			server.runCommand("execute in the_nether run tp @a 0.5 80 0.5");
			context.waitTicks(100);
			picture(context, "usage-nether");
			server.runCommand("execute in overworld run tp @a 0.5 -60 0.5 0 0");
			context.waitTicks(60);
			picture(context, "usage-back");
			LOG.info("RESULT usage: finished with {}", context.<String, RuntimeException>computeOnClient(mc -> Vectorius.upscaler().methodName()));
		}
	}

	/** Without the chat, which fades out by itself between two pictures. */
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
		context.waitTicks(LOADING);
	}

	private static void compare(String what, Path off, Path on, double least) {
		try (NativeImage a = NativeImage.read(Files.newInputStream(off)); NativeImage b = NativeImage.read(Files.newInputStream(on))) {
			require(a.getWidth() == b.getWidth() && a.getHeight() == b.getHeight(), what + ": another size");
			int[] first = a.getPixels();
			int[] second = b.getPixels();
			double sum = 0;
			for (int i = 0; i < first.length; i++) {
				for (int shift = 0; shift < 24; shift += 8) {
					int d = (first[i] >> shift & 255) - (second[i] >> shift & 255);
					sum += d * d;
				}
			}
			double psnr = 10 * Math.log10(255.0 * 255.0 * first.length * 3 / Math.max(sum, 1));
			LOG.info(String.format(Locale.ROOT, "RESULT usage: %s, %dx%d, %.1f dB from native", what, a.getWidth(), a.getHeight(), psnr));
			require(psnr > least, what + ": does not look like the picture without upscaling");
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
