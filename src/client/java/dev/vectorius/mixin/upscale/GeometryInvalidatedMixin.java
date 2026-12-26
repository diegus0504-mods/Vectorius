/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.upscale;

import dev.vectorius.Vectorius;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Settings, resource packs, dimensions: whatever has the game build everything again. */
@Mixin(LevelRenderer.class)
abstract class GeometryInvalidatedMixin {
	@Inject(method = "invalidateCompiledGeometry", at = @At("HEAD"))
	private void vectorius$startOver(CallbackInfo ci) {
		Vectorius.upscaler().startOver();
	}
}
