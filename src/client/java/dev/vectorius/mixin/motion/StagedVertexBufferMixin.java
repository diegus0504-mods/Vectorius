/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.vectorius.Vectorius;
import dev.vectorius.motion.StagedBufferAccess;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(StagedVertexBuffer.class)
abstract class StagedVertexBufferMixin implements StagedBufferAccess {
	@Shadow
	private StagedVertexBuffer.Draw lastBuildingDraw;

	@Shadow
	private BufferBuilder lastVertexBuilder;

	@Inject(method = "getVertexBuilder", at = @At("HEAD"))
	private void vectorius$onVertexBuilder(StagedVertexBuffer.Draw draw, CallbackInfoReturnable<VertexConsumer> cir) {
		Vectorius.activeMotion().onVertexBuilder((StagedVertexBuffer) (Object) this, draw);
	}

	@Inject(method = "upload", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/StagedVertexBuffer;uploadDrawsToBuffers"))
	private void vectorius$capture(CallbackInfo ci) {
		Vectorius.activeMotion().capture();
	}

	@Override
	public int vectorius$pendingVertices(StagedVertexBuffer.Draw draw) {
		return draw == lastBuildingDraw && lastVertexBuilder != null ? ((BufferBuilderAccessor) lastVertexBuilder).vectorius$vertices() : 0;
	}
}
