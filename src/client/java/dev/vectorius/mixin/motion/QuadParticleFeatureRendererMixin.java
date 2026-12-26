/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.vectorius.Vectorius;
import dev.vectorius.motion.ParticleTracks;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.QuadParticleFeatureRenderer;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(QuadParticleFeatureRenderer.class)
abstract class QuadParticleFeatureRendererMixin {
	@WrapOperation(method = "prepareGroup", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/state/level/QuadParticleRenderState;buildLayer"))
	private void vectorius$track(QuadParticleRenderState particles, SingleQuadParticle.Layer layer, VertexConsumer builder,
		Operation<Void> original, @Local(argsOnly = true) FeatureFrameContext context) {
		int start = Vectorius.motion().beginQuads(context.stagedVertexBuffer());
		original.call(particles, layer, builder);
		Vectorius.motion().endQuads(context.stagedVertexBuffer(), start, ((ParticleTracks) particles).vectorius$tracks(layer));
	}
}
