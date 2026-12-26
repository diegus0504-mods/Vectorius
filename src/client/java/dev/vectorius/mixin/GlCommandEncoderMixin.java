/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin;

import com.mojang.renderpearl.api.textures.GpuTexture;
import com.llamalad7.mixinextras.sugar.Local;
import org.lwjgl.opengl.GL33C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Once anyone reads a depth texture back, 26.3 cannot read a color texture any more. Screenshots do, and so do we. */
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlCommandEncoder")
abstract class GlCommandEncoderMixin {
	@Inject(method = "copyTextureToBuffer(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lcom/mojang/renderpearl/api/buffers/GpuBuffer;JLjava/lang/Runnable;IIIII)V", require = 0,
		at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/opengl/GlStateManager;_readPixels(IIIIIIJ)V"))
	private void vectorius$readColor(CallbackInfo ci, @Local(argsOnly = true, ordinal = 0) GpuTexture source) {
		if (!source.getFormat().hasDepthAspect()) {
			GL33C.glReadBuffer(GL33C.GL_COLOR_ATTACHMENT0);
		}
	}
}
