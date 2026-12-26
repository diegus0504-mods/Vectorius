/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import org.jspecify.annotations.Nullable;

/** Shows the frames of the game and the pictures between them, in place of the game. */
interface Display {
	/** The window has changed, and needs a new one of these. */
	boolean isOutdated();

	@Nullable Throwable failure();

	/** So that the game does not read the mouse for a frame that would then wait in line. */
	void waitForTurn();

	/** The last thing the game draws in a frame. */
	void record(VulkanCommandEncoder encoder, @Nullable GpuTextureView middle, GpuTextureView real);

	/** Once what {@link #record} left is on its way to the card. */
	void hand();

	/**
	 * What was still waiting is never shown.
	 *
	 * @return whether the swapchain the game made can still be used, and not only be destroyed
	 */
	boolean stop();

	/** Pictures shown up to now. */
	long shown();

	/** The usual time from when the card is done with a frame until it is shown, in milliseconds. */
	double delay();
}
