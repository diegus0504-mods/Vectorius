/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.vectorius.render.Target;
import org.jspecify.annotations.Nullable;

/** Makes the picture halfway between two frames. */
interface Generator extends AutoCloseable {
	/** For the player to see. */
	String name();

	/**
	 * Once everything of the frame but the interface is drawn. It has to be asked even when there is nothing before it, as
	 * this one is what comes before the next.
	 *
	 * @return null if there is nothing to put between
	 */
	@Nullable Target draw(RenderTarget main, FrameMotion motion);

	@Override
	void close();
}
