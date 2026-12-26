/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.KHRExternalMemoryWin32;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VK11;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkExternalMemoryImageCreateInfo;
import org.lwjgl.vulkan.VkImageBlit;
import org.lwjgl.vulkan.VkImageCreateInfo;
import org.lwjgl.vulkan.VkImageMemoryBarrier;
import org.lwjgl.vulkan.VkImportMemoryWin32HandleInfoKHR;
import org.lwjgl.vulkan.VkMemoryAllocateInfo;
import org.lwjgl.vulkan.VkMemoryDedicatedAllocateInfo;
import org.lwjgl.vulkan.VkMemoryRequirements;
import org.lwjgl.vulkan.VkMemoryWin32HandlePropertiesKHR;

import java.nio.LongBuffer;

/** A texture of DirectX 12 that Vulkan writes to. */
record SharedImage(long texture, long image, long memory, int width, int height) {
	private static final int HANDLE_TYPE = VK11.VK_EXTERNAL_MEMORY_HANDLE_TYPE_D3D12_RESOURCE_BIT;
	private static final int COLOR = VK10.VK_IMAGE_ASPECT_COLOR_BIT;

	/** The same format has a number in each of the two. */
	static SharedImage create(VulkanDevice vulkan, DirectX directX, int vulkanFormat, int directFormat, int width, int height) {
		VkDevice device = vulkan.vkDevice();
		long texture = 0;
		long handle = 0;
		long image = 0;
		long memory = 0;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			texture = directX.createSharedTexture(directFormat, width, height);
			handle = directX.share(texture);
			VkImageCreateInfo info = VkImageCreateInfo.calloc(stack).sType$Default()
				.pNext(VkExternalMemoryImageCreateInfo.calloc(stack).sType$Default().handleTypes(HANDLE_TYPE))
				.imageType(VK10.VK_IMAGE_TYPE_2D).format(vulkanFormat).mipLevels(1).arrayLayers(1)
				.samples(VK10.VK_SAMPLE_COUNT_1_BIT).tiling(VK10.VK_IMAGE_TILING_OPTIMAL).usage(VK10.VK_IMAGE_USAGE_TRANSFER_DST_BIT);
			info.extent().set(width, height, 1);
			LongBuffer made = stack.callocLong(1);
			VulkanUtils.crashIfFailure(vulkan, VK10.vkCreateImage(device, info, null, made), "Failed to create an image shared with DirectX");
			image = made.get(0);
			VkMemoryWin32HandlePropertiesKHR properties = VkMemoryWin32HandlePropertiesKHR.calloc(stack).sType$Default();
			VulkanUtils.crashIfFailure(vulkan, KHRExternalMemoryWin32.vkGetMemoryWin32HandlePropertiesKHR(device, HANDLE_TYPE, handle, properties), "Failed to ask about memory of DirectX");
			VkMemoryRequirements requirements = VkMemoryRequirements.calloc(stack);
			VK10.vkGetImageMemoryRequirements(device, image, requirements);
			int types = properties.memoryTypeBits() & requirements.memoryTypeBits();
			if (types == 0) {
				throw new IllegalStateException("Vulkan cannot use memory of DirectX for format " + vulkanFormat);
			}
			VkMemoryAllocateInfo allocation = VkMemoryAllocateInfo.calloc(stack).sType$Default()
				.pNext(VkImportMemoryWin32HandleInfoKHR.calloc(stack).sType$Default().handleType(HANDLE_TYPE).handle(handle))
				.pNext(VkMemoryDedicatedAllocateInfo.calloc(stack).sType$Default().image(image))
				.allocationSize(requirements.size()).memoryTypeIndex(Integer.numberOfTrailingZeros(types));
			VulkanUtils.crashIfFailure(vulkan, VK10.vkAllocateMemory(device, allocation, null, made), "Failed to import memory of DirectX");
			memory = made.get(0);
			VulkanUtils.crashIfFailure(vulkan, VK10.vkBindImageMemory(device, image, memory, 0), "Failed to bind memory of DirectX");
			return new SharedImage(texture, image, memory, width, height);
		} catch (RuntimeException e) {
			destroy(device, texture, image, memory);
			throw e;
		} finally {
			if (handle != 0) {
				DirectX.closeHandle(handle);
			}
		}
	}

	/** The pictures of the game are upside down. They may have more pixels. */
	void fill(VulkanDevice vulkan, VkCommandBuffer commands, GpuTextureView from) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			hand(commands, stack, VK10.VK_QUEUE_FAMILY_IGNORED, true);
			VkImageBlit.Buffer region = VkImageBlit.calloc(1, stack);
			region.srcSubresource().aspectMask(COLOR).layerCount(1);
			region.dstSubresource().aspectMask(COLOR).layerCount(1);
			region.srcOffsets(1).set(from.getWidth(0), from.getHeight(0), 1);
			region.dstOffsets(0).set(0, height, 0);
			region.dstOffsets(1).set(width, 0, 1);
			VK10.vkCmdBlitImage(commands, ((VulkanGpuTexture) from.texture()).vkImage(), VK10.VK_IMAGE_LAYOUT_GENERAL, image,
				VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region, VK10.VK_FILTER_NEAREST);
			hand(commands, stack, vulkan.graphicsQueue().queueFamilyIndex(), false);
		}
	}

	/** Gives it to DirectX, or takes it back: then what was in it is not needed, and nobody has to give it. */
	private void hand(VkCommandBuffer commands, MemoryStack stack, int family, boolean toVulkan) {
		VkImageMemoryBarrier.Buffer barrier = VkImageMemoryBarrier.calloc(1, stack).sType$Default()
			.oldLayout(toVulkan ? VK10.VK_IMAGE_LAYOUT_UNDEFINED : VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL)
			.newLayout(toVulkan ? VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL : VK10.VK_IMAGE_LAYOUT_GENERAL)
			.srcAccessMask(toVulkan ? 0 : VK10.VK_ACCESS_TRANSFER_WRITE_BIT).dstAccessMask(toVulkan ? VK10.VK_ACCESS_TRANSFER_WRITE_BIT : 0)
			.srcQueueFamilyIndex(family).dstQueueFamilyIndex(toVulkan ? VK10.VK_QUEUE_FAMILY_IGNORED : VK11.VK_QUEUE_FAMILY_EXTERNAL).image(image);
		barrier.subresourceRange().aspectMask(COLOR).levelCount(1).layerCount(1);
		VK10.vkCmdPipelineBarrier(commands, VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, null, null, barrier);
	}

	/** Once neither of the two uses it. */
	void destroy(VulkanDevice vulkan) {
		destroy(vulkan.vkDevice(), texture, image, memory);
	}

	private static void destroy(VkDevice device, long texture, long image, long memory) {
		VK10.vkDestroyImage(device, image, null);
		VK10.vkFreeMemory(device, memory, null);
		DirectX.release(texture);
	}
}
