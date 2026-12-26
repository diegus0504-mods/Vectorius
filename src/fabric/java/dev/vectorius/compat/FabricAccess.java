/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;

/** What Fabric answers to {@link Loader}. */
final class FabricAccess implements Loader.Access {
	@Override
	public boolean isLoaded(String mod) {
		return FabricLoader.getInstance().isModLoaded(mod);
	}

	@Override
	public Path gameDirectory() {
		return FabricLoader.getInstance().getGameDir();
	}

	@Override
	public Path configDirectory() {
		return FabricLoader.getInstance().getConfigDir();
	}

	@Override
	public boolean isDevelopment() {
		return FabricLoader.getInstance().isDevelopmentEnvironment();
	}
}
