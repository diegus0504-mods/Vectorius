/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.SharedLibrary;
import org.lwjgl.vulkan.VkCommandBuffer;

import java.io.IOException;

/**
 * Intel's XeSS for Vulkan, on the cards of any maker. The structures are written by hand, after {@code xess.h}
 * and {@code xess_vk.h} of version 3.0.2 of the XeSS SDK.
 */
final class XessUpscaler extends VulkanScaler {
	private static final int INVERTED_DEPTH = 1 << 1;
	private static final int RESPONSIVE_MASK = 1 << 3;
	private static final int LDR_COLOR = 1 << 6;
	/** From the smallest pictures it can work with to the largest, which are those of the size of the screen. */
	private static final int ULTRA_PERFORMANCE = 100;
	private static final int ANTI_ALIASING = 106;

	private static final int IMAGE_SIZE = 48;

	private static Functions functions;

	private String version = "XeSS";

	private record Functions(long getVersion, long createContext, long destroyContext, long getResolution, long setVelocityScale, long init, long execute) {
		Functions(SharedLibrary library) {
			this(OfficialLibrary.function(library, "xessGetVersion"), OfficialLibrary.function(library, "xessVKCreateContext"),
				OfficialLibrary.function(library, "xessDestroyContext"), OfficialLibrary.function(library, "xessGetOptimalInputResolution"),
				OfficialLibrary.function(library, "xessSetVelocityScale"), OfficialLibrary.function(library, "xessVKInit"),
				OfficialLibrary.function(library, "xessVKExecute"));
		}
	}

	XessUpscaler(VulkanDevice device) throws IOException {
		super(device, true);
		if (functions == null) {
			functions = new Functions(OfficialLibrary.XESS.load());
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long numbers = stack.ncalloc(2, 4, 2);
			check("version", JNI.invokePI(numbers, functions.getVersion));
			version = "XeSS " + MemoryUtil.memGetShort(numbers) + "." + MemoryUtil.memGetShort(numbers + 2) + "." + MemoryUtil.memGetShort(numbers + 4);
		}
	}

	@Override
	public String name() {
		return version;
	}

	@Override
	protected Context create(VkCommandBuffer commands, int renderWidth, int renderHeight, int width, int height) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long handle = stack.ncalloc(8, 1, 8);
			check("start", JNI.invokePPPPI(device.instance().vkInstance().address(), device.vkDevice().getPhysicalDevice().address(), device.vkDevice().address(),
				handle, functions.createContext));
			long context = MemoryUtil.memGetAddress(handle);
			try {
				long parameters = stack.ncalloc(8, 1, 64);
				MemoryUtil.memPutInt(parameters, width);
				MemoryUtil.memPutInt(parameters + 4, height);
				MemoryUtil.memPutInt(parameters + 8, quality(context, renderWidth, renderHeight, width, height));
				MemoryUtil.memPutInt(parameters + 12, INVERTED_DEPTH | RESPONSIVE_MASK | LDR_COLOR);
				check("start", JNI.invokePPI(context, parameters, functions.init));
				// Ours are fractions of the screen, it wants pixels.
				JNI.invokePV(context, (float) renderWidth, (float) renderHeight, functions.setVelocityScale);
			} catch (RuntimeException e) {
				JNI.invokePI(context, functions.destroyContext);
				throw e;
			}
			return new XessContext(context);
		}
	}

	/** The one meant for the largest pictures these fit in. */
	private static int quality(long context, int renderWidth, int renderHeight, int width, int height) {
		if (renderWidth == width && renderHeight == height) {
			return ANTI_ALIASING;
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long sizes = stack.ncalloc(4, 4, 8);
			MemoryUtil.memPutInt(sizes, width);
			MemoryUtil.memPutInt(sizes + 4, height);
			for (int quality = ANTI_ALIASING - 1; quality > ULTRA_PERFORMANCE; quality--) {
				check("sizes", JNI.invokePPPPPI(context, sizes, quality, sizes + 8, sizes + 16, sizes + 24, functions.getResolution));
				if (MemoryUtil.memGetInt(sizes + 16) <= renderWidth && MemoryUtil.memGetInt(sizes + 20) <= renderHeight) {
					return quality;
				}
			}
		}
		return ULTRA_PERFORMANCE;
	}

	private record XessContext(long handle) implements Context {
		@Override
		public void record(VkCommandBuffer commands, Frame frame, VulkanImage[] inputs, VulkanImage output, boolean fresh) {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				long parameters = stack.ncalloc(8, 1, 360);
				put(parameters, inputs[0]);
				put(parameters + IMAGE_SIZE, inputs[2]);
				put(parameters + 2 * IMAGE_SIZE, inputs[1]);
				put(parameters + 4 * IMAGE_SIZE, inputs[3]);
				put(parameters + 5 * IMAGE_SIZE, output);
				MemoryUtil.memPutFloat(parameters + 288, frame.jitter().x());
				MemoryUtil.memPutFloat(parameters + 292, frame.jitter().y());
				MemoryUtil.memPutFloat(parameters + 296, 1);
				MemoryUtil.memPutInt(parameters + 300, fresh || frame.reset() ? 1 : 0);
				MemoryUtil.memPutInt(parameters + 304, inputs[0].width());
				MemoryUtil.memPutInt(parameters + 308, inputs[0].height());
				check("work", JNI.invokePPPI(handle, commands.address(), parameters, functions.execute));
			}
		}

		private static void put(long address, VulkanImage image) {
			MemoryUtil.memPutLong(address, image.view());
			MemoryUtil.memPutLong(address + 8, image.image());
			MemoryUtil.memPutInt(address + 16, image.aspect());
			MemoryUtil.memPutInt(address + 24, 1);
			MemoryUtil.memPutInt(address + 32, 1);
			MemoryUtil.memPutInt(address + 36, image.format());
			MemoryUtil.memPutInt(address + 40, image.width());
			MemoryUtil.memPutInt(address + 44, image.height());
		}

		@Override
		public void close() {
			JNI.invokePI(handle, functions.destroyContext);
		}
	}

	/** Above zero are warnings. */
	private static void check(String what, int result) {
		if (result < 0) {
			throw new IllegalStateException("XeSS could not " + what + ", error " + result);
		}
	}
}
