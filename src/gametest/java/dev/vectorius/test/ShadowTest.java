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
import dev.vectorius.upscale.Upscaler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CloudStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;

/**
 * Shadows of a shader pack that sweep over ground that does not move: its vector is right and still says nothing
 * of them. The picture while they move has to look like the one with the sun standing still at the same place.
 */
public final class ShadowTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");
	private static final float SPEED = 0.0004F;

	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(mc -> mc.options.cloudStatus().set(CloudStatus.OFF));
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestScene.build(world);
			context.waitTicks(200);
			context.getInput().resizeWindow(1920, 1080);
			for (Method method : new Method[] {Method.OFF, Method.FSR, Method.FSR3, Method.XESS, Method.BUILT_IN}) {
				context.runOnClient(mc -> {
					Upscaler upscaler = Vectorius.upscaler();
					upscaler.settings().method = method;
					upscaler.settings().quality = Quality.QUALITY;
					upscaler.settings().sharpness = 0;
					upscaler.settingsChanged();
				});
				context.waitTicks(40);
				int[] still = picture(context, 0, 0);
				int[] again = picture(context, 0, 0);
				int[] moving = picture(context, SPEED, 0);
				int[] other = picture(context, 0, -20 * SPEED);
				UpscaleTest.save(other, "sun-" + method + "-other");
				UpscaleTest.save(still, "sun-" + method + "-still");
				UpscaleTest.save(moving, "sun-" + method + "-moving");
				LOG.info(String.format(Locale.ROOT, "RESULT shadows %s: moving %.2f dB from still, two still ones %.2f dB from each other, twenty frames of sun make %.2f dB (%s)", method,
					UpscaleTest.psnr(moving, still), UpscaleTest.psnr(again, still), UpscaleTest.psnr(other, still),
					context.<String, RuntimeException>computeOnClient(mc -> Vectorius.upscaler().methodName())));
			}
		}
	}

	private static int[] picture(ClientGameTestContext context, float speed, float end) {
		context.runOnClient(mc -> FramePath.startSun(120, speed, end));
		context.waitFor(mc -> FramePath.picture() != null, 600);
		try (NativeImage image = FramePath.picture()) {
			return image.getPixels();
		}
	}
}
