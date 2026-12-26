/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.latency;

import dev.vectorius.Vectorius;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	@Inject(method = "run", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;pollEvents(Lcom/mojang/blaze3d/platform/SDLEventHandler;)V"))
	private void vectorius$beforeInput(CallbackInfo ci) {
		Vectorius.latency().beforeInput();
	}

	@Inject(method = "renderFrame", at = @At("HEAD"))
	private void vectorius$beforeRendering(CallbackInfo ci) {
		Vectorius.latency().beforeRendering();
	}

	@Inject(method = "renderFrame", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;submit()V"))
	private void vectorius$beforeSubmit(CallbackInfo ci) {
		Vectorius.latency().beforeSubmit();
	}

	@Inject(method = "renderFrame", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;submit()V", shift = At.Shift.AFTER))
	private void vectorius$afterSubmit(CallbackInfo ci) {
		Vectorius.latency().afterSubmit();
	}

	@Inject(method = "renderFrame", at = @At("RETURN"))
	private void vectorius$afterRendering(CallbackInfo ci) {
		Vectorius.latency().endFrame();
	}
}
