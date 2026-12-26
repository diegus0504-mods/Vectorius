/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.frames;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.vectorius.Vectorius;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The interface does not move with the world, so it is drawn over the picture between two frames as well. */
@Mixin(GuiRenderer.class)
abstract class GuiRendererMixin {
	@WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;draw()V"))
	private void vectorius$drawTwice(GuiRenderer renderer, Operation<Void> original) {
		original.call(renderer);
		RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		Vectorius.frames().onMiddle(main, () -> {
			RenderSystem.getDevice().createCommandEncoder().clearDepthTexture(main.getDepthTexture(), 0);
			original.call(renderer);
		});
	}
}
