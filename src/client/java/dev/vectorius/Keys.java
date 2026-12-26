/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius;

import com.mojang.blaze3d.platform.InputConstants;
import dev.vectorius.gui.UpscaleScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.List;

/** The keys of the mod. Each mod loader has its own way to register them and to say that a tick is over. */
public final class Keys {
	static final Identifier CATEGORY = Identifier.fromNamespaceAndPath("vectorius", "main");
	private static final KeyMapping.Category GROUP = KeyMapping.Category.register(CATEGORY);
	private static final KeyMapping DEBUG = new KeyMapping("key.vectorius.debug", InputConstants.KEY_F9, GROUP);
	private static final KeyMapping SETTINGS = new KeyMapping("key.vectorius.settings", InputConstants.KEY_F8, GROUP);
	private static final KeyMapping PANEL = new KeyMapping("key.vectorius.panel", InputConstants.KEY_F7, GROUP);

	private Keys() {
	}

	public static List<KeyMapping> all() {
		return List.of(DEBUG, SETTINGS, PANEL);
	}

	public static void check(Minecraft client) {
		while (DEBUG.consumeClick()) {
			Vectorius.renderer().setDebug(!Vectorius.renderer().isDebug());
		}
		while (PANEL.consumeClick()) {
			Vectorius.panel().next();
		}
		while (SETTINGS.consumeClick()) {
			client.gui.setScreen(new UpscaleScreen(null, client.options));
		}
	}
}
