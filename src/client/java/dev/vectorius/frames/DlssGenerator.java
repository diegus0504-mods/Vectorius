/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import dev.vectorius.upscale.Dlss;
import dev.vectorius.upscale.OfficialLibrary;
import dev.vectorius.upscale.VulkanImage;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkCommandBuffer;

import java.io.IOException;

/** NVIDIA's DLSS Frame Generation, one picture between every two frames. Only their cards from the RTX 40 on can do it. */
final class DlssGenerator extends VulkanGenerator {
	private static Functions functions;

	private record Functions(long create, long record, long release) {
	}

	DlssGenerator(VulkanDevice device) throws IOException {
		super(device, true);
		Dlss.start(device, OfficialLibrary.DLSS_FRAMES);
		if (functions == null) {
			functions = new Functions(Dlss.function("frames_create"), Dlss.function("frames_record"), Dlss.function("frames_release"));
		}
	}

	@Override
	public String name() {
		return "DLSS";
	}

	@Override
	protected Context create(VkCommandBuffer commands, int width, int height, int format) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long made = stack.ncalloc(8, 1, 8);
			long size = MemoryUtil.memAddress(stack.ints(width, height, format));
			Dlss.check("start making pictures", JNI.invokePPPI(commands.address(), size, made, functions.create));
			return new DlssContext(MemoryUtil.memGetAddress(made));
		}
	}

	private record DlssContext(long feature) implements Context {
		@Override
		public void record(VkCommandBuffer commands, VulkanImage color, VulkanImage depth, VulkanImage velocity, VulkanImage output, FrameMotion motion, boolean reset) {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				long parameters = stack.ncalloc(8, 1, 464);
				Dlss.put(parameters, color);
				Dlss.put(parameters + Dlss.IMAGE_SIZE, depth);
				Dlss.put(parameters + 2 * Dlss.IMAGE_SIZE, velocity);
				Dlss.put(parameters + 3 * Dlss.IMAGE_SIZE, output);
				// Ours are fractions of the screen, it wants pixels.
				MemoryUtil.memPutFloat(parameters + 128, velocity.width());
				MemoryUtil.memPutFloat(parameters + 132, velocity.height());
				// It multiplies rows by matrices kept row after row, which in memory is the same as ours.
				Matrix4f projection = upsideDown(motion.projection());
				projection.getToAddress(parameters + 136);
				projection.invert().getToAddress(parameters + 200);
				upsideDown(motion.toPrevious()).getToAddress(parameters + 264);
				upsideDown(motion.toCurrent()).getToAddress(parameters + 328);
				motion.position().getToAddress(parameters + 392);
				motion.up().negate().getToAddress(parameters + 404);
				motion.right().getToAddress(parameters + 416);
				motion.forward().getToAddress(parameters + 428);
				MemoryUtil.memPutFloat(parameters + 440, FrameMotion.NEAR);
				MemoryUtil.memPutFloat(parameters + 444, motion.far());
				MemoryUtil.memPutFloat(parameters + 448, motion.verticalFov());
				MemoryUtil.memPutFloat(parameters + 452, (float) color.width() / color.height());
				MemoryUtil.memPutInt(parameters + 456, reset ? 1 : 0);
				Dlss.check("make a picture", JNI.invokePPPI(commands.address(), feature, parameters, functions.record));
			}
		}

		/** The pictures of the game are upside down, and so is what the camera sees and where it ends up on the screen. */
		private static Matrix4f upsideDown(Matrix4fc matrix) {
			return new Matrix4f().scaling(1, -1, 1).mul(matrix).scale(1, -1, 1);
		}

		@Override
		public void close() {
			JNI.invokePI(feature, functions.release);
		}
	}
}
