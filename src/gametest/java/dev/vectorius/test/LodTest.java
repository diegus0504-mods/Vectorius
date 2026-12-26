/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import com.mojang.blaze3d.systems.RenderSystem;
import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.core.config.Config;
import dev.vectorius.Vectorius;
import dev.vectorius.render.ReactiveProbe;
import dev.vectorius.render.ReprojectionProbe;
import dev.vectorius.render.ReprojectionProbe.ColorSample;
import dev.vectorius.render.ReprojectionProbe.Sample;
import dev.vectorius.render.TranslucencyProbe;
import dev.vectorius.render.VelocityRenderer;
import dev.vectorius.render.WavingProbe;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.player.LocalPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;

/** Hills that only Distant Horizons draws, because the game stops a few chunks away. */
public final class LodTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");
	private static final int TICKS = 30;
	private static final boolean SHADER = Boolean.getBoolean("vectorius.test.shader");
	private static final boolean CONTROL = Boolean.getBoolean("vectorius.test.nolods");

	private final ReprojectionProbe probe = new ReprojectionProbe();

	private record Result(String name, double lod, double lodShare, double lodHidden, double all, double without, double clouds, double cloudShare, double thin, double speed) {
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		LOG.info("RESULT backend: {}, upscaler {}", context.<String, RuntimeException>computeOnClient(mc -> RenderSystem.getDevice().getDeviceInfo().backendName()),
			System.getProperty("vectorius.upscaler"));
		context.runOnClient(mc -> {
			mc.options.renderDistance().set(4);
			mc.options.cloudStatus().set(CloudStatus.OFF);
		});
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(settings -> {
			settings.setSeed("7");
			settings.setWorldType(settings.getNormalPresetList().getFirst());
		}).create()) {
			var server = world.getServer();
			server.runCommand("gamemode spectator @a");
			server.runCommand("time set 3000");
			server.runCommand("tp @a 0.5 150 0.5 0 6");
			world.getConnection().waitForChunksRender();
			long start = System.nanoTime();
			long wait = Long.getLong("vectorius.test.lodSeconds", 35) * 1_000_000_000L;
			while (System.nanoTime() - start < wait) {
				context.waitTicks(20);
			}
			context.runOnClient(mc -> {
				// Terrain that is still arriving changes under the camera.
				DhApi.Delayed.configs.worldGenerator().enableDistantWorldGeneration().setValue(false, "Vectorius test");
				// It moves the terrain on its own. The upscaler already turns it off.
				Config.Client.Advanced.Graphics.enableAntiAliasing.setApiValueWithoutFiringEvents(false, "Vectorius test");
				Vectorius.renderer().setLods(!CONTROL);
				Vectorius.renderer().setProbes(new VelocityRenderer.Probes(probe, new ReprojectionProbe(), new ReprojectionProbe(), new TranslucencyProbe(), new ReactiveProbe(), new WavingProbe()));
			});
			context.waitTicks(100);
			List<Result> results = new ArrayList<>();
			results.add(measure(context, "lods", (player, tick) -> { }));
			context.takeScreenshot("lods");
			results.add(measure(context, "lods-turn", (player, tick) -> {
				player.setYRot(player.getYRot() + (tick < TICKS / 2 ? 2 : -2));
				player.setXRot(6 + (float) Math.sin(tick * 0.4) * 4);
			}));
			results.add(measure(context, "lods-move", (player, tick) -> player.setPos(player.getX() + 1.5, player.getY() + 0.2, player.getZ() + 1)));
			server.runCommand("tp @a 0.5 150 0.5 0 -25");
			context.waitTicks(20);
			results.add(measure(context, "lods-clouds", (player, tick) -> { }));
			context.takeScreenshot("lods-clouds");
			results.add(measure(context, "lods-clouds-move", (player, tick) -> {
				player.setPos(player.getX() + 1.5, player.getY() + 0.2, player.getZ() + 1);
				player.setYRot(player.getYRot() + 0.5F);
			}));
			context.runOnClient(mc -> {
				Vectorius.renderer().setProbes(null);
				Vectorius.renderer().setDebug(true);
				mc.player.setPos(mc.player.getX() + 1.5, mc.player.getY(), mc.player.getZ());
			});
			context.takeScreenshot("lods-debug");
			context.runOnClient(mc -> Vectorius.renderer().setDebug(false));
			for (Result result : results) {
				require(result.name.contains("clouds") || result.lodShare > 0.05, result.name + ": hardly any distant terrain on screen");
				require(result.lod >= 0.999 && result.all >= 0.999, result.name + ": distant terrain does not land on its previous position");
				require(result.lodHidden < 0.02, result.name + ": too much excused as hidden");
				require(result.clouds >= 0.999, result.name + ": distant clouds do not land on their previous position");
				require(result.thin < 0.01, result.name + ": too many clouds excused as too thin");
				require(!result.name.contains("clouds") || SHADER || result.cloudShare > 0.05, "no distant clouds on screen");
			}
		}
	}

	private Result measure(ClientGameTestContext context, String name, ObjIntConsumer<LocalPlayer> step) {
		context.waitTicks(3);
		probe.drain();
		probe.drainColors();
		for (int i = 0; i < TICKS; i++) {
			int tick = i;
			context.runOnClient(mc -> step.accept(mc.player, tick));
			context.waitTick();
		}
		context.waitTicks(3);
		List<Sample> samples = probe.drain().stream().filter(sample -> sample.scenery() + sample.object() > 1000).toList();
		List<ColorSample> colors = probe.drainColors();
		require(samples.size() >= TICKS / 2, name + ": only " + samples.size() + " usable frames");
		List<Sample> moving = samples.stream().filter(sample -> sample.medianSpeed() > 0.05).toList();
		List<Sample> used = moving.isEmpty() ? samples : moving;
		double pixels = (double) used.size() * ReprojectionProbe.WIDTH * ReprojectionProbe.HEIGHT;
		double lod = sum(used, Sample::lod);
		double scenery = sum(used, Sample::scenery);
		double object = sum(used, Sample::object);
		Result result = new Result(name, lod == 0 ? 1 : sum(used, Sample::lodRight) / (lod - sum(used, Sample::lodHidden)), lod / pixels,
			lod == 0 ? 0 : sum(used, Sample::lodHidden) / lod, scenery == 0 ? 1 : sum(used, Sample::right) / (scenery - sum(used, Sample::hidden)),
			sum(used, Sample::rightWithout) / scenery, object == 0 ? 1 : sum(used, Sample::objectRight) / (object - sum(used, Sample::objectHidden)), object / pixels, sum(used, Sample::newborn) / pixels,
			used.stream().mapToDouble(Sample::medianSpeed).average().orElse(0));
		LOG.info(String.format(Locale.ROOT, "RESULT %s: distant terrain %.3f%% right on %.1f%% of the screen (hidden %.2f%%, pushed 2px %.1f%%), everything %.3f%%, without vectors %.1f%%,"
				+ " clouds %.3f%% on %.1f%% (too thin %.2f%%), color error %.2f (clouds %.2f) of 2 px off, speed %.2f px, %d frames",
			name, result.lod * 100, result.lodShare * 100, result.lodHidden * 100, sum(used, Sample::lodPushed) / lod * 100, result.all * 100, result.without * 100,
			result.clouds * 100, result.cloudShare * 100, result.thin * 100,
			colors.stream().mapToDouble(ColorSample::scenery).sum() / Math.max(1e-9, colors.stream().mapToDouble(ColorSample::sceneryPushed).sum()),
			colors.stream().mapToDouble(ColorSample::object).sum() / Math.max(1e-9, colors.stream().mapToDouble(ColorSample::objectPushed).sum()), result.speed, used.size()));
		CameraVelocityTest.saveMap(name, used.stream().max(Comparator.comparingInt(sample -> sample.scenery() - sample.right() - sample.hidden()
			+ sample.object() - sample.objectRight() - sample.objectHidden())).orElseThrow().map());
		return result;
	}

	private static double sum(List<Sample> samples, ToIntFunction<Sample> value) {
		return samples.stream().mapToInt(value).asLongStream().sum();
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
