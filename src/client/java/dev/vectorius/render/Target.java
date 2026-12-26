/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;

/** A texture that follows the size of whatever it is asked to match. */
public final class Target implements AutoCloseable {
	private static final int USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC
		| GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT;

	private final String label;
	private GpuTexture texture;
	private GpuTextureView view;

	public Target(String label) {
		this.label = label;
	}

	/** Returns true when the texture was recreated and its contents are gone. */
	public boolean ensure(GpuFormat format, int width, int height) {
		if (texture != null && texture.getFormat() == format && texture.getWidth(0) == width && texture.getHeight(0) == height) {
			return false;
		}
		close();
		texture = RenderSystem.getDevice().createTexture(label, USAGE, format, width, height, 1, 1);
		view = RenderSystem.getDevice().createTextureView(texture);
		return true;
	}

	public GpuTexture texture() {
		return texture;
	}

	public GpuTextureView view() {
		return view;
	}

	@Override
	public void close() {
		if (texture != null) {
			view.close();
			texture.close();
			view = null;
			texture = null;
		}
	}
}
