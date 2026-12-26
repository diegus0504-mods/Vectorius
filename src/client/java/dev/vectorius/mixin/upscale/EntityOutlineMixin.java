/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.upscale;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.vectorius.Vectorius;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class EntityOutlineMixin {
	@Shadow
	@Final
	private RenderTarget entityOutlineTarget;

	@Shadow
	@Final
	private GameRenderer gameRenderer;

	@Shadow
	private boolean currentFrameRendersEntityOutline;

	@Inject(method = "blitEntityOutline", at = @At("HEAD"), cancellable = true)
	private void vectorius$putBack(CallbackInfo ci) {
		if (currentFrameRendersEntityOutline && Vectorius.upscaler().isDrawing()) {
			Vectorius.upscaler().drawOutlines(entityOutlineTarget, gameRenderer.mainRenderTarget());
			ci.cancel();
		}
	}
}
