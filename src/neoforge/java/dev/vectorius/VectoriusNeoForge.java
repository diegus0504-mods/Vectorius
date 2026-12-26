/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius;

import dev.vectorius.compat.NeoForgeHudLayer;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

/** How NeoForge starts the mod. */
@Mod(value = "vectorius", dist = Dist.CLIENT)
public final class VectoriusNeoForge {
	public VectoriusNeoForge(IEventBus bus) {
		Vectorius.start();
		NeoForgeHudLayer.add(bus, "panel", Vectorius.panel()::draw);
		bus.addListener(RegisterKeyMappingsEvent.class, event -> Keys.all().forEach(event::register));
		NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, _ -> Keys.check(Minecraft.getInstance()));
	}
}
