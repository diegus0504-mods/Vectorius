/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.latency;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSurface;
import dev.vectorius.Vectorius;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkAllocationCallbacks;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPresentInfoKHR;
import org.lwjgl.vulkan.VkQueue;
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.LongBuffer;

@Mixin(VulkanGpuSurface.class)
abstract class VulkanGpuSurfaceMixin {
	@Unique
	private long vectorius$acquireStart;

	@Inject(method = "acquireNextTexture", at = @At("HEAD"))
	private void vectorius$beforeAcquire(CallbackInfo ci) {
		vectorius$acquireStart = System.nanoTime();
	}

	@Inject(method = "acquireNextTexture", at = @At("RETURN"))
	private void vectorius$afterAcquire(CallbackInfo ci) {
		if (vectorius$acquireStart != 0) {
			long now = System.nanoTime();
			Vectorius.latency().acquired(now - vectorius$acquireStart, now);
			vectorius$acquireStart = 0;
		}
	}

	@WrapOperation(method = "present", at = @At(value = "INVOKE", remap = false,
		target = "Lorg/lwjgl/vulkan/KHRSwapchain;vkQueuePresentKHR(Lorg/lwjgl/vulkan/VkQueue;Lorg/lwjgl/vulkan/VkPresentInfoKHR;)I"))
	private int vectorius$present(VkQueue queue, VkPresentInfoKHR info, Operation<Integer> original) {
		Vectorius.latency().beforePresent();
		int result = original.call(queue, info);
		Vectorius.latency().afterPresent();
		return result;
	}

	@WrapOperation(method = "configure", at = @At(value = "INVOKE", remap = false,
		target = "Lorg/lwjgl/vulkan/KHRSwapchain;vkCreateSwapchainKHR(Lorg/lwjgl/vulkan/VkDevice;Lorg/lwjgl/vulkan/VkSwapchainCreateInfoKHR;Lorg/lwjgl/vulkan/VkAllocationCallbacks;Ljava/nio/LongBuffer;)I"))
	private int vectorius$create(VkDevice device, VkSwapchainCreateInfoKHR info, VkAllocationCallbacks allocator, LongBuffer swapchain, Operation<Integer> original) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			Vectorius.latency().creatingSwapchain(info, stack);
			int result = original.call(device, info, allocator, swapchain);
			if (result == 0) {
				Vectorius.latency().createdSwapchain(swapchain.get(0));
			}
			return result;
		}
	}

	@Inject(method = "destroySwapchain", at = @At("HEAD"))
	private void vectorius$destroy(CallbackInfo ci) {
		Vectorius.latency().destroyingSwapchain();
	}
}
