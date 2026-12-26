/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import dev.vectorius.Vectorius;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WeatherEffectRenderer.class)
abstract class WeatherEffectRendererMixin {
	@Shadow
	private @Nullable GpuBuffer vertexBuffer;

	@Inject(method = "renderWeather", at = @At("HEAD"))
	private void vectorius$drawn(RenderPass pass, AbstractTexture texture, int startColumn, int columnCount, CallbackInfo ci) {
		Vectorius.renderer().weather().onDraw(vertexBuffer, texture.getTextureView(), texture.getSampler(), startColumn, columnCount);
	}
}
