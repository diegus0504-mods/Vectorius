/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.asyncparticles.mixin;

import dev.vectorius.Vectorius;
import net.minecraft.client.particle.SingleQuadParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * AsyncParticles can compute its particles on the graphics card, where nobody knows their vertices. It draws those
 * this refuses the way the game does, and still moves them on other threads.
 */
@Pseudo
@Mixin(targets = "fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior", remap = false)
abstract class GpuParticleBehaviorMixin {
	@Inject(method = "canRenderFast(Lnet/minecraft/client/particle/SingleQuadParticle;)Z", at = @At("HEAD"), cancellable = true)
	private void vectorius$keepVertices(SingleQuadParticle particle, CallbackInfoReturnable<Boolean> cir) {
		if (Vectorius.motion().isEnabled()) {
			cir.setReturnValue(false);
		}
	}
}
