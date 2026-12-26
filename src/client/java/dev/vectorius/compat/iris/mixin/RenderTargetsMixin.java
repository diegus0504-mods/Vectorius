/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.irisshaders.iris.targets.RenderTargets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Iris looks at a counter to know that the depth of the level is another texture. The upscaler gives it another one
 * without the counter moving, and every pack loaded between two frames would go on copying from the first.
 */
@Mixin(value = RenderTargets.class, remap = false)
abstract class RenderTargetsMixin {
	@Shadow
	private GpuTexture currentDepthTexture;
	@Shadow
	private int cachedDepthBufferVersion;

	@Inject(method = "resizeIfNeeded", at = @At("HEAD"))
	private void vectorius$anotherDepth(CallbackInfoReturnable<Boolean> cir, @Local(argsOnly = true, ordinal = 0) int version, @Local(argsOnly = true) GpuTexture depth) {
		if (depth != currentDepthTexture) {
			cachedDepthBufferVersion = version - 1;
		}
	}
}
