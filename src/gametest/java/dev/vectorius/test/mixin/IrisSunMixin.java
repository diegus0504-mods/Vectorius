/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test.mixin;

import dev.vectorius.test.FramePath;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.uniforms.CelestialUniforms;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = {CelestialUniforms.class, ShadowRenderer.class}, remap = false)
abstract class IrisSunMixin {
	@Inject(method = "getSunAngle", at = @At("RETURN"), cancellable = true)
	private static void vectorius$hurry(CallbackInfoReturnable<Float> ci) {
		ci.setReturnValue(ci.getReturnValue() + 360 * FramePath.sunOffset());
	}
}
