/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;

/** 26.3: elements are also told the time. */
public final class FabricHudLayer {
	private FabricHudLayer() {
	}

	/** Over the rest of the interface, and hidden with it. */
	public static void add(String name, Consumer<GuiGraphicsExtractor> draw) {
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("vectorius", name), (graphics, tracker) -> draw.accept(graphics));
	}
}
