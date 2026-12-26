/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test.mixin;

import dev.vectorius.test.SpriteAnimation;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SingleQuadParticle.class)
abstract class SingleQuadParticleMixin {
	@Shadow
	protected TextureAtlasSprite sprite;

	/** Keeps the picture each particle was born with; moving, turning and growing stay as they are. */
	@Inject(method = "setSprite", at = @At("HEAD"), cancellable = true)
	private void vectorius$freeze(TextureAtlasSprite next, CallbackInfo ci) {
		if (SpriteAnimation.frozen && sprite != null && ((ParticleAccessor) this).vectorius$age() > 0) {
			ci.cancel();
		}
	}
}
