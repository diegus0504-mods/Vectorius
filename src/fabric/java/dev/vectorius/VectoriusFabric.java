/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius;

import dev.vectorius.compat.FabricHudLayer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;

/** How Fabric starts the mod. */
public final class VectoriusFabric implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		Vectorius.start();
		FabricHudLayer.add("panel", Vectorius.panel()::draw);
		Keys.all().forEach(KeyMappingHelper::registerKeyMapping);
		ClientTickEvents.END_CLIENT_TICK.register(Keys::check);
	}
}
