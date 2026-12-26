/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import com.llamalad7.mixinextras.sugar.Local;
import dev.vectorius.motion.ParticleTracks;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.ParticleGroupRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * At the call site and not inside the particle: subclasses, modded ones too, override extract.
 * Not a wrapped call, which would allocate for every particle in every frame.
 */
@Mixin(QuadParticleGroup.class)
abstract class QuadParticleGroupMixin {
	@Inject(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/SingleQuadParticle;extract"))
	private void vectorius$identify(CallbackInfoReturnable<ParticleGroupRenderState> cir, @Local SingleQuadParticle particle) {
		ParticleTracks.Current.set((ParticleTracks.Holder) particle);
	}

	@Inject(method = "extractRenderState", at = @At("RETURN"))
	private void vectorius$end(CallbackInfoReturnable<ParticleGroupRenderState> cir) {
		ParticleTracks.Current.set(null);
	}
}
