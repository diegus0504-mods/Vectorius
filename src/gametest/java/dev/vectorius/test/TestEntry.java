/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import net.irisshaders.iris.api.v0.IrisApi;
import org.apache.logging.log4j.LogManager;
import net.minecraft.server.packs.repository.PackRepository;
import org.slf4j.LoggerFactory;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class TestEntry implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		selectResourcePacks(context);
		run(context);
		packStillThere(context);
	}

	private static void selectResourcePacks(ClientGameTestContext context) {
		String packs = System.getProperty("vectorius.test.packs");
		if (packs == null) {
			return;
		}
		List<String> wanted = Arrays.stream(packs.split(",")).map(name -> "file/" + name).toList();
		CompletableFuture<Void> loaded = context.computeOnClient(mc -> {
			PackRepository repository = mc.getResourcePackRepository();
			repository.reload();
			List<String> selected = new ArrayList<>(repository.getSelectedIds());
			selected.addAll(wanted);
			repository.setSelected(selected);
			return mc.reloadResourcePacks();
		});
		context.waitFor(mc -> loaded.isDone() && mc.gui.overlay() == null, 20 * 60);
		List<String> selected = context.computeOnClient(mc -> List.copyOf(mc.getResourcePackRepository().getSelectedIds()));
		LoggerFactory.getLogger("VectoriusTest").info("RESULT resource packs: {}", selected);
		if (!selected.containsAll(wanted)) {
			throw new AssertionError("Not all resource packs could be used");
		}
	}

	/** Iris goes on without the pack when a program does not compile, and then everything here would be right for nothing. */
	private static void packStillThere(ClientGameTestContext context) {
		// A test may have changed something it has just begun to load again.
		context.waitTicks(20);
		if (Boolean.getBoolean("vectorius.test.shader") && !context.computeOnClient(mc -> IrisApi.getInstance().isShaderPackInUse())) {
			throw new AssertionError("The shader pack is not running, see the log");
		}
	}

	private static void run(ClientGameTestContext context) {
		if (Boolean.getBoolean("vectorius.test.baseline")) {
			new BaselineTest().runTest(context);
		} else if (System.getProperty("vectorius.test.rival") != null) {
			new RivalTest().runTest(context);
		} else if (Boolean.getBoolean("vectorius.test.usage")) {
			new UsageTest().runTest(context);
		} else if (System.getProperty("vectorius.test.latency") != null) {
			new LatencyTest().runTest(context);
		} else if (Boolean.getBoolean("vectorius.test.menu")) {
			new MenuTest().runTest(context);
		} else if (Boolean.getBoolean("vectorius.test.libraries")) {
			new LibraryTest().runTest(context);
		} else if (Boolean.getBoolean("vectorius.test.live")) {
			new FramesTest().runTest(context);
		} else if (System.getProperty("vectorius.test.middle") != null) {
			new MiddleTest().runTest(context);
		} else if (Boolean.getBoolean("vectorius.test.quality")) {
			new QualityTest().runTest(context);
		} else if (Boolean.getBoolean("vectorius.test.shadows")) {
			new ShadowTest().runTest(context);
		} else if (Boolean.getBoolean("vectorius.test.refresh")) {
			new RefreshTest().runTest(context);
		} else if (Boolean.getBoolean("vectorius.test.upscale")) {
			new UpscaleTest().runTest(context);
		} else if (Boolean.getBoolean("vectorius.test.painted")) {
			new PaintedCloudsTest().runTest(context);
		} else if (Boolean.getBoolean("vectorius.test.lods")) {
			try {
				new LodTest().runTest(context);
				packStillThere(context);
			} catch (Throwable e) {
				// Distant Horizons lets the loader open a window about it, and nobody is there to close that.
				LoggerFactory.getLogger("VectoriusTest").error("Failed", e);
				LogManager.shutdown();
				Runtime.getRuntime().halt(1);
			}
		} else if (Boolean.getBoolean("vectorius.test.perf")) {
			new PerformanceTest().runTest(context);
		} else {
			new CameraVelocityTest().runTest(context);
		}
	}
}
