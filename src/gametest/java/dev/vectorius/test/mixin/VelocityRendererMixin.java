/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test.mixin;

import dev.vectorius.render.VelocityRenderer;
import dev.vectorius.test.FrameTimer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = VelocityRenderer.class, remap = false)
abstract class VelocityRendererMixin {
	@Inject(method = "afterLevel", at = @At("HEAD"))
	private void vectorius$begin(CallbackInfo ci) {
		FrameTimer.beginPasses();
	}

	@Inject(method = "afterLevel", at = @At("RETURN"))
	private void vectorius$end(CallbackInfo ci) {
		FrameTimer.endPasses();
	}
}
