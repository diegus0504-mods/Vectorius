/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.vectorius.compat.Loader;
import dev.vectorius.compat.iris.mixin.IrisRenderingPipelineAccessor;
import net.irisshaders.iris.Iris;
import org.jspecify.annotations.Nullable;

/**
 * Iris draws the hand inside the level, so its depth would be read as scenery. It also keeps the
 * depth from right before the hand and from right after it: where the two differ, there is the hand.
 */
public record IrisDepth(GpuTextureView beforeHand, GpuTextureView afterHand) {
	private static final boolean PRESENT = Loader.isLoaded("iris");

	public static @Nullable IrisDepth current() {
		return PRESENT ? Lookup.find() : null;
	}

	/** Another one every time a pack or one of its options is loaded. Only to tell them apart. */
	public static @Nullable Object pipeline() {
		return PRESENT ? Lookup.pipeline() : null;
	}

	/** Separate class so that Iris is never loaded when it is not installed. */
	private static final class Lookup {
		static @Nullable Object pipeline() {
			return Iris.getPipelineManager().getPipelineNullable();
		}

		static @Nullable IrisDepth find() {
			if (Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipelineAccessor pipeline) {
				var targets = pipeline.vectorius$renderTargets();
				return new IrisDepth(targets.getDepthTextureView(2), targets.getDepthTextureView(1));
			}
			return null;
		}
	}
}
