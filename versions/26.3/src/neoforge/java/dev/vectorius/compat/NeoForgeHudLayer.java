/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

import java.util.function.Consumer;

/** 26.3 of NeoForge, which gives the event another name in each version. */
public final class NeoForgeHudLayer {
	private NeoForgeHudLayer() {
	}

	/** Over the rest of the interface, and hidden with it. */
	public static void add(IEventBus bus, String name, Consumer<GuiGraphicsExtractor> draw) {
		bus.addListener(RegisterGuiLayersEvent.class, event -> event.registerAboveAll(Identifier.fromNamespaceAndPath("vectorius", name), (graphics, _) -> draw.accept(graphics)));
	}
}
