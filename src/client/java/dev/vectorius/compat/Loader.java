/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat;

import java.nio.file.Path;

/** What only the mod loader knows. The same jar serves Fabric and NeoForge, so which one answers is decided when the game starts. */
public final class Loader {
	private static final Access ACCESS = find();

	private Loader() {
	}

	/** Mixins ask before any mod has started, when there is only the list of what is going to be loaded. */
	public static boolean isLoaded(String mod) {
		return ACCESS.isLoaded(mod);
	}

	public static Path gameDirectory() {
		return ACCESS.gameDirectory();
	}

	public static Path configDirectory() {
		return ACCESS.configDirectory();
	}

	public static boolean isDevelopment() {
		return ACCESS.isDevelopment();
	}

	/** By name: the class of the loader that is not there cannot even be loaded. */
	private static Access find() {
		String name = Loader.class.getPackageName() + (isNeoForge() ? ".NeoForgeAccess" : ".FabricAccess");
		try {
			return (Access) Class.forName(name).getDeclaredConstructor().newInstance();
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Vectorius does not know this mod loader", e);
		}
	}

	/** Asked first: there are mods that bring Fabric's classes to NeoForge. */
	private static boolean isNeoForge() {
		try {
			Class.forName("net.neoforged.fml.loading.FMLLoader", false, Loader.class.getClassLoader());
			return true;
		} catch (ClassNotFoundException e) {
			return false;
		}
	}

	interface Access {
		boolean isLoaded(String mod);

		Path gameDirectory();

		Path configDirectory();

		boolean isDevelopment();
	}
}
