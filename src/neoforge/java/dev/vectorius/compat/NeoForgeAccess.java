/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat;

import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Path;

/** What NeoForge answers to {@link Loader}. */
final class NeoForgeAccess implements Loader.Access {
	@Override
	public boolean isLoaded(String mod) {
		return FMLLoader.getCurrent().getLoadingModList().getModFileById(mod) != null;
	}

	@Override
	public Path gameDirectory() {
		return FMLPaths.GAMEDIR.get();
	}

	@Override
	public Path configDirectory() {
		return FMLPaths.CONFIGDIR.get();
	}

	@Override
	public boolean isDevelopment() {
		return !FMLLoader.getCurrent().isProduction();
	}
}
