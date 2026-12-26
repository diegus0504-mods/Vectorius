/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.upscale;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import dev.vectorius.frames.FrameGeneration;
import dev.vectorius.upscale.Dlss;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VulkanDevice.class)
abstract class VulkanDeviceMixin {
	/** The game begins to destroy before it waits, as closing its swapchain already did. With XeSS there is none. */
	@Inject(method = "close", at = @At("HEAD"))
	private void vectorius$wait(CallbackInfo ci) {
		FrameGeneration.waitForCard(((VulkanDevice) (Object) this).vkDevice());
	}

	/** What NVIDIA made has to go once nobody uses it and before the device does. */
	@Inject(method = "close", at = @At(value = "INVOKE", target = "Lorg/lwjgl/util/vma/Vma;vmaDestroyAllocator(J)V", remap = false))
	private void vectorius$stopDlss(CallbackInfo ci) {
		Dlss.stop((VulkanDevice) (Object) this);
	}
}
