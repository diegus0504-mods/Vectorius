package net.fabricmc.loader.api;

import dev.vectorius.compat.Loader;

import java.nio.file.Path;

/** Only what the test harness of Fabric asks its loader, answered by NeoForge. */
public final class FabricLoader {
	private static final FabricLoader INSTANCE = new FabricLoader();

	private FabricLoader() {
	}

	public static FabricLoader getInstance() {
		return INSTANCE;
	}

	public Path getGameDir() {
		return Loader.gameDirectory();
	}
}
