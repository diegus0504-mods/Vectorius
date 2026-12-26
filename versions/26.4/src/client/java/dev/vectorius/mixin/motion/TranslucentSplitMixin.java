/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.vectorius.Vectorius;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.RenderPassLayouts;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;
import java.util.OptionalDouble;

/** The game draws solid and translucent things in one pass. It is split so the depth in between can be copied. */
@Mixin(LevelRenderer.class)
abstract class TranslucentSplitMixin {
	@Shadow
	@Final
	private LevelTargetBundle targets;

	@Unique
	private @Nullable RenderPass vectorius$translucentPass;

	@ModifyArg(method = "lambda$addMainPass$0", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/LevelRenderer;executeClassicTransparency"))
	private RenderPass vectorius$split(RenderPass solid) {
		if (!Vectorius.renderer().wantsOpaque()) {
			return solid;
		}
		solid.close();
		var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		Vectorius.renderer().captureOpaque(main);
		RenderPass translucent = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Translucent",
			RenderPassLayouts.COLOR_DEPTH, main.getColorTextureView(), Optional.empty(), main.getDepthTextureView(), OptionalDouble.empty());
		RenderSystem.bindDefaultUniforms(translucent);
		translucent.setUniform("WaterMaskSampler", targets.waterMask.get().getColorTextureView(),
			RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
		vectorius$translucentPass = translucent;
		return translucent;
	}

	@Inject(method = "lambda$addMainPass$0", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
		target = "Lnet/minecraft/client/renderer/LevelRenderer;executeClassicTransparency"))
	private void vectorius$end(CallbackInfo ci) {
		if (vectorius$translucentPass != null) {
			vectorius$translucentPass.close();
			vectorius$translucentPass = null;
		}
	}
}
