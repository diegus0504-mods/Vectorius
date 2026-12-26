/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import dev.vectorius.render.Target;
import org.joml.Vector4f;
import org.lwjgl.vulkan.VkCommandBuffer;

import java.io.IOException;

/** FSR 4 or 3.1: both live in the same library of AMD. */
final class FsrUpscaler extends VulkanScaler {
	private static FfxContext.Library library;

	/**
	 * FSR 4 mixes frames by their logarithm, which makes thin things in front of something bright too dark. The less
	 * light it is told there is, the closer that is to mixing light. What it works out by itself, even with a
	 * pre-exposure, depends on the size of the picture. Three times this flickers a bit less, but is darker and softer.
	 */
	private static final float EXPOSURE = 0.01F;

	private final Target exposure = new Target("Vectorius exposure");
	private final long wanted;
	private String version = "FSR";

	/** @param wanted see {@link FfxUpscaler} */
	FsrUpscaler(VulkanDevice device, long wanted) throws IOException {
		super(device, false);
		if (library == null) {
			library = new FfxContext.Library(OfficialLibrary.FSR.load());
		}
		this.wanted = wanted;
		exposure.ensure(GpuFormat.R32_FLOAT, 1, 1);
		RenderSystem.getDevice().createCommandEncoder().clearColorTexture(exposure.texture(), new Vector4f(EXPOSURE));
	}

	@Override
	public String name() {
		return version;
	}

	@Override
	protected Context create(VkCommandBuffer commands, int renderWidth, int renderHeight, int width, int height) {
		FfxUpscaler context = new FfxUpscaler(library, device, renderWidth, renderHeight, width, height, wanted);
		version = "FSR " + context.version();
		return new Context() {
			@Override
			public void record(VkCommandBuffer commands, Frame frame, VulkanImage[] inputs, VulkanImage output, boolean fresh) {
				context.dispatch(commands, new FfxUpscaler.Frame(inputs[0], inputs[1], inputs[2], inputs[3], VulkanImage.of(exposure.view()), output,
					frame.jitter().x(), frame.jitter().y(), frame.milliseconds(), fresh || frame.reset(), frame.near(), frame.far(), frame.verticalFov()));
			}

			@Override
			public void close() {
				context.close();
			}
		};
	}

	@Override
	public void close() {
		super.close();
		exposure.close();
	}
}
