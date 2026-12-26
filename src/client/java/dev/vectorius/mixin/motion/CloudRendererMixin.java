/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import com.mojang.renderpearl.api.commands.RenderPass;
import dev.vectorius.Vectorius;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CloudRenderer.class)
abstract class CloudRendererMixin {
	@Shadow
	private int quadCount;

	@Shadow
	@Final
	private MappableRingBuffer ubo;

	@Shadow
	private @Nullable MappableRingBuffer utb;

	@Inject(method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V", at = @At("HEAD"))
	private void vectorius$prepare(int color, CloudStatus status, float bottomY, int range, Vec3 camera, long gameTime, float partialTicks, CallbackInfo ci) {
		Vectorius.renderer().clouds().onPrepare(bottomY, camera, gameTime, partialTicks);
	}

	@Inject(method = "render(Lnet/minecraft/client/CloudStatus;Lcom/mojang/renderpearl/api/commands/RenderPass;)V", at = @At("RETURN"))
	private void vectorius$drawn(CloudStatus status, RenderPass pass, CallbackInfo ci) {
		if (quadCount != 0 && utb != null) {
			Vectorius.renderer().clouds().onDraw(ubo.currentBuffer(), utb.currentBuffer(), quadCount);
		}
	}
}
