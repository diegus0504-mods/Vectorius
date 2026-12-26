/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkImageCopy;
import org.lwjgl.vulkan.VkImageCreateInfo;
import org.lwjgl.vulkan.VkImageMemoryBarrier;
import org.lwjgl.vulkan.VkImageViewCreateInfo;

import java.nio.LongBuffer;

/** An image as the libraries of the makers of cards want to be told about it. The game keeps all of its own in the general layout. */
public record VulkanImage(long view, long image, int format, int aspect, int width, int height) {
	private static final int EVERYTHING = VK10.VK_ACCESS_MEMORY_READ_BIT | VK10.VK_ACCESS_MEMORY_WRITE_BIT;

	/** One those libraries can write to, which the game has no way to create. */
	public record Output(VulkanImage image, long memory) {
		public static Output create(VulkanDevice device, int width, int height, int format) {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				VkImageCreateInfo info = VkImageCreateInfo.calloc(stack).sType$Default()
					.imageType(VK10.VK_IMAGE_TYPE_2D).format(format).mipLevels(1).arrayLayers(1)
					.samples(VK10.VK_SAMPLE_COUNT_1_BIT).tiling(VK10.VK_IMAGE_TILING_OPTIMAL)
					.usage(VK10.VK_IMAGE_USAGE_STORAGE_BIT | VK10.VK_IMAGE_USAGE_SAMPLED_BIT | VK10.VK_IMAGE_USAGE_TRANSFER_SRC_BIT);
				info.extent().set(width, height, 1);
				VmaAllocationCreateInfo allocation = VmaAllocationCreateInfo.calloc(stack).usage(Vma.VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE);
				LongBuffer image = stack.mallocLong(1);
				PointerBuffer memory = stack.mallocPointer(1);
				VulkanUtils.crashIfFailure(device, Vma.vmaCreateImage(device.vma(), info, allocation, image, memory, null), "Failed to create the image to write to");
				VkImageViewCreateInfo viewInfo = VkImageViewCreateInfo.calloc(stack).sType$Default().image(image.get(0))
					.viewType(VK10.VK_IMAGE_VIEW_TYPE_2D).format(format);
				viewInfo.subresourceRange().aspectMask(VK10.VK_IMAGE_ASPECT_COLOR_BIT).levelCount(1).layerCount(1);
				LongBuffer view = stack.mallocLong(1);
				VulkanUtils.crashIfFailure(device, VK10.vkCreateImageView(device.vkDevice(), viewInfo, null, view), "Failed to create the view of the image to write to");
				return new Output(new VulkanImage(view.get(0), image.get(0), format, VK10.VK_IMAGE_ASPECT_COLOR_BIT, width, height), memory.get(0));
			}
		}

		/** Before its first use. */
		public void prepare(VkCommandBuffer commands, MemoryStack stack) {
			layout(commands, stack, VK10.VK_IMAGE_LAYOUT_UNDEFINED, VK10.VK_IMAGE_LAYOUT_GENERAL, image);
		}

		/** To one of the game of the same size and format. */
		public void copyTo(GpuTextureView target, VkCommandBuffer commands, MemoryStack stack) {
			VkImageCopy.Buffer whole = VkImageCopy.calloc(1, stack);
			whole.srcSubresource().aspectMask(VK10.VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1);
			whole.dstSubresource().aspectMask(VK10.VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1);
			whole.extent().set(image.width, image.height, 1);
			VK10.vkCmdCopyImage(commands, image.image, VK10.VK_IMAGE_LAYOUT_GENERAL, ((VulkanGpuTexture) target.texture()).vkImage(), VK10.VK_IMAGE_LAYOUT_GENERAL, whole);
		}

		/** Once the card is done with it. */
		public void destroy(VulkanDevice device) {
			VK10.vkDestroyImageView(device.vkDevice(), image.view, null);
			Vma.vmaDestroyImage(device.vma(), image.image, memory);
		}
	}

	public static VulkanImage of(GpuTextureView view) {
		GpuTexture texture = view.texture();
		GpuFormat format = texture.getFormat();
		return new VulkanImage(((VulkanGpuTextureView) view).vkImageView(), ((VulkanGpuTexture) texture).vkImage(), VulkanConst.toVk(format),
			VulkanConst.formatAspectMask(format), texture.getWidth(0), texture.getHeight(0));
	}

	public static void layout(VkCommandBuffer commands, MemoryStack stack, int from, int to, VulkanImage... images) {
		VkImageMemoryBarrier.Buffer barriers = VkImageMemoryBarrier.calloc(images.length, stack);
		for (int i = 0; i < images.length; i++) {
			VkImageMemoryBarrier barrier = barriers.get(i).sType$Default().oldLayout(from).newLayout(to)
				.srcAccessMask(from == VK10.VK_IMAGE_LAYOUT_UNDEFINED ? 0 : EVERYTHING).dstAccessMask(EVERYTHING)
				.srcQueueFamilyIndex(VK10.VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK10.VK_QUEUE_FAMILY_IGNORED).image(images[i].image);
			barrier.subresourceRange().aspectMask(images[i].aspect).levelCount(1).layerCount(1);
		}
		VK10.vkCmdPipelineBarrier(commands, VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, null, null, barriers);
	}
}
