/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.vectorius.test.FramePath;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class FramePathMixin {
	@Shadow
	@Final
	private RenderTarget mainRenderTarget;

	@Inject(method = "update", at = @At("HEAD"))
	private void vectorius$move(DeltaTracker delta, CallbackInfo ci) {
		FramePath.beforeCamera();
	}

	@Inject(method = "renderLevel", at = @At("RETURN"))
	private void vectorius$picture(CallbackInfo ci) {
		if (!FramePath.wholeFrame) {
			FramePath.afterLevel(mainRenderTarget);
		}
	}

	@Inject(method = "render", at = @At("RETURN"))
	private void vectorius$wholePicture(CallbackInfo ci) {
		if (FramePath.wholeFrame) {
			FramePath.afterLevel(mainRenderTarget);
		}
	}
}
