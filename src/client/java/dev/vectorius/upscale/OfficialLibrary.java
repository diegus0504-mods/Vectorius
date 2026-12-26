/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import dev.vectorius.compat.Loader;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.APIUtil;
import org.lwjgl.system.SharedLibrary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * The libraries of the makers of graphics cards. They do not come with the mod: the player has it download them
 * from the repository of their maker, or puts them in place by hand. Nothing is downloaded without being asked
 * to, and only the very file this was written for is ever loaded.
 */
public enum OfficialLibrary {
	FSR("AMD", "FSR SDK 2.4.0", "amd_fidelityfx_upscaler_vk.dll", 36_135_696, "4a7e895af6e0b615d40a84d59eb8c2b1054ad91cdd0c739567940270d51bdab7",
		"GPUOpen-LibrariesAndSDKs/FidelityFX-SDK", "v2.4.0", "Kits/FidelityFX/signedbin/amd_fidelityfx_upscaler_vk.dll", "docs/license.md"),
	XESS("Intel", "XeSS SDK 3.0.2", "libxess.dll", 77_795_704, "251659dd84a3e84de67c886a4186e01f3eca49b00641906fe38bb6b807e5d5b7",
		"intel/xess", "v3.0.2", "bin/libxess.dll", "LICENSE.txt"),
	DLSS("NVIDIA", "DLSS SDK 310.9.16", "nvngx_dlss.dll", 58_956_912, "d00b5b0ab29c3ca101b70c3a5ecb3a01b7ef33766a3383a28a18623083e6123e",
		"NVIDIA/DLSS", "v310.9.16", "lib/Windows_x86_64/rel/nvngx_dlss.dll", "LICENSE.txt"),
	FSR_FRAMES("AMD", "FSR SDK 2.4.0", "amd_fidelityfx_framegeneration_vk.dll", 36_806_928, "d002dabff8c5e71eaa715fc99438cd4dc81230262a7897b16bc402efec3498b4",
		"GPUOpen-LibrariesAndSDKs/FidelityFX-SDK", "v2.4.0", "Kits/FidelityFX/signedbin/amd_fidelityfx_framegeneration_vk.dll", "docs/license.md"),
	XESS_FRAMES("Intel", "XeSS SDK 3.0.2", "libxess_fg.dll", 22_957_432, "ec5e0c65e075570c6ede72618bb666d0be0c2e10b2ea9762c0fe8cb8e375ab27",
		"intel/xess", "v3.0.2", "bin/libxess_fg.dll", "LICENSE.txt"),
	XELL("Intel", "XeSS SDK 3.0.2", "libxell.dll", 415_368, "d2030dcd694fda8f2ec7e044b13e6db8f0b56d4ba9113a5efad334e3f3ded8c7",
		"intel/xess", "v3.0.2", "bin/libxell.dll", "LICENSE.txt"),
	DLSS_FRAMES("NVIDIA", "DLSS SDK 310.9.16", "nvngx_dlssg.dll", 7_506_544, "8d59d49b36410dd6b62fef2503a5871d347415bd85d943fa0848563a95dd50c7",
		"NVIDIA/DLSS", "v310.9.16", "lib/Windows_x86_64/rel/nvngx_dlssg.dll", "LICENSE.txt");

	private static final Logger LOG = LoggerFactory.getLogger("Vectorius");
	/** All of them are only made for it. */
	static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows") && System.getProperty("os.arch").equals("amd64");

	private final String maker;
	private final String version;
	private final String file;
	private final long size;
	private final String sha256;
	private final URI download;
	private final URI page;
	private final URI license;

	/** What the file looked like when it was last read, to not read it every time. */
	private @Nullable FileTime checked;
	private boolean right;

	private volatile boolean downloading;
	private volatile long received;
	private volatile @Nullable String failure;

	OfficialLibrary(String maker, String version, String file, long size, String sha256, String repository, String tag, String path, String license) {
		this.maker = maker;
		this.version = version;
		this.file = file;
		this.size = size;
		this.sha256 = sha256;
		download = URI.create("https://raw.githubusercontent.com/" + repository + "/" + tag + "/" + path);
		page = URI.create("https://github.com/" + repository + "/blob/" + tag + "/" + path);
		this.license = URI.create("https://github.com/" + repository + "/blob/" + tag + "/" + license);
	}

	public String maker() {
		return maker;
	}

	public String version() {
		return version;
	}

	public String file() {
		return file;
	}

	public String sha256() {
		return sha256;
	}

	public int megabytes() {
		return (int) Math.ceil(size / 1e6);
	}

	public URI download() {
		return download;
	}

	/** Where a browser shows the file, with a button to save it. */
	public URI page() {
		return page;
	}

	public URI license() {
		return license;
	}

	/** Where the player can put them by hand. */
	public static Path directory() {
		String tests = System.getProperty("vectorius.libraries");
		return tests != null ? Path.of(tests) : Loader.gameDirectory().resolve("vectorius").toAbsolutePath();
	}

	private Path path() {
		return directory().resolve(file);
	}

	/** Whether there is a file, right or not. */
	public boolean isPresent() {
		return Files.exists(path());
	}

	/** Whether the file is there and is the one it should be. */
	public synchronized boolean isReady() {
		try {
			if (!WINDOWS || !Files.exists(path()) || Files.size(path()) != size) {
				return false;
			}
			FileTime changed = Files.getLastModifiedTime(path());
			if (!changed.equals(checked)) {
				right = sha256.equals(hash(path()));
				checked = changed;
			}
			return right;
		} catch (IOException e) {
			LOG.warn("Could not read {}", path(), e);
			return false;
		}
	}

	/** The same, reading all of it again: right before its code is run. */
	public synchronized boolean isStillReady() {
		checked = null;
		return isReady();
	}

	public SharedLibrary load() throws IOException {
		if (!isStillReady()) {
			throw new IOException(path() + " is missing or is not the file it should be");
		}
		return APIUtil.apiCreateLibrary(path().toString());
	}

	public static long function(SharedLibrary library, String name) {
		long address = library.getFunctionAddress(name);
		if (address == 0) {
			throw new IllegalStateException(library.getName() + " has no " + name);
		}
		return address;
	}

	public boolean isDownloading() {
		return downloading;
	}

	/** 0 to 100. */
	public int percent() {
		return (int) (received * 100 / size);
	}

	/** Why the last download did not work, or null. */
	public @Nullable String failure() {
		return failure;
	}

	/** Takes as long as it takes, so not for the render thread. Whether it worked. */
	public boolean downloadNow() {
		synchronized (download) {
			if (isReady()) {
				return true;
			}
			downloading = true;
			received = 0;
			failure = null;
			Path unfinished = directory().resolve(file + ".part");
			try {
				Files.createDirectories(directory());
				LOG.info("Downloading {}", download);
				String hash = fetch(unfinished);
				if (!sha256.equals(hash)) {
					throw new IOException("what arrived is not the expected file");
				}
				Files.move(unfinished, path(), StandardCopyOption.REPLACE_EXISTING);
				LOG.info("{} is in place", path());
				return true;
			} catch (IOException e) {
				LOG.warn("Could not download {}", download, e);
				failure = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
				try {
					Files.deleteIfExists(unfinished);
				} catch (IOException ignored) {
					// Only takes up space.
				}
				return false;
			} finally {
				downloading = false;
			}
		}
	}

	private String fetch(Path to) throws IOException {
		HttpURLConnection connection = (HttpURLConnection) download.toURL().openConnection();
		connection.setConnectTimeout(15_000);
		connection.setReadTimeout(30_000);
		try {
			if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
				throw new IOException("the server answered " + connection.getResponseCode());
			}
			MessageDigest digest = sha256Digest();
			try (InputStream in = connection.getInputStream(); OutputStream out = Files.newOutputStream(to)) {
				byte[] buffer = new byte[1 << 16];
				for (int read; (read = in.read(buffer)) > 0; ) {
					received += read;
					if (received > size) {
						throw new IOException("what arrives is larger than the expected file");
					}
					digest.update(buffer, 0, read);
					out.write(buffer, 0, read);
				}
			}
			return HexFormat.of().formatHex(digest.digest());
		} finally {
			connection.disconnect();
		}
	}

	private static String hash(Path file) throws IOException {
		MessageDigest digest = sha256Digest();
		try (InputStream in = Files.newInputStream(file)) {
			byte[] buffer = new byte[1 << 16];
			for (int read; (read = in.read(buffer)) > 0; ) {
				digest.update(buffer, 0, read);
			}
		}
		return HexFormat.of().formatHex(digest.digest());
	}

	private static MessageDigest sha256Digest() {
		try {
			return MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
