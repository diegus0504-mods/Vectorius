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
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static dev.vectorius.test.FrameTimer.percentile;

/** Hundreds of walking mobs. The modes take turns every few ticks so they all see the same scene and machine. */
public final class PerformanceTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");
	private static final int ROUNDS = 10;
	private static final int TICKS = 8;
	private static final int COLUMNS = 20;
	private static final String[] MOBS = {"husk", "pig", "spider", "cow", "creeper", "horse", "sheep", "villager"};

	private enum Mode { OFF, CAMERA, ALL }

	@Override
	public void runTest(ClientGameTestContext context) {
		LOG.info("RESULT backend: {}", context.<String, RuntimeException>computeOnClient(mc -> RenderSystem.getDevice().getDeviceInfo().backendName()));
		String[] size = System.getProperty("vectorius.test.size", "1920x1080").split("x");
		context.getInput().resizeWindow(Integer.parseInt(size[0]), Integer.parseInt(size[1]));
		context.runOnClient(mc -> {
			mc.options.enableVsync().set(false);
			mc.options.framerateLimit().set(260);
			mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
		});
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			var server = world.getServer();
			server.runCommand("gamemode spectator @a");
			server.runCommand("time set noon");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("tp @a 0.5 -48 -8 0 28");
			world.getConnection().waitForChunksRender();
			if ("sky".equals(System.getProperty("vectorius.test.scenes"))) {
				context.runOnClient(mc -> mc.options.cloudStatus().set(CloudStatus.FANCY));
				compare(context, world, "clouds", 0);
				server.runCommand("weather rain");
				context.waitTicks(120);
				compare(context, world, "clouds and rain", 0);
				server.runCommand("weather clear");
				server.runCommand("fill -60 -62 -20 60 -61 60 water");
				server.runCommand("tp @a 0.5 -54 0.5 0 50");
				world.getConnection().waitForChunksRender();
				context.waitTicks(120);
				compare(context, world, "screen full of water, moving", 0);
				context.takeScreenshot("performance");
				return;
			}
			if ("lods".equals(System.getProperty("vectorius.test.scenes"))) {
				// Distant Horizons keeps what was near once, and draws it when the game no longer does.
				context.waitTicks(200);
				context.runOnClient(mc -> {
					mc.options.renderDistance().set(4);
					mc.options.cloudStatus().set(CloudStatus.OFF);
				});
				server.runCommand("tp @a 0.5 -20 -8 0 10");
				context.waitTicks(100);
				compare(context, world, "distant terrain", 0);
				context.takeScreenshot("performance");
				return;
			}
			if ("plants".equals(System.getProperty("vectorius.test.scenes"))) {
				// 15000 blocks of grass and a wood of leaves: packs move every vertex.
				for (int z = -20; z < 100; z += 20) {
					server.runCommand("fill -64 -60 %d 63 -60 %d short_grass".formatted(z, z + 19));
				}
				for (int x = -60; x < 60; x += 8) {
					for (int z = 10; z < 90; z += 8) {
						server.runCommand("fill %d -57 %d %d -54 %d oak_leaves[persistent=true]".formatted(x, z, x + 4, z + 4));
					}
				}
				server.runCommand("tp @a 0.5 -50 -8 0 20");
				world.getConnection().waitForChunksRender();
				context.waitTicks(100);
				compare(context, world, "plants", 0);
				context.takeScreenshot("performance");
				return;
			}
			int mobs = 0;
			for (int target : new int[] {100, 400}) {
				for (; mobs < target; mobs++) {
					server.runCommand("summon %s %d -60 %d {NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:[\"moving\"]}"
						.formatted(MOBS[mobs % MOBS.length], x(mobs), z(mobs)));
				}
				compare(context, world, target + " mobs", 0);
			}
			server.runCommand("fill -24 -60 -2 24 -60 5 chest");
			compare(context, world, "400 mobs, 392 chests, 4000 particles", 60);
			context.takeScreenshot("performance");
		}
	}

	private static int x(int mob) {
		return (int) ((mob % COLUMNS - COLUMNS / 2) * 2.2);
	}

	private static int z(int mob) {
		return 8 + mob / COLUMNS * 2;
	}

	private static void compare(ClientGameTestContext context, TestSingleplayerContext world, String name, int particlesPerTick) {
		Map<Mode, FrameTimer.Bucket> buckets = new EnumMap<>(Mode.class);
		int tick = 0;
		for (int i = 0; i < 80; i++) {
			animate(context, world, tick++, particlesPerTick);
		}
		for (int round = 0; round < ROUNDS; round++) {
			for (int i = 0; i < Mode.values().length; i++) {
				Mode mode = Mode.values()[(i + round) % Mode.values().length];
				FrameTimer.Bucket bucket = buckets.computeIfAbsent(mode, ignored -> new FrameTimer.Bucket());
				context.runOnClient(mc -> {
					Vectorius.renderer().setEnabled(mode != Mode.OFF);
					Vectorius.motion().setEnabled(mode == Mode.ALL);
					Vectorius.handMotion().setEnabled(mode == Mode.ALL);
					FrameTimer.record(bucket);
				});
				for (int t = 0; t < TICKS; t++) {
					if (name.endsWith("moving")) {
						// Standing still, the surface and the bottom have the same vector and there is nothing to choose.
						// By speed and not by position, which would only change once per tick and not in every frame.
						double speed = tick / 20 % 2 == 0 ? 0.3 : -0.3;
						context.runOnClient(mc -> mc.player.setDeltaMovement(speed, 0, 0));
					}
					animate(context, world, tick++, particlesPerTick);
				}
				if (mode == Mode.ALL && round == 0) {
					int vertices = context.computeOnClient(mc -> Vectorius.motion().capacity());
					LOG.info("RESULT {}: {} vertices tracked", name, vertices);
				}
				context.runOnClient(mc -> FrameTimer.record(null));
			}
		}
		for (Mode mode : Mode.values()) {
			FrameTimer.Bucket bucket = buckets.get(mode);
			LOG.info(String.format(Locale.ROOT, "RESULT %s | %-6s render cpu %.2f ms (p95 %.2f, p99 %.2f), frame %.2f ms (slowest 1%% %.2f), passes cpu %.3f gpu %.3f ms, garbage %.0f KB, %d frames",
				name, mode, percentile(bucket.renderMs, 0.5), percentile(bucket.renderMs, 0.95), percentile(bucket.renderMs, 0.99),
				percentile(bucket.frameMs, 0.5), slowestPercent(bucket.frameMs),
				percentile(bucket.passCpuMs, 0.5), percentile(bucket.passGpuMs, 0.5), percentile(bucket.allocatedKb, 0.5), bucket.renderMs.size()));
		}
	}

	private static double slowestPercent(List<Double> times) {
		return times.stream().mapToDouble(Double::doubleValue).sorted().skip(times.size() * 99L / 100).average().orElse(0);
	}

	private static void animate(ClientGameTestContext context, TestSingleplayerContext world, int tick, int particles) {
		if (particles > 0) {
			world.getServer().runCommand("particle end_rod 0 -56 16 14 2 6 0 " + particles + " force");
		}
		world.getServer().runOnServer(server -> {
			int i = 0;
			for (Entity entity : world.getConnection().getServerLevel().getAllEntities()) {
				if (entity.entityTags().contains("moving")) {
					double angle = tick * 0.2 + i;
					entity.setPos(x(i) + Math.cos(angle) * 0.9, -60, z(i) + Math.sin(angle) * 0.9);
					entity.setYRot((float) Math.toDegrees(angle));
					entity.setYHeadRot((float) Math.toDegrees(angle));
					i++;
				}
			}
		});
		context.waitTick();
	}
}
