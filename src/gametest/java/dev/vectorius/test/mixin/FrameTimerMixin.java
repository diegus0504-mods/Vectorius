/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test.mixin;

import dev.vectorius.test.FrameTimer;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class FrameTimerMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void vectorius$begin(CallbackInfo ci) {
		FrameTimer.beginRender();
	}

	@Inject(method = "render", at = @At("RETURN"))
	private void vectorius$end(CallbackInfo ci) {
		FrameTimer.endRender();
	}
}
