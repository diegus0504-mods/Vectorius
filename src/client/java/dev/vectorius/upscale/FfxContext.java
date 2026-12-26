/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.SharedLibrary;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkDevice;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongConsumer;

/**
 * What all the effects of AMD's FSR SDK have in common, through the C interface of their signed libraries. The structures
 * are written by hand, after {@code ffx_api.h} of version 2.4.0. Every description begins with its type and the address of the next one.
 */
public final class FfxContext implements AutoCloseable {
	/** Where the contents of a description begin. */
	public static final int HEADER = 16;
	public static final int RESOURCE_SIZE = 48;
	public static final int STATE_COMMON = 1;
	public static final int STATE_UNORDERED_ACCESS = 1 << 1;
	private static final int TEXTURE_2D = 2;
	private static final int USAGE_UAV = 1 << 1;
	private static final int USAGE_DEPTH = 1 << 2;

	private static final long CREATE_BACKEND_VK = 0x01000003;
	private static final long QUERY_VERSIONS = 4;
	private static final long OVERRIDE_VERSION = 5;
	private static final long QUERY_PROVIDER = 6;
	private static final int BACKEND_SIZE = 40;
	private static final int VERSION_SIZE = 24;
	private static final int MOST_VERSIONS = 16;

	private final Library library;
	private final VulkanDevice device;
	/** Holds the context, and the descriptions the library wants alive for as long as it. */
	private final long context;
	private final long descriptions;

	/** The functions of a loaded library. */
	public static final class Library {
		private final long createContext;
		private final long destroyContext;
		private final long configure;
		private final long query;
		private final long dispatch;

		public Library(SharedLibrary library) {
			createContext = OfficialLibrary.function(library, "ffxCreateContext");
			destroyContext = OfficialLibrary.function(library, "ffxDestroyContext");
			configure = OfficialLibrary.function(library, "ffxConfigure");
			query = OfficialLibrary.function(library, "ffxQuery");
			dispatch = OfficialLibrary.function(library, "ffxDispatch");
		}

		/** The versions of an effect this card and its driver can do, by their names. */
		public Map<String, Long> versions(VkDevice device, long effect) {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				long query = stack.ncalloc(8, 1, 56);
				long card = stack.ncalloc(8, 1, 24);
				long count = stack.ncalloc(8, 1, 8);
				long ids = stack.ncalloc(8, MOST_VERSIONS, 8);
				long names = stack.ncalloc(8, MOST_VERSIONS, 8);
				putDevice(card, device);
				MemoryUtil.memPutLong(count, MOST_VERSIONS);
				MemoryUtil.memPutLong(query, QUERY_VERSIONS);
				MemoryUtil.memPutLong(query + 16, effect);
				MemoryUtil.memPutAddress(query + 24, card);
				MemoryUtil.memPutAddress(query + 32, count);
				MemoryUtil.memPutAddress(query + 40, ids);
				MemoryUtil.memPutAddress(query + 48, names);
				check("versions", JNI.invokePPI(0L, query, this.query));
				Map<String, Long> result = new LinkedHashMap<>();
				for (int i = 0; i < Math.min(MOST_VERSIONS, MemoryUtil.memGetLong(count)); i++) {
					result.put(MemoryUtil.memUTF8(MemoryUtil.memGetAddress(names + 8L * i)), MemoryUtil.memGetLong(ids + 8L * i));
				}
				return result;
			}
		}
	}

	/**
	 * @param size of the description of the effect, whose contents {@code fill} writes given its address
	 * @param versionType of the description that says which {@code version} of its header this was written for
	 * @param wanted the number of a version, or 0 for the best one the card and its driver can do
	 */
	public FfxContext(Library library, VulkanDevice device, long type, int size, LongConsumer fill, long versionType, int version, long wanted) {
		this.library = library;
		this.device = device;
		context = MemoryUtil.nmemCallocChecked(1, 8);
		descriptions = MemoryUtil.nmemCallocChecked(1, size + BACKEND_SIZE + 2 * VERSION_SIZE);
		long backend = descriptions + size;
		long header = backend + BACKEND_SIZE;

		MemoryUtil.memPutLong(descriptions, type);
		MemoryUtil.memPutAddress(descriptions + 8, backend);
		fill.accept(descriptions);

		MemoryUtil.memPutLong(backend, CREATE_BACKEND_VK);
		MemoryUtil.memPutAddress(backend + 8, header);
		putDevice(backend + HEADER, device.vkDevice());

		MemoryUtil.memPutLong(header, versionType);
		MemoryUtil.memPutInt(header + HEADER, version);
		if (wanted != 0) {
			long override = header + VERSION_SIZE;
			MemoryUtil.memPutAddress(header + 8, override);
			MemoryUtil.memPutLong(override, OVERRIDE_VERSION);
			MemoryUtil.memPutLong(override + HEADER, wanted);
		}

		int result = JNI.invokePPPI(context, descriptions, 0L, library.createContext);
		if (result != 0) {
			MemoryUtil.nmemFree(descriptions);
			MemoryUtil.nmemFree(context);
			throw new IllegalStateException("FSR could not start, error " + result);
		}
	}

	private static void putDevice(long address, VkDevice device) {
		MemoryUtil.memPutAddress(address, device.address());
		MemoryUtil.memPutAddress(address + 8, device.getPhysicalDevice().address());
		MemoryUtil.memPutAddress(address + 16, FfxFunctions.GET);
	}

	/** The version really in use: a new enough driver may bring its own. */
	public String version() {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long query = stack.ncalloc(8, 1, 32);
			MemoryUtil.memPutLong(query, QUERY_PROVIDER);
			query("version", query);
			long name = MemoryUtil.memGetAddress(query + 24);
			return name == 0 ? "?" : MemoryUtil.memUTF8(name);
		}
	}

	public void query(String what, long description) {
		check(what, JNI.invokePPI(context, description, library.query));
	}

	public void configure(String what, long description) {
		check(what, JNI.invokePPI(context, description, library.configure));
	}

	public void dispatch(String what, long description) {
		FfxFunctions.recording(device, () -> check(what, JNI.invokePPI(context, description, library.dispatch)));
	}

	/** An image to read. Does nothing without one. */
	public static void putInput(long address, @Nullable VulkanImage image) {
		if (image != null) {
			put(address, image, image.format() == VK10.VK_FORMAT_D32_SFLOAT ? USAGE_DEPTH : 0, STATE_COMMON);
		}
	}

	public static void putOutput(long address, VulkanImage image) {
		put(address, image, USAGE_UAV, STATE_UNORDERED_ACCESS);
	}

	private static void put(long address, VulkanImage image, int usage, int state) {
		MemoryUtil.memPutLong(address, image.image());
		MemoryUtil.memPutInt(address + 8, TEXTURE_2D);
		MemoryUtil.memPutInt(address + 12, format(image.format()));
		MemoryUtil.memPutInt(address + 16, image.width());
		MemoryUtil.memPutInt(address + 20, image.height());
		MemoryUtil.memPutInt(address + 24, 1);
		MemoryUtil.memPutInt(address + 28, 1);
		MemoryUtil.memPutInt(address + 32, 0);
		MemoryUtil.memPutInt(address + 36, usage);
		MemoryUtil.memPutInt(address + 40, state);
	}

	/** The number it has for a format of Vulkan. */
	public static int format(int vulkan) {
		return switch (vulkan) {
			case VK10.VK_FORMAT_R16G16B16A16_SFLOAT -> 4;
			case VK10.VK_FORMAT_R8G8B8A8_UNORM -> 10;
			case VK10.VK_FORMAT_R16G16_SFLOAT -> 18;
			case VK10.VK_FORMAT_R8_UNORM -> 25;
			case VK10.VK_FORMAT_D32_SFLOAT, VK10.VK_FORMAT_R32_SFLOAT -> 28;
			default -> throw new IllegalArgumentException("FSR is not told how to read format " + vulkan);
		};
	}

	private static void check(String what, int result) {
		if (result != 0) {
			throw new IllegalStateException("FSR " + what + " failed, error " + result);
		}
	}

	/** Only once the graphics card is done with everything dispatched. */
	@Override
	public void close() {
		JNI.invokePPI(context, 0L, library.destroyContext);
		MemoryUtil.nmemFree(descriptions);
		MemoryUtil.nmemFree(context);
	}
}
