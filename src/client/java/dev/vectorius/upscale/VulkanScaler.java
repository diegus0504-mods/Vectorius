/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import dev.vectorius.mixin.upscale.FrontendGpuDeviceAccessor;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;

/**
 * What the libraries of AMD, Intel and NVIDIA have in common: they record their work into a command buffer of
 * the Vulkan device of the game, and write to an image the game has no way to create. The game keeps every
 * image in the general layout.
 */
public abstract class VulkanScaler implements Scaler {
	/** A context of a library, for pictures of one size. */
	interface Context extends AutoCloseable {
		/** The inputs can be sampled and the output written to. */
		void record(VkCommandBuffer commands, Frame frame, VulkanImage[] inputs, VulkanImage output, boolean fresh);

		@Override
		void close();
	}

	protected final VulkanDevice device;
	private final boolean sampledLayout;
	private @Nullable Context context;
	private VulkanImage.@Nullable Output output;
	private boolean outputIsNew;
	private int renderWidth;
	private int renderHeight;

	/** @param sampledLayout whether the inputs have to be in the layout made for sampling */
	protected VulkanScaler(VulkanDevice device, boolean sampledLayout) {
		this.device = device;
		this.sampledLayout = sampledLayout;
	}

	/** Null when the game does not run on Vulkan. */
	public static @Nullable VulkanDevice gameDevice() {
		return RenderSystem.getDevice() instanceof FrontendGpuDeviceAccessor frontend && frontend.vectorius$backend() instanceof VulkanDevice vulkan ? vulkan : null;
	}

	/** @param commands already begun, for the libraries that have something to do when they start */
	protected abstract Context create(VkCommandBuffer commands, int renderWidth, int renderHeight, int width, int height);

	@Override
	public final void upscale(Frame frame) {
		int width = frame.width();
		int height = frame.height();
		boolean fresh = context == null || renderWidth != frame.small().width || renderHeight != frame.small().height
			|| output.image().width() != width || output.image().height() != height;
		if (fresh) {
			release();
		}
		VulkanCommandEncoder encoder = device.createCommandEncoder();
		VkCommandBuffer commands = encoder.allocateAndBeginTransientCommandBuffer();
		if (fresh) {
			renderWidth = frame.small().width;
			renderHeight = frame.small().height;
			context = create(commands, renderWidth, renderHeight, width, height);
			output = VulkanImage.Output.create(device, width, height, VulkanConst.toVk(frame.output().texture().getFormat()));
			outputIsNew = true;
		}
		VulkanImage[] inputs = {VulkanImage.of(frame.color()), VulkanImage.of(frame.depth()), VulkanImage.of(frame.velocity()), VulkanImage.of(frame.reactive())};
		try (MemoryStack stack = MemoryStack.stackPush()) {
			if (outputIsNew) {
				outputIsNew = false;
				output.prepare(commands, stack);
			}
			VulkanCommandEncoder.memoryBarrier(commands, stack);
			if (sampledLayout) {
				VulkanImage.layout(commands, stack, VK10.VK_IMAGE_LAYOUT_GENERAL, VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, inputs);
			}
			context.record(commands, frame, inputs, output.image(), fresh);
			if (sampledLayout) {
				VulkanImage.layout(commands, stack, VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, VK10.VK_IMAGE_LAYOUT_GENERAL, inputs);
			}
			VulkanCommandEncoder.memoryBarrier(commands, stack);
			output.copyTo(frame.output(), commands, stack);
			VulkanCommandEncoder.memoryBarrier(commands, stack);
		}
		VulkanUtils.crashIfFailure(device, VK10.vkEndCommandBuffer(commands), "Failed to end the upscaling commands");
		encoder.execute(commands);
	}

	@Override
	public void close() {
		release();
	}

	/** The card may still be working with them, so they go when the game says it is not. */
	private void release() {
		Context oldContext = context;
		VulkanImage.Output oldOutput = output;
		context = null;
		output = null;
		if (oldContext == null && oldOutput == null) {
			return;
		}
		device.createCommandEncoder().queueForDestroy(() -> {
			if (oldContext != null) {
				oldContext.close();
			}
			if (oldOutput != null) {
				oldOutput.destroy(device);
			}
		});
	}
}
