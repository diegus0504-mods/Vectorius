/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import dev.vectorius.upscale.FfxContext;
import dev.vectorius.upscale.OfficialLibrary;
import dev.vectorius.upscale.VulkanImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkCommandBuffer;

import java.io.IOException;
import java.util.Map;

/** AMD's frame generation, with a neural network or without it, after {@code ffx_framegeneration.h} of version 2.4.0 of the FSR SDK. */
final class FsrGenerator extends VulkanGenerator {
	private static final long CREATE = 0x20001;
	private static final long CONFIGURE = 0x20002;
	private static final long DISPATCH = 0x20003;
	private static final long PREPARE = 0x2000C;
	private static final long CREATE_VERSION = 0x2000E;
	private static final int VERSION = 4 << 22 | 2;

	private static final int VECTORS_OF_THE_SCREEN = 1 << 1;
	private static final int DEPTH_INVERTED = 1 << 3;
	/** It only makes the picture. */
	private static final int NO_SWAPCHAIN = 1 << 3;

	private static FfxContext.Library library;

	private final long wanted;
	private String name = "FSR";

	/** @param network whether it may be the one with a neural network, which not every card can do */
	FsrGenerator(VulkanDevice device, boolean network) throws IOException {
		super(device, false);
		if (library == null) {
			library = new FfxContext.Library(OfficialLibrary.FSR_FRAMES.load());
		}
		Map<String, Long> versions = library.versions(device.vkDevice(), CREATE);
		wanted = network ? 0 : versions.entrySet().stream().filter(version -> version.getKey().startsWith("3."))
			.map(Map.Entry::getValue).findFirst().orElseThrow(() -> new IOException("There is no FSR 3 among " + versions));
	}

	@Override
	public String name() {
		return name;
	}

	@Override
	protected Context create(VkCommandBuffer commands, int width, int height, int format) {
		FfxContext context = new FfxContext(library, device, CREATE, 40, description -> {
			MemoryUtil.memPutInt(description + 16, VECTORS_OF_THE_SCREEN | DEPTH_INVERTED);
			MemoryUtil.memPutInt(description + 20, width);
			MemoryUtil.memPutInt(description + 24, height);
			MemoryUtil.memPutInt(description + 28, width);
			MemoryUtil.memPutInt(description + 32, height);
			MemoryUtil.memPutInt(description + 36, FfxContext.format(format));
		}, CREATE_VERSION, VERSION, wanted);
		name = "FSR " + context.version();
		return new FsrContext(context);
	}

	private static final class FsrContext implements Context {
		private final FfxContext context;
		private long frame;

		FsrContext(FfxContext context) {
			this.context = context;
		}

		@Override
		public void record(VkCommandBuffer commands, VulkanImage color, VulkanImage depth, VulkanImage velocity, VulkanImage output, FrameMotion motion, boolean reset) {
			frame++;
			try (MemoryStack stack = MemoryStack.stackPush()) {
				long configuration = stack.ncalloc(8, 1, 144);
				MemoryUtil.memPutLong(configuration, CONFIGURE);
				MemoryUtil.memPutByte(configuration + 56, (byte) 1);
				MemoryUtil.memPutInt(configuration + 112, NO_SWAPCHAIN);
				putWhole(configuration + 120, color);
				MemoryUtil.memPutLong(configuration + 136, frame);
				context.configure("configuration", configuration);

				long inputs = stack.ncalloc(8, 1, 232);
				MemoryUtil.memPutLong(inputs, PREPARE);
				MemoryUtil.memPutLong(inputs + 16, frame);
				MemoryUtil.memPutInt(inputs + 24, NO_SWAPCHAIN);
				MemoryUtil.memPutAddress(inputs + 32, commands.address());
				MemoryUtil.memPutInt(inputs + 40, color.width());
				MemoryUtil.memPutInt(inputs + 44, color.height());
				MemoryUtil.memPutFloat(inputs + 56, color.width());
				MemoryUtil.memPutFloat(inputs + 60, color.height());
				MemoryUtil.memPutFloat(inputs + 64, motion.milliseconds());
				MemoryUtil.memPutByte(inputs + 68, (byte) (reset ? 1 : 0));
				MemoryUtil.memPutFloat(inputs + 72, FrameMotion.NEAR);
				MemoryUtil.memPutFloat(inputs + 76, motion.far());
				MemoryUtil.memPutFloat(inputs + 84, 1);
				FfxContext.putInput(inputs + 88, depth);
				FfxContext.putInput(inputs + 136, velocity);
				putCamera(inputs, motion);
				context.dispatch("preparation", inputs);

				long picture = stack.ncalloc(8, 1, 312);
				MemoryUtil.memPutLong(picture, DISPATCH);
				MemoryUtil.memPutAddress(picture + 16, commands.address());
				FfxContext.putInput(picture + 24, color);
				FfxContext.putOutput(picture + 72, output);
				MemoryUtil.memPutInt(picture + 264, 1);
				MemoryUtil.memPutByte(picture + 268, (byte) (reset ? 1 : 0));
				MemoryUtil.memPutFloat(picture + 280, 1);
				putWhole(picture + 284, color);
				MemoryUtil.memPutLong(picture + 304, frame);
				context.dispatch("generation", picture);
			}
		}

		private static void putWhole(long address, VulkanImage image) {
			MemoryUtil.memPutInt(address + 8, image.width());
			MemoryUtil.memPutInt(address + 12, image.height());
		}

		/** The pictures of the game are upside down, and so is its camera then. */
		private static void putCamera(long inputs, FrameMotion motion) {
			MemoryUtil.memPutFloat(inputs + 80, motion.verticalFov());
			motion.position().getToAddress(inputs + 184);
			motion.up().negate().getToAddress(inputs + 196);
			motion.right().getToAddress(inputs + 208);
			motion.forward().getToAddress(inputs + 220);
		}

		@Override
		public void close() {
			context.close();
		}
	}
}
