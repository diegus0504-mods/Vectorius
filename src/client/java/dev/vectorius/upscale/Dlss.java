/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import org.lwjgl.system.APIUtil;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.SharedLibrary;
import org.lwjgl.vulkan.VK;
import org.lwjgl.vulkan.VkExtensionProperties;
import org.lwjgl.vulkan.VkPhysicalDevice;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * What NVIDIA's upscaler and its pictures between frames have in common. NVIDIA only gives their interface to be linked, so
 * Java reaches it through {@code native/dlss}, which has code of theirs inside. Not every version of the mod brings it.
 */
public final class Dlss {
	public static final int IMAGE_SIZE = 32;
	private static final int SUCCESS = 1;
	private static final String BRIDGE = "/vectorius/dlss/vectorius_dlss.dll";

	private static SharedLibrary library;
	private static boolean started;

	private Dlss() {
	}

	/** Whether this version of the mod brings it. */
	static boolean hasBridge() {
		return Dlss.class.getResource(BRIDGE) != null;
	}

	private static void load() throws IOException {
		if (library != null) {
			return;
		}
		// Windows only loads real files.
		Path file = OfficialLibrary.directory().resolve("vectorius_dlss.dll");
		try (InputStream in = Dlss.class.getResourceAsStream(BRIDGE)) {
			if (in == null) {
				throw new IOException("This version of the mod has no DLSS");
			}
			byte[] bridge = in.readAllBytes();
			if (!Files.exists(file) || !Arrays.equals(bridge, Files.readAllBytes(file))) {
				Files.write(file, bridge);
			}
		}
		library = APIUtil.apiCreateLibrary(file.toString());
	}

	public static long function(String name) {
		return OfficialLibrary.function(library, "vectorius_dlss_" + name);
	}

	/** Where it finds the libraries with the networks, and writes if it has to. */
	private static long directory(MemoryStack stack) {
		return MemoryUtil.memAddress(stack.UTF16(OfficialLibrary.directory().toString()));
	}

	/** Why the card, its driver or Windows cannot do it, in the bits of NVIDIA, or 0 if they can. */
	static int obstacles(VkPhysicalDevice card, OfficialLibrary what) throws IOException {
		load();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long reasons = stack.ncalloc(4, 1, 4);
			check("say what it needs", JNI.invokePPPPPI(card.getInstance().address(), card.address(), directory(stack), kind(what), reasons, function("supported")));
			return MemoryUtil.memGetInt(reasons);
		}
	}

	/** What the device has to be created with. */
	static Set<String> extensions(VkPhysicalDevice card, OfficialLibrary what) throws IOException {
		load();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long found = stack.ncalloc(8, 2, 8);
			check("say what it needs", JNI.invokePPPPPPI(card.getInstance().address(), card.address(), directory(stack), kind(what), found, found + 8, function("device_extensions")));
			return names(found);
		}
	}

	/** What the instance should have been created with. */
	static Set<String> instanceExtensions(OfficialLibrary what) throws IOException {
		load();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long found = stack.ncalloc(8, 2, 8);
			check("say what it needs", JNI.invokePPPPI(directory(stack), kind(what), found, found + 8, function("instance_extensions")));
			return names(found);
		}
	}

	private static Set<String> names(long found) {
		Set<String> result = new HashSet<>();
		int count = MemoryUtil.memGetInt(found);
		if (count > 0) {
			VkExtensionProperties.create(MemoryUtil.memGetAddress(found + 8), count).forEach(extension -> result.add(extension.extensionNameString()));
		}
		return result;
	}

	/** Fails if this system cannot do it. */
	public static void start(VulkanDevice device, OfficialLibrary what) throws IOException {
		if (!what.isStillReady()) {
			throw new IOException("A file of NVIDIA is missing: " + what.file());
		}
		load();
		if (!started) {
			VkPhysicalDevice card = device.vkDevice().getPhysicalDevice();
			try (MemoryStack stack = MemoryStack.stackPush()) {
				check("start", JNI.invokePPPPPPI(card.getInstance().address(), card.address(), device.vkDevice().address(), directory(stack),
					VK.getFunctionProvider().getFunctionAddress("vkGetInstanceProcAddr"), VK.getFunctionProvider().getFunctionAddress("vkGetDeviceProcAddr"), function("start")));
			}
			started = true;
		}
		check("work here", JNI.invokePI(kind(what), function("available")));
	}

	/** When the game ends. */
	public static void stop(VulkanDevice device) {
		if (started) {
			started = false;
			JNI.invokePI(device.vkDevice().address(), function("stop"));
		}
	}

	private static long kind(OfficialLibrary what) {
		return what == OfficialLibrary.DLSS_FRAMES ? 1 : 0;
	}

	public static void put(long address, VulkanImage image) {
		MemoryUtil.memPutLong(address, image.view());
		MemoryUtil.memPutLong(address + 8, image.image());
		MemoryUtil.memPutInt(address + 16, image.format());
		MemoryUtil.memPutInt(address + 20, image.aspect());
		MemoryUtil.memPutInt(address + 24, image.width());
		MemoryUtil.memPutInt(address + 28, image.height());
	}

	public static void check(String what, int result) {
		if (result != SUCCESS) {
			throw new IllegalStateException("DLSS could not " + what + ", error " + Integer.toHexString(result));
		}
	}
}
