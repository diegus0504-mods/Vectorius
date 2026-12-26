/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuSampler;
import dev.vectorius.Vectorius;
import dev.vectorius.compat.iris.IrisShadows;
import org.jspecify.annotations.Nullable;

/**
 * With fewer pixels the game picks smaller mip levels of its textures, and what is not drawn no upscaler can
 * bring back. So while the small level is drawn, every sampler that uses mip levels has a twin that picks the
 * ones the size of the screen deserves. Samplers cannot be changed once created.
 */
public final class MipBias {
	/** Of the sampler being created right now. */
	private static float creating;

	/** What the backends of the game add to their samplers. */
	public interface Biased {
		/** The one of this sampler, never the one of its twin. */
		long vectorius$handle();
	}

	private @Nullable GpuSampler twin;
	private float bias;

	public static float creating() {
		return creating;
	}

	/** What to use instead of this sampler, or null for itself. */
	public @Nullable Biased twinOf(GpuSampler sampler) {
		if (sampler.getMaxLod().isPresent()) {
			return null;
		}
		float wanted = Vectorius.upscaler().mipBias();
		if (wanted == 0 || IrisShadows.isRendering()) {
			return null;
		}
		if (twin == null || bias != wanted) {
			close();
			creating = wanted;
			try {
				twin = RenderSystem.getDevice().createSampler(sampler.getAddressModeU(), sampler.getAddressModeV(),
					sampler.getMinFilter(), sampler.getMagFilter(), sampler.getMaxAnisotropy(), sampler.getMaxLod());
			} finally {
				creating = 0;
			}
			bias = wanted;
		}
		return (Biased) twin;
	}

	public void close() {
		if (twin != null) {
			twin.close();
			twin = null;
		}
	}
}
