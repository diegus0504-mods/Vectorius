/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.vectorius.Vectorius;
import dev.vectorius.latency.LatencyMode;
import dev.vectorius.latency.LowLatency;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.InactivityFpsLimit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** From reading the mouse until the card is done, with each way of shortening it. They take turns so that all see the same. */
public final class LatencyTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");
	private static final List<String> WAYS = List.of(System.getProperty("vectorius.test.ways", "off,anti_lag,reflex,latencyflex,latencyflex2").split(","));
	private static final int ROUNDS = Integer.getInteger("vectorius.test.rounds", 4);
	private static final int SETTLE = Integer.getInteger("vectorius.test.settle", Math.min(60, 240 / ROUNDS));
	private static final int TICKS = Math.max(4, 160 / ROUNDS);

	private static final class Bucket implements LowLatency.Listener {
		final List<Double> latency = new ArrayList<>();
		final List<Double> frames = new ArrayList<>();
		int impossible;
		long last;

		@Override
		public void done(long frame, long begin, long submitted, long done) {
			if (last != 0) {
				latency.add((done - begin) / 1e6);
				frames.add((done - last) / 1e6);
			}
			last = done;
			// The card can not be done before it was given the work, nor later than it says so.
			if (done < submitted || done > System.nanoTime()) {
				impossible++;
			}
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		String[] scenes = System.getProperty("vectorius.test.latency").split(",");
		LOG.info("RESULT backend: {}, automatic: {}", context.<String, RuntimeException>computeOnClient(mc -> RenderSystem.getDevice().getDeviceInfo().backendName()),
			context.computeOnClient(mc -> LowLatency.resolve(LatencyMode.AUTO)));
		// Otherwise the game goes down to 30 FPS after a minute without anybody touching it.
		context.runOnClient(mc -> mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED));
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			var server = world.getServer();
			server.runCommand("gamemode spectator @a");
			server.runCommand("time set noon");
			server.runCommand("gamerule spawn_mobs false");
			for (int i = 0; i < 100; i++) {
				server.runCommand("summon %s %d -60 %d {NoAI:1b,Silent:1b,PersistenceRequired:1b}".formatted(i % 2 == 0 ? "cow" : "husk", i % 20 * 2 - 20, 8 + i / 20 * 3));
			}
			server.runCommand("tp @a 0.5 -55 -2 0 15");
			world.getConnection().waitForChunksRender();
			context.waitTicks(100);
			boolean works = true;
			for (String scene : scenes) {
				works &= measure(context, scene);
			}
			context.runOnClient(mc -> {
				mc.options.enableVsync().set(false);
				mc.options.framerateLimit().set(260);
			});
			if (!works) {
				throw new AssertionError("The clocks or a mode do not work, see the log");
			}
		}
	}

	/** @param scene {@code 1920x1080}, {@code 1920x1080@60} with a limit or {@code 1920x1080@vsync} */
	private static boolean measure(ClientGameTestContext context, String scene) {
		String[] parts = scene.split("@");
		String[] size = parts[0].split("x");
		context.getInput().resizeWindow(Integer.parseInt(size[0]), Integer.parseInt(size[1]));
		boolean vsync = parts.length > 1 && parts[1].equals("vsync");
		context.runOnClient(mc -> {
			mc.options.enableVsync().set(vsync);
			mc.options.framerateLimit().set(parts.length > 1 && !vsync && !parts[1].equals("full") ? Integer.parseInt(parts[1]) : 260);
		});
		if (parts.length > 1 && parts[1].equals("full")) {
			context.runOnClient(mc -> mc.getWindow().setFullscreen(true));
		}
		context.waitTicks(60);
		Map<LatencyMode, Bucket> buckets = new EnumMap<>(LatencyMode.class);
		LatencyMode[] modes = Arrays.stream(LatencyMode.values()).filter(mode -> mode != LatencyMode.AUTO && WAYS.contains(mode.name().toLowerCase(java.util.Locale.ROOT)) && context.computeOnClient(mc -> LowLatency.isAvailable(mode)))
			.toArray(LatencyMode[]::new);
		boolean works = true;
		for (int round = 0; round < ROUNDS; round++) {
			for (int i = 0; i < modes.length; i++) {
				LatencyMode mode = modes[(i + round) % modes.length];
				context.runOnClient(mc -> Vectorius.upscaler().settings().latency = mode);
				context.waitTicks(SETTLE);
				Bucket bucket = buckets.computeIfAbsent(mode, ignored -> new Bucket());
				context.runOnClient(mc -> {
					bucket.last = 0;
					LowLatency.listener = bucket;
				});
				context.waitTicks(TICKS);
				context.runOnClient(mc -> LowLatency.listener = null);
				works &= context.computeOnClient(mc -> Vectorius.latency().running()) == mode;
				if (ROUNDS <= 4) {
					LOG.info("RESULT {} {} round {}: median {} ms", scene, mode, round, number(FrameTimer.percentile(bucket.latency.subList(bucket.latency.size() * round / (round + 1), bucket.latency.size()), 0.5)));
				}
			}
		}
		for (LatencyMode mode : modes) {
			Bucket bucket = buckets.get(mode);
			double frame = bucket.frames.stream().mapToDouble(d -> d).average().orElse(0);
			double steps = 0;
			for (int i = 1; i < bucket.frames.size(); i++) {
				steps += Math.abs(bucket.frames.get(i) - bucket.frames.get(i - 1));
			}
			LOG.info("RESULT {} {}: latency {} ms (95 %: {}), {} FPS (1 % slowest: {}), uneven {} ms, {} frames, impossible {}", scene, mode,
				number(bucket.latency.stream().mapToDouble(d -> d).average().orElse(0)), number(FrameTimer.percentile(bucket.latency, 0.95)),
				number(1000 / frame), number(1000 / FrameTimer.percentile(bucket.frames, 0.99)), number(steps / Math.max(1, bucket.frames.size() - 1)),
				bucket.latency.size(), bucket.impossible);
			works &= bucket.latency.size() > 100 && bucket.impossible * 100 <= bucket.latency.size();
		}
		return works;
	}

	private static String number(double value) {
		return String.format(java.util.Locale.ROOT, "%.2f", value);
	}
}
