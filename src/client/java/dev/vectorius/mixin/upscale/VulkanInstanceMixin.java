/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.upscale;

import com.mojang.renderpearl.backend.vulkan.VulkanInstance;
import org.lwjgl.vulkan.VK;
import org.lwjgl.vulkan.VK13;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The game asks for Vulkan 1.2 and XeSS wants to be allowed to use 1.3. What the game does with it stays the same. */
@Mixin(VulkanInstance.class)
abstract class VulkanInstanceMixin {
	@ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/VkApplicationInfo;apiVersion(I)Lorg/lwjgl/vulkan/VkApplicationInfo;", remap = false))
	private int vectorius$allowNewer(int version) {
		return Math.max(version, Math.min(VK.getInstanceVersionSupported(), VK13.VK_API_VERSION_1_3));
	}
}
