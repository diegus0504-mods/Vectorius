/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test.mixin;

import dev.vectorius.test.ShaderClock;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Torches flicker at random even while the world is frozen. */
@Mixin(LightmapRenderStateExtractor.class)
abstract class LightFlickerMixin {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void vectorius$freeze(CallbackInfo ci) {
		if (ShaderClock.strength == 0) {
			ci.cancel();
		}
	}
}
