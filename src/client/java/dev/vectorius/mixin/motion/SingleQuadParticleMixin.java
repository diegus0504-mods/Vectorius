/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import dev.vectorius.motion.ParticleTracks;
import dev.vectorius.motion.Track;
import net.minecraft.client.particle.SingleQuadParticle;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(SingleQuadParticle.class)
abstract class SingleQuadParticleMixin implements ParticleTracks.Holder {
	@Unique
	private @Nullable Track vectorius$track;

	@Override
	public @Nullable Track vectorius$track() {
		return vectorius$track;
	}

	@Override
	public void vectorius$setTrack(Track track) {
		vectorius$track = track;
	}
}
