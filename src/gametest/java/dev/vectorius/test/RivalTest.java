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
import dev.vectorius.compat.Loader;
import dev.vectorius.test.FramePath.Shot;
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
import java.util.Locale;

/**
 * The pictures of {@link QualityTest} and what a frame costs in 4K, with whatever other mod is there. Touches nothing
 * of Vectorius, which is not even loaded.
 */
public final class RivalTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");
	private static final Path OUT = Path.of("quality");
	private static final Shot[] SHOTS = {Shot.STILL, Shot.MOVE, Shot.TURN, Shot.TILT, Shot.CROSS};
	private static final int WIDTH = 1920;
	private static final int HEIGHT = 1080;
	private static final int KEEP = 4;

	@Override
	public void runTest(ClientGameTestContext context) {
		String name = System.getProperty("vectorius.test.rival");
		boolean shader = Boolean.getBoolean("vectorius.test.shader");
		LOG.info("RESULT rival {}: backend {}, vectorius loaded {}", name, context.<String, RuntimeException>computeOnClient(mc -> RenderSystem.getDevice().getDeviceInfo().backendName()),
			Loader.isLoaded("vectorius"));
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
			world.getConnection().waitForChunksRender();
			context.waitTicks(shader ? 200 : 60);
			world.getServer().runCommand("tick freeze");
			ShaderClock.strength = 0;
			context.runOnClient(mc -> {
				if (!mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});
			context.waitTicks(20);
			context.getInput().resizeWindow(WIDTH, HEIGHT);
			context.waitTicks(shader ? 100 : 60);
			FramePath.wholeFrame = true;
			// -Pspeed: only what a frame costs.
			for (Shot shot : Boolean.getBoolean("vectorius.test.speed") ? new Shot[0] : SHOTS) {
				context.runOnClient(mc -> FramePath.start(90 + KEEP, shot, KEEP));
				context.waitFor(mc -> FramePath.pictures() != null, 600);
				int index = 0;
				for (NativeImage image : FramePath.pictures()) {
					if (image.getWidth() != WIDTH || image.getHeight() != HEIGHT) {
						throw new AssertionError("The picture is " + image.getWidth() + "x" + image.getHeight());
					}
					image.writeToFile(OUT.resolve(name + "." + shot.name().toLowerCase(Locale.ROOT) + "." + index++ + ".png"));
				}
			}
			context.getInput().resizeWindow(WIDTH * 2, HEIGHT * 2);
			context.waitTicks(shader ? 100 : 60);
			FrameTimer.Bucket bucket = new FrameTimer.Bucket();
			context.runOnClient(mc -> FrameTimer.record(bucket));
			context.waitTicks(100);
			context.runOnClient(mc -> FrameTimer.record(null));
			LOG.info(String.format(Locale.ROOT, "RESULT rival %s: 4K frame %.2f ms (95 %%: %.2f), %d frames", name, FrameTimer.percentile(bucket.frameMs, 0.5),
				FrameTimer.percentile(bucket.frameMs, 0.95), bucket.frameMs.size()));
		} catch (IOException e) {
			throw new AssertionError(e);
		} finally {
			ShaderClock.strength = 1;
		}
	}
}
