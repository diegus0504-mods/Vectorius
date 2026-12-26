/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.upscale;

import com.mojang.renderpearl.api.textures.GpuSampler;
import dev.vectorius.upscale.MipBias;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL33C;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlSampler")
abstract class GlSamplerMixin implements MipBias.Biased {
	@Shadow
	@Final
	private int id;

	@Override
	public long vectorius$handle() {
		return id;
	}

	@Inject(method = "<init>", at = @At("TAIL"))
	private void vectorius$bias(CallbackInfo ci) {
		if (MipBias.creating() != 0) {
			GL33C.glSamplerParameterf(id, GL33C.GL_TEXTURE_LOD_BIAS, MipBias.creating());
		}
	}

	@Inject(method = "getId", at = @At("HEAD"), cancellable = true)
	private void vectorius$useTwin(CallbackInfoReturnable<Integer> cir) {
		MipBias.Biased twin = vectorius$bias == null ? null : vectorius$bias.twinOf((GpuSampler) this);
		if (twin != null) {
			cir.setReturnValue((int) twin.vectorius$handle());
		}
	}

	/** None in a twin. */
	@Unique
	private final @Nullable MipBias vectorius$bias = MipBias.creating() == 0 ? new MipBias() : null;

	@Inject(method = "close", at = @At("HEAD"))
	private void vectorius$closeTwin(CallbackInfo ci) {
		if (vectorius$bias != null) {
			vectorius$bias.close();
		}
	}
}
