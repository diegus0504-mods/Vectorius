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
import dev.vectorius.frames.FrameMethod;
import dev.vectorius.test.FramePath.Shot;
import dev.vectorius.upscale.UpscaleSettings.Method;
import dev.vectorius.upscale.UpscaleSettings.Quality;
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
import java.util.List;
import java.util.Locale;

/**
 * Takes the pictures {@code tools/middle.py} compares: what goes between two frames, and what the game shows when it does
 * draw that moment. "real" has two pictures for each frame, the first of them being the one in between.
 */
public final class MiddleTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");
	private static final boolean SHADER = Boolean.getBoolean("vectorius.test.shader");
	private static final Path OUT = Path.of("middle");
	private static final boolean HAND = Boolean.getBoolean("vectorius.test.hand");
	private static final Shot[] SHOTS = {Shot.STILL, Shot.MOVE, Shot.TURN, Shot.TILT, Shot.CROSS, Shot.RUN};
	private static final int KEEP = 3;
	private static final List<FrameMethod> GENERATORS = Arrays.stream(System.getProperty("vectorius.test.generator", "built_in").split(",")).map(FrameMethod::read).toList();

	@Override
	public void runTest(ClientGameTestContext context) {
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
			if (!HAND) {
				context.getInput().pressKey(options -> options.keyToggleGui);
			}
			if (HAND) {
				world.getServer().runCommand("gamemode creative @a");
				world.getServer().runCommand("item replace entity @a weapon.mainhand with diamond_sword");
				world.getServer().runCommand("item replace entity @a weapon.offhand with shield");
				world.getServer().runCommand("item replace entity @a hotbar.4 with grass_block 32");
			}
			world.getConnection().waitForChunksRender();
			context.waitTicks(SHADER ? 200 : 60);
			world.getServer().runCommand("tick freeze");
			ShaderClock.strength = 0;
			context.getInput().resizeWindow(1920, 1080);
			context.waitTicks(20);

			for (String name : System.getProperty("vectorius.test.middle").split(",")) {
				Method method = Method.valueOf(name.toUpperCase(Locale.ROOT));
				// The filter of the pack would answer to the speed, which is not the same in both.
				context.runOnClient(mc -> {
					PackAntiAliasing.override(true);
					var settings = Vectorius.upscaler().settings();
					settings.method = method;
					settings.quality = Quality.QUALITY;
					settings.sharpness = 0;
					Vectorius.upscaler().settingsChanged();
				});
				context.waitTicks(SHADER ? 60 : 10);
				for (Shot shot : SHOTS) {
					take(context, shot, 0.5F, false, name + ".real");
					for (FrameMethod generator : GENERATORS) {
						context.runOnClient(mc -> {
							Vectorius.upscaler().settings().frames = generator;
							Vectorius.frames().setOnlyDrawing(generator != FrameMethod.XESS);
							Vectorius.frames().setOnlyGenerated(generator == FrameMethod.XESS);
							Vectorius.frames().setAlways(true);
							FramePath.window = generator == FrameMethod.XESS;
						});
						if (generator == FrameMethod.XESS) {
							context.waitTicks(10);
						}
						take(context, shot, 1, true, name + "-" + generator.name().toLowerCase(Locale.ROOT) + ".middle");
						String maker = context.computeOnClient(mc -> Vectorius.frames().methodName());
						LOG.info("RESULT {} made by {}", shot, maker);
						requireMaker(generator, maker);
						context.runOnClient(mc -> {
							Vectorius.upscaler().settings().frames = FrameMethod.OFF;
							Vectorius.frames().setOnlyDrawing(false);
							Vectorius.frames().setOnlyGenerated(false);
							FramePath.window = false;
						});
						context.waitTicks(4);
					}
				}
				LOG.info("RESULT middle: {}", name);
			}
		} catch (IOException e) {
			throw new AssertionError(e);
		} finally {
			ShaderClock.strength = 1;
			FramePath.step = 1;
			FramePath.middle = false;
			FramePath.wholeFrame = false;
			context.runOnClient(mc -> PackAntiAliasing.override(null));
		}
	}

	/** When one does not work another takes its place, and then nothing would be tested. */
	static void requireMaker(FrameMethod method, String maker) {
		if (!maker.startsWith(switch (method) {
			case FSR -> "FSR 4";
			case FSR3 -> "FSR 3";
			case XESS -> "XeSS";
			case DLSS -> "DLSS";
			case OFF, BUILT_IN -> "Vectorius";
		})) {
			throw new AssertionError(method + " does not work, " + maker + " does");
		}
	}

	private static void take(ClientGameTestContext context, Shot shot, float step, boolean middle, String name) throws IOException {
		int keep = middle ? KEEP : KEEP * 2;
		context.runOnClient(mc -> {
			FramePath.step = step;
			FramePath.middle = middle;
			FramePath.wholeFrame = true;
			FramePath.start(60 + keep, shot, keep);
		});
		context.waitFor(mc -> FramePath.pictures() != null, 600);
		List<NativeImage> pictures = FramePath.pictures();
		for (int i = 0; i < keep; i++) {
			pictures.get(i).writeToFile(OUT.resolve(name + "." + shot.name().toLowerCase(Locale.ROOT) + "." + i + ".png"));
		}
	}
}
