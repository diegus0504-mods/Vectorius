/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.vectorius.Vectorius;
import dev.vectorius.frames.FrameMethod;
import dev.vectorius.frames.Generators;
import dev.vectorius.gui.LibrariesScreen;
import dev.vectorius.gui.UpscaleScreen;
import dev.vectorius.upscale.OfficialLibrary;
import dev.vectorius.upscale.Scalers;
import dev.vectorius.upscale.Scalers.Status;
import dev.vectorius.upscale.UpscaleSettings.Method;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Gets the files of AMD and Intel as a player would, from the internet. Without them nothing may break, nor may a wrong one be used. */
public final class LibraryTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");
	private static final String KEY = "options.vectorius.libraries";

	@Override
	public void runTest(ClientGameTestContext context) {
		try {
			for (OfficialLibrary library : OfficialLibrary.values()) {
				Files.deleteIfExists(OfficialLibrary.directory().resolve(library.file()));
			}
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				world.getConnection().waitForChunksRender();
				require(status(Method.FSR) == Status.NEEDS_FILE && status(Method.XESS) == Status.NEEDS_FILE, "a file that is not there is taken as present");
				use(context, Method.AUTO);
				require(name(context).equals("Vectorius"), "without files it should be the built-in one, not " + name(context));

				// So that nothing is left below the edge of the lists.
				context.getInput().resizeWindow(900, 1300);
				context.waitTicks(10);
				context.getInput().pressKey(InputConstants.KEY_F8);
				context.waitForScreen(UpscaleScreen.class);
				context.waitTicks(3);
				context.takeScreenshot("library-settings");
				click(context, KEY + ".missing");
				context.waitForScreen(LibrariesScreen.class);
				context.waitTicks(3);
				context.takeScreenshot("library-list");
				click(context, KEY + ".manual");
				context.waitTicks(3);
				context.takeScreenshot("library-manual");
				context.getInput().pressKey(InputConstants.KEY_ESCAPE);
				context.waitForScreen(LibrariesScreen.class);
				get(context, OfficialLibrary.FSR);
				context.waitTicks(20);
				context.takeScreenshot("library-installed");
				require(name(context).startsWith("FSR "), "the file is there and still not used");

				require(Generators.status(FrameMethod.FSR) == Status.NEEDS_FILE, "frame generation is taken as present");
				get(context, OfficialLibrary.FSR_FRAMES);
				require(Generators.status(FrameMethod.FSR) == Status.WORKS, "frame generation is there and still not used");

				// Something else with that name.
				Path xess = OfficialLibrary.directory().resolve(OfficialLibrary.XESS.file());
				byte[] wrong = new byte[77_795_704];
				Files.write(xess, wrong);
				require(status(Method.XESS) == Status.NEEDS_FILE, "a wrong file is taken as good");
				use(context, Method.XESS);
				require(name(context).startsWith("FSR "), "a wrong file is used");
				context.waitTicks(3);
				context.takeScreenshot("library-wrong");
				get(context, OfficialLibrary.XESS);
				context.waitTicks(20);
				require(name(context).startsWith("XeSS "), "XeSS is there and still not used");
				LOG.info("RESULT libraries: downloaded and used");
			}
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private static void click(ClientGameTestContext context, String key) {
		click(context, key, 0);
	}

	/** A button that says so, with the mouse, also inside a list. */
	private static void click(ClientGameTestContext context, String key, int before) {
		double[] place = context.computeOnClient(mc -> {
			List<AbstractWidget> all = new ArrayList<>();
			find(mc.gui.screen(), key, all);
			if (all.size() <= before) {
				return null;
			}
			AbstractWidget found = all.get(before);
			double scale = mc.getWindow().getGuiScale();
			return new double[] {(found.getX() + found.getWidth() / 2.0) * scale, (found.getY() + found.getHeight() / 2.0) * scale};
		});
		require(place != null, "no button " + key);
		context.getInput().setCursorPos(place[0], place[1]);
		context.waitTicks(2);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(1);
	}

	private static void find(ContainerEventHandler in, String key, List<AbstractWidget> found) {
		for (GuiEventListener child : in.children()) {
			if (child instanceof AbstractWidget widget && widget.getMessage().getContents() instanceof TranslatableContents contents && contents.getKey().equals(key)) {
				found.add(widget);
			}
			if (child instanceof ContainerEventHandler inner) {
				find(inner, key, found);
			}
		}
	}

	/** Presses the button of a library, and accepts. */
	private static void get(ClientGameTestContext context, OfficialLibrary library) {
		int before = 0;
		for (OfficialLibrary other : OfficialLibrary.values()) {
			if (other == library) {
				break;
			}
			if (Scalers.canUse(other) && !other.isReady() && other.isPresent() == library.isPresent()) {
				before++;
			}
		}
		click(context, library.isPresent() ? KEY + ".wrong" : KEY + ".download", before);
		context.waitForScreen(ConfirmScreen.class);
		context.waitTicks(3);
		context.takeScreenshot("library-ask-" + library);
		click(context, KEY + ".accept");
		long start = System.nanoTime();
		context.waitFor(mc -> !library.isDownloading() && (library.isReady() || library.failure() != null), 20 * 120);
		LOG.info("RESULT libraries: {} in {} s, {}", library, (System.nanoTime() - start) / 1_000_000_000L, library.failure() == null ? "right" : library.failure());
		require(library.isReady(), "could not download " + library);
	}

	private static Status status(Method method) {
		return Scalers.status(method);
	}

	private static String name(ClientGameTestContext context) {
		return context.<String, RuntimeException>computeOnClient(mc -> Vectorius.upscaler().methodName());
	}

	private static void use(ClientGameTestContext context, Method method) {
		context.runOnClient(mc -> {
			Vectorius.upscaler().settings().method = method;
			Vectorius.upscaler().settingsChanged();
		});
		context.waitTicks(10);
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
