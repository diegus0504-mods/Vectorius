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
import org.lwjgl.vulkan.VkCommandBuffer;

import java.io.IOException;

/** NVIDIA's DLSS for Vulkan. Only their own cards can do it. */
final class DlssUpscaler extends VulkanScaler {
	private static Functions functions;

	private record Functions(long create, long record, long release) {
	}

	DlssUpscaler(VulkanDevice device) throws IOException {
		super(device, true);
		Dlss.start(device, OfficialLibrary.DLSS);
		if (functions == null) {
			functions = new Functions(Dlss.function("create"), Dlss.function("record"), Dlss.function("release"));
		}
	}

	@Override
	public String name() {
		return "DLSS";
	}

	@Override
	protected Context create(VkCommandBuffer commands, int renderWidth, int renderHeight, int width, int height) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long handle = stack.ncalloc(8, 1, 8);
			long sizes = MemoryUtil.memAddress(stack.ints(renderWidth, renderHeight, width, height, quality((float) width / renderWidth)));
			Dlss.check("create", JNI.invokePPPPI(device.vkDevice().address(), commands.address(), sizes, handle, functions.create));
			long feature = MemoryUtil.memGetAddress(handle);
			return new Context() {
				@Override
				public void record(VkCommandBuffer commands, Frame frame, VulkanImage[] inputs, VulkanImage output, boolean fresh) {
					DlssUpscaler.record(feature, commands, frame, inputs, output, fresh);
				}

				@Override
				public void close() {
					JNI.invokePI(feature, functions.release);
				}
			};
		}
	}

	private static int quality(float ratio) {
		if (ratio < 1.01F) {
			return 5;
		}
		return ratio < 1.6F ? 2 : ratio < 1.85F ? 1 : ratio < 2.5F ? 0 : 3;
	}

	private static void record(long feature, VkCommandBuffer commands, Frame frame, VulkanImage[] inputs, VulkanImage output, boolean fresh) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long parameters = stack.ncalloc(8, 1, 184);
			for (int i = 0; i < inputs.length; i++) {
				Dlss.put(parameters + (long) i * Dlss.IMAGE_SIZE, inputs[i]);
			}
			Dlss.put(parameters + 4 * Dlss.IMAGE_SIZE, output);
			MemoryUtil.memPutFloat(parameters + 160, frame.jitter().x());
			MemoryUtil.memPutFloat(parameters + 164, frame.jitter().y());
			// Ours are fractions of the screen, it wants pixels.
			MemoryUtil.memPutFloat(parameters + 168, inputs[0].width());
			MemoryUtil.memPutFloat(parameters + 172, inputs[0].height());
			MemoryUtil.memPutFloat(parameters + 176, frame.milliseconds());
			MemoryUtil.memPutInt(parameters + 180, fresh || frame.reset() ? 1 : 0);
			Dlss.check("work", JNI.invokePPPI(commands.address(), feature, parameters, functions.record));
		}
	}
}
