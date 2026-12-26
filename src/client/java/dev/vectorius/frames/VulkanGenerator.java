/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import dev.vectorius.render.Target;
import dev.vectorius.upscale.VulkanImage;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;

/**
 * What the libraries of AMD and NVIDIA have in common: they record their work into a command buffer of the Vulkan device of
 * the game, and get the picture without its interface. Showing it is not left to them.
 */
abstract class VulkanGenerator implements Generator {
	/** A context of a library, for pictures of one size. */
	interface Context extends AutoCloseable {
		/** Every image has the size of the screen. The vectors are fractions of it. */
		void record(VkCommandBuffer commands, VulkanImage color, VulkanImage depth, VulkanImage velocity, VulkanImage output, FrameMotion motion, boolean reset);

		@Override
		void close();
	}

	private final Target middle = new Target("Vectorius middle picture");

	protected final VulkanDevice device;
	private final boolean sampledLayout;
	private @Nullable Context context;
	private VulkanImage.@Nullable Output output;

	/** @param sampledLayout whether the inputs have to be in the layout made for sampling */
	VulkanGenerator(VulkanDevice device, boolean sampledLayout) {
		this.device = device;
		this.sampledLayout = sampledLayout;
	}

	/**
	 * @param commands already begun, for the libraries that have something to do when they start
	 * @param format of the pictures
	 */
	protected abstract Context create(VkCommandBuffer commands, int width, int height, int format);

	@Override
	public final @Nullable Target draw(RenderTarget main, FrameMotion motion) {
		int width = main.width;
		int height = main.height;
		GpuFormat format = main.getColorTexture().getFormat();
		boolean fresh = middle.ensure(format, width, height) || context == null;
		Target velocity = motion.velocity();
		Target depth = motion.depth();

		VulkanCommandEncoder encoder = device.createCommandEncoder();
		VkCommandBuffer commands = encoder.allocateAndBeginTransientCommandBuffer();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			if (fresh) {
				release();
				context = create(commands, width, height, VulkanConst.toVk(format));
				output = VulkanImage.Output.create(device, width, height, VulkanConst.toVk(format));
				output.prepare(commands, stack);
			}
			VulkanImage[] inputs = {VulkanImage.of(main.getColorTextureView()), VulkanImage.of(depth.view()), VulkanImage.of(velocity.view())};
			VulkanCommandEncoder.memoryBarrier(commands, stack);
			if (sampledLayout) {
				VulkanImage.layout(commands, stack, VK10.VK_IMAGE_LAYOUT_GENERAL, VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, inputs);
			}
			context.record(commands, inputs[0], inputs[1], inputs[2], output.image(), motion, fresh || !motion.continues());
			if (sampledLayout) {
				VulkanImage.layout(commands, stack, VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, VK10.VK_IMAGE_LAYOUT_GENERAL, inputs);
			}
			VulkanCommandEncoder.memoryBarrier(commands, stack);
			output.copyTo(middle.view(), commands, stack);
			VulkanCommandEncoder.memoryBarrier(commands, stack);
		}
		VulkanUtils.crashIfFailure(device, VK10.vkEndCommandBuffer(commands), "Failed to end the commands for the picture between frames");
		encoder.execute(commands);
		return fresh || !motion.continues() ? null : middle;
	}

	@Override
	public void close() {
		release();
		middle.close();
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
