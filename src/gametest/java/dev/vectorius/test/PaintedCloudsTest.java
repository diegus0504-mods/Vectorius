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
import dev.vectorius.core.CameraFrame;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import dev.vectorius.core.CloudSheet;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.InactivityFpsLimit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;

/** The clouds that shader packs paint on the sky, against where clean pictures show them. */
public final class PaintedCloudsTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");
	private static final int TICKS = 40;
	/** Blocks between the pictures. */
	private static final double APART = 8;

	/** What the pictures say, like {@link CloudSheet#state}, seen from {@link #eye}. */
	private final Vector3d truth = new Vector3d();
	private double eye;

	@Override
	public void runTest(ClientGameTestContext context) {
		LOG.info("RESULT backend: {}, upscaler {}", context.<String, RuntimeException>computeOnClient(mc -> RenderSystem.getDevice().getDeviceInfo().backendName()),
			System.getProperty("vectorius.upscaler"));
		context.runOnClient(mc -> {
			mc.options.cloudStatus().set(CloudStatus.FANCY);
			// As it is played: with hundreds of frames per second nothing moves from one to the next.
			mc.options.enableVsync().set(false);
			mc.options.framerateLimit().set(60);
			mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
		});
		context.getInput().resizeWindow(1920, 1080);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			var server = world.getServer();
			server.runCommand("gamemode spectator @a");
			server.runCommand("time set 3000");
			server.runCommand("tp @a 0.5 80 0.5 30 -30");
			world.getConnection().waitForChunksRender();
			context.waitTicks(60);
			context.runOnClient(mc -> {
				Vectorius.renderer().setClouds(!Boolean.getBoolean("vectorius.test.noclouds"));
			});
			context.waitTicks(20);
			// Clean pictures from two places, to find out where the clouds are.
			context.runOnClient(mc -> mc.gui.hud.getChat().clearMessages(false));
			SheetFinder.Picture[] pictures = new SheetFinder.Picture[3];
			double[] times = new double[3];
			for (int i = 0; i < 3; i++) {
				double x = i == 1 ? 0.5 + APART : 0.5;
				context.runOnClient(mc -> mc.player.setPos(x, 80, 0.5));
				context.waitTicks(30);
				times[i] = System.nanoTime() / 1e9;
				pictures[i] = picture(context.takeScreenshot("sky-" + i));
			}
			CameraFrame camera = context.<CameraFrame, RuntimeException>computeOnClient(mc -> Vectorius.renderer().camera());
			SheetFinder finder = new SheetFinder(new Matrix4d(camera.viewProjection()));
			SheetFinder.Match wind = finder.wind(pictures[2], pictures[0]);
			double part = (times[1] - times[0]) / (times[2] - times[0]);
			double overHeight = finder.overHeight(pictures[1], pictures[0], APART, wind.x() * part, wind.z() * part);
			truth.set(overHeight, -wind.x() / (times[2] - times[0]), -wind.z() / (times[2] - times[0]));
			eye = camera.y();
			LOG.info(String.format(Locale.ROOT, "RESULT pictures: clouds at %.0f, wind %.1f %.1f; likeness %.2f, %.2f without moving them", eye + 1 / overHeight,
				truth.y / overHeight, truth.z / overHeight, finder.likeness(pictures[1], pictures[0], APART * overHeight + wind.x() * part, wind.z() * part),
				finder.likeness(pictures[1], pictures[0], 0, 0)));

			List<String> failures = new ArrayList<>();
			measure(context, failures, "sky-still", 0, 0, 0, 0);
			measure(context, failures, "sky-walk", 0.15, 0, 0.15, 0);
			measure(context, failures, "sky-turn", 0.2, 0, 0.2, 1);
			measure(context, failures, "sky-fly", -0.8, 0, 0.8, 0);
			measure(context, failures, "sky-climb", 0.5, 0.4, 0, 0);
			server.runCommand("tp @a 0.5 80 0.5 200 -15");
			context.waitTicks(20);
			measure(context, failures, "sky-horizon", 0.6, 0, -0.4, 0);
			if (!failures.isEmpty()) {
				throw new AssertionError("the clouds are not followed in " + failures);
			}
		}
	}

	private static SheetFinder.Picture picture(Path file) {
		try {
			return SheetFinder.Picture.of(ImageIO.read(file.toFile()));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private void measure(ClientGameTestContext context, List<String> failures, String name, double x, double y, double z, float turn) {
		for (int i = 0; i < TICKS; i++) {
			context.runOnClient(mc -> {
				mc.player.setPos(mc.player.getX() + x, mc.player.getY() + y, mc.player.getZ() + z);
				mc.player.setYRot(mc.player.getYRot() + turn);
			});
			context.waitTick();
		}
		CloudSheet clouds = context.<CloudSheet, RuntimeException>computeOnClient(mc -> Vectorius.renderer().paintedClouds());
		Vector3d found = clouds == null ? new Vector3d() : clouds.state();
		double height = context.<Double, RuntimeException>computeOnClient(mc -> Vectorius.renderer().camera().y());
		// The same clouds, from wherever the camera is by now.
		Vector3d real = new Vector3d(truth).div(1 - truth.x * (height - eye));
		Vector3d velocity = new Vector3d(x, y, z).mul(20);
		double error = SheetFinder.pixels(found, real, velocity);
		double without = SheetFinder.pixels(new Vector3d(), real, velocity);
		LOG.info(String.format(Locale.ROOT, "RESULT %-11s clouds at %.0f, wind %.1f %.1f; off by %.2f px per frame, %.2f without following them", name,
			height + 1 / found.x, found.y / found.x, found.z / found.x, error, without));
		// Thick clouds are not a sheet and no height is right for all of them, but any vector has to beat none.
		if (error > 0.3 && error >= without) {
			failures.add(name);
		}
	}
}
