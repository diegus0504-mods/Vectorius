/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.vectorius.compat.Loader;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Opens the menu and a world without touching any Vectorius class, so it also runs with the mod removed. */
public final class BaselineTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");

	@Override
	public void runTest(ClientGameTestContext context) {
		String backend = context.computeOnClient(mc -> RenderSystem.getDevice().getDeviceInfo().backendName());
		LOG.info("RESULT baseline: backend {}, vectorius loaded {}, iris loaded {}", backend,
			Loader.isLoaded("vectorius"), Loader.isLoaded("iris"));
		context.waitTicks(100);
		LOG.info("RESULT baseline: menu survived on Java {} {}", System.getProperty("java.version"), System.getProperty("java.vendor"));
		String scene = System.getProperty("vectorius.test.scenes", "");
		if (scene.contains("resize")) {
			context.getInput().resizeWindow(1281, 720);
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			context.waitTicks(100);
			var server = world.getServer();
			server.runCommand("gamemode " + (scene.contains("hand") ? "creative" : "spectator") + " @a");
			server.runCommand("time set noon");
			// Far from where the world opened, like everyone who plays: Distant Horizons has terrain there already.
			server.runCommand("tp @a 300.5 -57.5 -4.5 0 8");
			context.waitTicks(40);
			context.runOnClient(mc -> mc.player.getAbilities().flying = true);
			server.runCommand("fill 304 -60 9 309 -54 10 stone");
			server.runCommand("fill 294 -60 9 294 -57 9 oak_log");
			server.runCommand("fill 293 -57 8 295 -55 10 oak_leaves[persistent=true]");
			server.runCommand("summon cow 300 -60 2 {NoAI:1b}");
			context.waitTicks(200);
			context.takeScreenshot("baseline");
		}
		LOG.info("RESULT baseline: world survived");
	}
}
