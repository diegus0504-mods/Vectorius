/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.vectorius.Vectorius;
import dev.vectorius.compat.iris.ShaderSourcePatcher;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.uniforms.CommonUniforms;
import org.joml.Vector2f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CommonUniforms.class, remap = false)
abstract class CommonUniformsMixin {
	@Inject(method = "addNonDynamicUniforms", at = @At("HEAD"))
	private static void vectorius$addJitter(CallbackInfo ci, @Local(argsOnly = true) UniformHolder uniforms) {
		uniforms.uniform2f(UniformUpdateFrequency.PER_FRAME, ShaderSourcePatcher.JITTER, () -> {
			var jitter = Vectorius.upscaler().jitter();
			return new Vector2f(2 * jitter.u(), 2 * jitter.v());
		});
	}
}
