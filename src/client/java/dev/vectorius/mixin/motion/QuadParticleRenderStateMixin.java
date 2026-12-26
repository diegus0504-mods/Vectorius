/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import dev.vectorius.Vectorius;
import dev.vectorius.motion.ParticleTracks;
import dev.vectorius.motion.Track;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Mixin(QuadParticleRenderState.class)
abstract class QuadParticleRenderStateMixin implements ParticleTracks {
	/** The game leaves out what is fainter than a tenth. Packs use particles nobody sees to spawn others. */
	@Unique
	private static final int FAINTEST = 26;

	@Unique
	private final Map<Object, List<@Nullable Track>> vectorius$tracks = new HashMap<>();

	@Inject(method = "add", at = @At("HEAD"))
	private void vectorius$add(SingleQuadParticle.Layer layer, float x, float y, float z, float xRot, float yRot, float zRot, float wRot,
		float scale, float u0, float u1, float v0, float v1, int color, int lightCoords, CallbackInfo ci) {
		if (Vectorius.motion().isEnabled()) {
			Track track = ParticleTracks.Current.next();
			if (track != null) {
				track.setPicture(u0, v0);
			}
			vectorius$tracks.computeIfAbsent(layer, ignored -> new ArrayList<>()).add(ARGB.alpha(color) < FAINTEST ? null : track);
		}
	}

	@Inject(method = "clear", at = @At("HEAD"))
	private void vectorius$clear(CallbackInfo ci) {
		vectorius$tracks.values().forEach(List::clear);
	}

	@Override
	public List<@Nullable Track> vectorius$tracks(Object layer) {
		return vectorius$tracks.getOrDefault(layer, List.of());
	}
}
