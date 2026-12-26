/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import dev.vectorius.Vectorius;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void vectorius$begin(CallbackInfo ci) {
		Vectorius.renderer().beginFrame();
		Vectorius.motion().beginFrame();
		Vectorius.motion().start();
		Vectorius.handMotion().beginFrame();
	}

	@Inject(method = "render", at = @At("RETURN"))
	private void vectorius$end(CallbackInfo ci) {
		Vectorius.motion().stop();
	}
}
