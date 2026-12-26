/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import dev.vectorius.Vectorius;
import dev.vectorius.frames.FrameGeneration;
import dev.vectorius.frames.FrameMethod;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Shows pictures between frames for real: how many, how evenly, how late, and whether it survives whatever happens to the window. */
public final class FramesTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");
	private static final boolean SHADER = Boolean.getBoolean("vectorius.test.shader");
	private static final int TICKS = 80;
	private static final FrameMethod METHOD = FrameMethod.read(System.getProperty("vectorius.test.generator", "built_in"));

	private static final class Seen implements FrameGeneration.Listener {
		final List<Double> toReal = new ArrayList<>();
		final List<Double> toGenerated = new ArrayList<>();
		final List<Double> waits = new ArrayList<>();
		long last;

		@Override
		public synchronized void shown(boolean generated, long ready, long time) {
			if (last != 0) {
				(generated ? toGenerated : toReal).add((time - last) / 1e6);
			}
			if (!generated) {
				waits.add((time - ready) / 1e6);
			}
			last = time;
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			Vectorius.frames().setAlways(true);
			mc.options.enableVsync().set(false);
			mc.options.framerateLimit().set(260);
			mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
		});
		String[] size = System.getProperty("vectorius.test.size", "2560x1440").split("x");
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			if (!context.computeOnClient(mc -> Vectorius.frames().isAvailable())) {
				throw new AssertionError("Not available here");
			}
			TestScene.build(world);
			world.getServer().runCommand("gamemode creative @a");
			world.getServer().runCommand("give @a diamond_sword");
			world.getConnection().waitForChunksRender();
			context.getInput().resizeWindow(Integer.parseInt(size[0]), Integer.parseInt(size[1]));
			if (Boolean.getBoolean("vectorius.test.full")) {
				context.runOnClient(mc -> mc.getWindow().setFullscreen(true));
			}
			context.waitTicks(SHADER ? 160 : 60);
			LOG.info("RESULT size {}", context.<String, RuntimeException>computeOnClient(mc -> mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight()));
			boolean brief = System.getProperty("vectorius.test.ways", "").equals("brief");
			for (int round = 0; round < 1; round++) {
				frames(context, false);
				measure(context, "off", false);
				frames(context, true);
				measure(context, "on", true);
			}
			if (brief) {
				frames(context, false);
				return;
			}
			context.runOnClient(mc -> {
				Vectorius.frames().setAlways(false);
				LOG.info("RESULT the screen has {} Hz, delay {}", Vectorius.frames().refresh(), Vectorius.frames().delay());
			});
			context.waitTicks(20);
			FrameTimer.Bucket free = new FrameTimer.Bucket();
			context.runOnClient(mc -> FrameTimer.record(free));
			context.waitTicks(40);
			context.runOnClient(mc -> {
				FrameTimer.record(null);
				LOG.info("RESULT on, not forced: {} FPS of the game, enough: {}", number(1000 / FrameTimer.percentile(free.frameMs, 0.5)), Vectorius.frames().isEnough());
				Vectorius.frames().setAlways(true);
			});
			context.runOnClient(mc -> mc.options.enableVsync().set(true));
			context.waitTicks(40);
			measure(context, "on, vsync", true);
			frames(context, false);
			measure(context, "off, vsync", false);
			frames(context, true);
			context.runOnClient(mc -> {
				mc.options.enableVsync().set(false);
				mc.options.framerateLimit().set(60);
			});
			context.waitTicks(40);
			measure(context, "on, limited to 60", true);
			context.runOnClient(mc -> mc.options.framerateLimit().set(260));

			for (int i = 0; i < 6; i++) {
				frames(context, i % 2 == 0);
				context.waitTicks(3);
			}
			frames(context, true);
			for (int[] window : new int[][] {{1280, 720}, {1900, 1000}, {854, 480}, {1920, 1080}}) {
				context.getInput().resizeWindow(window[0], window[1]);
				context.waitTicks(8);
			}
			alive(context, "resizing");
			for (int i = 0; i < 2; i++) {
				boolean full = i == 0;
				context.runOnClient(mc -> mc.getWindow().setFullscreen(full));
				context.waitTicks(40);
				alive(context, full ? "fullscreen" : "window");
			}
			context.runOnClient(mc -> mc.gui.setScreen(new InventoryScreen(mc.player)));
			context.waitTicks(20);
			alive(context, "a screen");
			context.runOnClient(mc -> mc.gui.setScreen(new PauseScreen(true)));
			context.waitTicks(10);
			alive(context, "pausing");
			if (context.computeOnClient(mc -> mc.isPaused() && Vectorius.frames().isDrawing())) {
				throw new AssertionError("There is nothing to make while the game is paused");
			}
			context.runOnClient(mc -> mc.gui.setScreen(null));
			context.waitTicks(10);
			if (!context.computeOnClient(mc -> Vectorius.frames().isDrawing())) {
				throw new AssertionError("No pictures between frames after the pause");
			}
			world.getServer().runCommand("execute in the_nether run tp @a 0 100 0");
			context.waitTicks(60);
			alive(context, "another dimension");
		}
		context.waitTicks(20);
		alive(context, "the title screen");
	}

	private static void frames(ClientGameTestContext context, boolean on) {
		context.runOnClient(mc -> Vectorius.upscaler().settings().frames = on ? METHOD : FrameMethod.OFF);
		context.waitTicks(20);
	}

	private static void alive(ClientGameTestContext context, String after) {
		long before = context.computeOnClient(mc -> Vectorius.frames().shown());
		context.waitTicks(10);
		long now = context.computeOnClient(mc -> Vectorius.frames().shown());
		boolean available = context.computeOnClient(mc -> Vectorius.frames().isAvailable());
		LOG.info("RESULT after {}: {} pictures", after, now - before);
		if (!available || now <= before) {
			throw new AssertionError("Nothing is shown after " + after);
		}
	}

	private static void measure(ClientGameTestContext context, String name, boolean on) {
		Seen seen = new Seen();
		long begin = System.nanoTime();
		context.runOnClient(mc -> {
			Vectorius.frames().listen(seen);
			Vectorius.latency().setMeasuring(true);
			Vectorius.frames().setMeasuring(true);
		});
		FrameTimer.Bucket game = new FrameTimer.Bucket();
		context.runOnClient(mc -> FrameTimer.record(game));
		long before = context.computeOnClient(mc -> Vectorius.frames().shown());
		context.waitTicks(TICKS);
		context.runOnClient(mc -> FrameTimer.record(null));
		double seconds = (System.nanoTime() - begin) / 1e9;
		context.runOnClient(mc -> Vectorius.frames().listen(null));
		long pictures = context.computeOnClient(mc -> Vectorius.frames().shown()) - before;
		double latency = context.computeOnClient(mc -> Vectorius.latency().milliseconds());
		double cost = context.computeOnClient(mc -> Vectorius.frames().cost());
		if (!on) {
			LOG.info("RESULT {}: {} FPS, latency {} ms", name, number(1000 / game.frameMs.stream().mapToDouble(d -> d).average().orElseThrow()), number(latency));
			return;
		}
		String maker = context.computeOnClient(mc -> Vectorius.frames().methodName());
		LOG.info("RESULT made by {}", maker);
		MiddleTest.requireMaker(METHOD, maker);
		if (METHOD == FrameMethod.XESS) {
			// It shows them itself, and nobody sees when.
			LOG.info("RESULT {}: {} FPS of the game, {} shown; latency {} ms and about {} ms more until it is shown", name,
				number(1000 / game.frameMs.stream().mapToDouble(d -> d).average().orElseThrow()), number(pictures / seconds), number(latency), number(context.computeOnClient(mc -> Vectorius.frames().delay())));
			// It only counts those it says it has made.
			if (pictures < game.frameMs.size() * 1.9) {
				throw new AssertionError("Not every frame got its picture: " + pictures + " shown for " + game.frameMs.size());
			}
			return;
		}
		synchronized (seen) {
			LOG.info("RESULT {}: {} FPS of the game, {} shown; until the generated one {} ms (5-95 %: {}-{}), until the real one {} ms ({}-{}); latency {} ms and {} ms more until it is shown, making one {} ms", name,
				number(1000 / game.frameMs.stream().mapToDouble(d -> d).average().orElseThrow()), number((seen.toReal.size() + seen.toGenerated.size()) / seconds),
				number(FrameTimer.percentile(seen.toGenerated, 0.5)), number(FrameTimer.percentile(seen.toGenerated, 0.05)), number(FrameTimer.percentile(seen.toGenerated, 0.95)),
				number(FrameTimer.percentile(seen.toReal, 0.5)), number(FrameTimer.percentile(seen.toReal, 0.05)), number(FrameTimer.percentile(seen.toReal, 0.95)),
				number(latency), number(FrameTimer.percentile(seen.waits, 0.5)), number(cost));
			if (seen.toGenerated.size() < seen.toReal.size() * 0.95) {
				throw new AssertionError("Not every frame got its picture: " + seen.toGenerated.size() + " of " + seen.toReal.size());
			}
		}
	}

	private static String number(double value) {
		return String.format(Locale.ROOT, "%.2f", value);
	}
}
