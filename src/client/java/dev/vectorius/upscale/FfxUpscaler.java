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
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkCommandBuffer;

/** AMD's FSR upscaler for Vulkan, after {@code ffx_upscale.h} of version 2.4.0 of the FSR SDK. */
final class FfxUpscaler implements AutoCloseable {
	private static final int DEPTH_INVERTED = 1 << 3;

	private static final long CREATE = 0x10000;
	private static final long CREATE_VERSION = 0x1000B;
	private static final long DISPATCH = 0x10001;
	/** The newest one that needs nothing special of the card. The library names them with these numbers. */
	static final long FSR_3_1_6 = 0xF5A5CA1E00C01006L;
	private static final int VERSION = 4 << 22 | 1 << 12 | 2;

	private static final int CREATE_SIZE = 48;
	private static final int DISPATCH_SIZE = 432;

	private final FfxContext context;
	private final int renderWidth;
	private final int renderHeight;
	private final int displayWidth;
	private final int displayHeight;

	/** What changes every frame. Colours are light, and the exposure says how much of it is a lot. Jitter in render pixels. */
	record Frame(VulkanImage color, VulkanImage depth, VulkanImage velocity, @Nullable VulkanImage reactive, @Nullable VulkanImage exposure, VulkanImage output,
		float jitterX, float jitterY, float milliseconds, boolean reset, float near, float far, float verticalFov) {
	}

	/** @param wanted the number of a version, or 0 for the best one the card and its driver can do */
	FfxUpscaler(FfxContext.Library library, VulkanDevice device, int renderWidth, int renderHeight, int displayWidth, int displayHeight, long wanted) {
		this.renderWidth = renderWidth;
		this.renderHeight = renderHeight;
		this.displayWidth = displayWidth;
		this.displayHeight = displayHeight;
		context = new FfxContext(library, device, CREATE, CREATE_SIZE, description -> {
			MemoryUtil.memPutInt(description + 16, DEPTH_INVERTED);
			MemoryUtil.memPutInt(description + 20, renderWidth);
			MemoryUtil.memPutInt(description + 24, renderHeight);
			MemoryUtil.memPutInt(description + 28, inBlocks(displayWidth));
			MemoryUtil.memPutInt(description + 32, inBlocks(displayHeight));
		}, CREATE_VERSION, VERSION, wanted);
	}

	/** FSR 4 works in blocks of 16. Without room for the last one it mixes black into the bottom of a screen of 1080 lines. */
	private static int inBlocks(int size) {
		return size + 15 & ~15;
	}

	String version() {
		return context.version();
	}

	void dispatch(VkCommandBuffer commands, Frame frame) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long description = stack.ncalloc(8, 1, DISPATCH_SIZE);
			MemoryUtil.memPutLong(description, DISPATCH);
			MemoryUtil.memPutAddress(description + 16, commands.address());
			long resources = description + 24;
			FfxContext.putInput(resources, frame.color);
			FfxContext.putInput(resources + FfxContext.RESOURCE_SIZE, frame.depth);
			FfxContext.putInput(resources + 2 * FfxContext.RESOURCE_SIZE, frame.velocity);
			FfxContext.putInput(resources + 3 * FfxContext.RESOURCE_SIZE, frame.exposure);
			FfxContext.putInput(resources + 4 * FfxContext.RESOURCE_SIZE, frame.reactive);
			FfxContext.putOutput(resources + 6 * FfxContext.RESOURCE_SIZE, frame.output);
			MemoryUtil.memPutFloat(description + 360, frame.jitterX);
			MemoryUtil.memPutFloat(description + 364, frame.jitterY);
			MemoryUtil.memPutFloat(description + 368, renderWidth);
			MemoryUtil.memPutFloat(description + 372, renderHeight);
			MemoryUtil.memPutInt(description + 376, renderWidth);
			MemoryUtil.memPutInt(description + 380, renderHeight);
			MemoryUtil.memPutInt(description + 384, displayWidth);
			MemoryUtil.memPutInt(description + 388, displayHeight);
			// 392 is whether to sharpen: its own does, but leaves flat areas like the sky a bit darker.
			MemoryUtil.memPutFloat(description + 400, frame.milliseconds);
			MemoryUtil.memPutFloat(description + 404, 1);
			MemoryUtil.memPutByte(description + 408, (byte) (frame.reset ? 1 : 0));
			MemoryUtil.memPutFloat(description + 412, frame.near);
			MemoryUtil.memPutFloat(description + 416, frame.far);
			MemoryUtil.memPutFloat(description + 420, frame.verticalFov);
			MemoryUtil.memPutFloat(description + 424, 1);
			context.dispatch("dispatch", description);
		}
	}

	/** Only once the graphics card is done with everything dispatched. */
	@Override
	public void close() {
		context.close();
	}
}
