/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris.mixin;

import dev.vectorius.compat.iris.FixedCost;
import net.irisshaders.iris.shadows.ShadowRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ShadowRenderer.class, remap = false)
abstract class ShadowRendererMixin {
	@Inject(method = "renderShadows", at = @At("HEAD"))
	private void vectorius$begin(CallbackInfo ci) {
		FixedCost.all().begin();
	}

	@Inject(method = "renderShadows", at = @At("RETURN"))
	private void vectorius$end(CallbackInfo ci) {
		FixedCost.all().end();
	}
}
