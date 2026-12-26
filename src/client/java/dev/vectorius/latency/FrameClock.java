/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.latency;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanQueue;
import dev.vectorius.mixin.upscale.FrontendGpuDeviceAccessor;
import dev.vectorius.upscale.VulkanScaler;
import org.jspecify.annotations.Nullable;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.EXTCalibratedTimestamps;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCalibratedTimestampInfoEXT;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkCommandBufferAllocateInfo;
import org.lwjgl.vulkan.VkCommandBufferBeginInfo;
import org.lwjgl.vulkan.VkCommandPoolCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkQueryPoolCreateInfo;
import org.lwjgl.vulkan.VkSubmitInfo;

import java.nio.LongBuffer;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.OptionalLong;

/** When each frame began, was given to the card and was done, all in the time of {@link System#nanoTime}. */
final class FrameClock {
	/** More than the game ever has waiting. */
	private static final int SLOTS = 8;
	/** The clocks of the card and of the processor drift apart, some hundredths of a millisecond in this time. */
	private static final long COMPARE_CLOCKS = 1_000_000_000L;
	/** Minimum interval between direct GPU timestamp bias checks if the calibrated clock drifts out of causal bounds. */
	private static final long RECALIBRATE_COOLDOWN = 5_000_000_000L;
	private static final long CAUSAL_MARGIN = 200_000L;

	private record Frame(long id, int slot, long begin, long submitted) {
	}

	private final ArrayDeque<Frame> waiting = new ArrayDeque<>();
	private final long[] lastValues = new long[SLOTS];
	private @Nullable GpuQueryPool queries;
	private int next;
	private long offset;
	private long compared;
	private long calibrationBias;
	private boolean biasMeasured;
	private long lastRecalibrated;

	/** Can be used again. */
	void close() {
		waiting.clear();
		biasMeasured = false;
		compared = 0;
		if (queries != null) {
			queries.close();
			queries = null;
		}
	}

	FrameClock() {
		Arrays.fill(lastValues, Long.MIN_VALUE);
	}

	/** Right before the work of a frame is given to the card, as the last thing in it. */
	void submit(long frame, long begin) {
		if (waiting.size() == SLOTS) {
			return;
		}
		if (queries == null) {
			queries = RenderSystem.getDevice().createTimestampQueryPool(SLOTS);
		}
		RenderSystem.getDevice().createCommandEncoder().writeTimestamp(queries, next);
		waiting.add(new Frame(frame, next, begin, System.nanoTime()));
		next = (next + 1) % SLOTS;
	}

	/** Tells about all that the card has finished since the last time. */
	void collect(LowLatency.Listener listener) {
		while (!waiting.isEmpty()) {
			Frame frame = waiting.getFirst();
			OptionalLong value = queries.getValue(frame.slot);
			// Until the card gets to it, what is there may be the value of an old frame.
			if (value.isEmpty() || value.getAsLong() == lastValues[frame.slot]) {
				return;
			}
			waiting.removeFirst();
			lastValues[frame.slot] = value.getAsLong();
			long now = System.nanoTime();
			if (compared == 0 || now - compared > COMPARE_CLOCKS) {
				compared = now;
				offset = compareClocks();
			}
			long done = nanoseconds(value.getAsLong()) + offset;
			if ((done > now + CAUSAL_MARGIN || done < frame.submitted - CAUSAL_MARGIN) && now - lastRecalibrated > RECALIBRATE_COOLDOWN) {
				lastRecalibrated = now;
				biasMeasured = false;
				compared = now;
				offset = compareClocks();
				done = nanoseconds(value.getAsLong()) + offset;
			}
			listener.done(frame.id, frame.begin, frame.submitted, done);
		}
	}

	private static long nanoseconds(long value) {
		return (long) (value * (double) RenderSystem.getDevice().getDeviceInfo().timestampPeriod());
	}

	/** What to add to the time of the card. The game has this too, but asks for a clock that Windows does not have. */
	private long compareClocks() {
		var vulkan = VulkanScaler.gameDevice();
		if (vulkan == null || !vulkan.vkDevice().getCapabilities().VK_EXT_calibrated_timestamps) {
			return ((FrontendGpuDeviceAccessor) RenderSystem.getDevice()).vectorius$backend().getTimestampCalibrationOffset();
		}
		long calibrated = compareClocks(vulkan.vkDevice());
		if (!biasMeasured) {
			// On some drivers (observed on Windows AMD after uptime), vkGetCalibratedTimestampsEXT can carry a
			// multi-millisecond static offset relative to vkCmdWriteTimestamp2KHR. Measure that bias directly once.
			long direct = compareDirect(vulkan);
			if (direct != Long.MIN_VALUE) {
				calibrationBias = direct - compareClocks(vulkan.vkDevice());
				calibrated = direct;
				biasMeasured = true;
			}
		} else {
			calibrated += calibrationBias;
		}
		return calibrated;
	}

	private static long compareDirect(VulkanDevice vulkan) {
		VkDevice device = vulkan.vkDevice();
		VulkanQueue queue = vulkan.graphicsQueue();
		long queryPool = VK10.VK_NULL_HANDLE;
		long commandPool = VK10.VK_NULL_HANDLE;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			LongBuffer handle = stack.mallocLong(1);
			if (VK10.vkCreateQueryPool(device, VkQueryPoolCreateInfo.calloc(stack).sType$Default()
				.queryType(VK10.VK_QUERY_TYPE_TIMESTAMP).queryCount(1), null, handle) != VK10.VK_SUCCESS) {
				return Long.MIN_VALUE;
			}
			queryPool = handle.get(0);
			if (VK10.vkCreateCommandPool(device, VkCommandPoolCreateInfo.calloc(stack).sType$Default()
				.queueFamilyIndex(queue.queueFamilyIndex()), null, handle) != VK10.VK_SUCCESS) {
				return Long.MIN_VALUE;
			}
			commandPool = handle.get(0);
			PointerBuffer cmdBufs = stack.mallocPointer(1);
			if (VK10.vkAllocateCommandBuffers(device, VkCommandBufferAllocateInfo.calloc(stack).sType$Default()
				.commandPool(commandPool).level(VK10.VK_COMMAND_BUFFER_LEVEL_PRIMARY).commandBufferCount(1), cmdBufs) != VK10.VK_SUCCESS) {
				return Long.MIN_VALUE;
			}
			VkCommandBuffer cmd = new VkCommandBuffer(cmdBufs.get(0), device);
			if (VK10.vkBeginCommandBuffer(cmd, VkCommandBufferBeginInfo.calloc(stack).sType$Default()
				.flags(VK10.VK_COMMAND_BUFFER_USAGE_SIMULTANEOUS_USE_BIT)) != VK10.VK_SUCCESS) {
				return Long.MIN_VALUE;
			}
			VK10.vkCmdWriteTimestamp(cmd, VK10.VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, queryPool, 0);
			if (VK10.vkEndCommandBuffer(cmd) != VK10.VK_SUCCESS) {
				return Long.MIN_VALUE;
			}
			VkSubmitInfo submit = VkSubmitInfo.calloc(stack).sType$Default().pCommandBuffers(cmdBufs);
			LongBuffer value = stack.mallocLong(1);
			// Warm-up submit drains any pending work on the graphics queue.
			VK12.vkResetQueryPool(device, queryPool, 0, 1);
			if (VK10.vkQueueSubmit(queue.vkQueue(), submit, VK10.VK_NULL_HANDLE) != VK10.VK_SUCCESS
				|| VK10.vkGetQueryPoolResults(device, queryPool, 0, 1, value, 0, VK10.VK_QUERY_RESULT_64_BIT | VK10.VK_QUERY_RESULT_WAIT_BIT) != VK10.VK_SUCCESS) {
				return Long.MIN_VALUE;
			}
			long best = Long.MAX_VALUE;
			long result = Long.MIN_VALUE;
			for (int i = 0; i < 5; i++) {
				VK12.vkResetQueryPool(device, queryPool, 0, 1);
				long before = System.nanoTime();
				int err = VK10.vkQueueSubmit(queue.vkQueue(), submit, VK10.VK_NULL_HANDLE);
				if (err == VK10.VK_SUCCESS) {
					err = VK10.vkGetQueryPoolResults(device, queryPool, 0, 1, value, 0, VK10.VK_QUERY_RESULT_64_BIT | VK10.VK_QUERY_RESULT_WAIT_BIT);
				}
				long after = System.nanoTime();
				long took = after - before;
				if (err == VK10.VK_SUCCESS && took < best) {
					best = took;
					result = before + took / 2 - nanoseconds(value.get(0));
				}
			}
			return result;
		} finally {
			queue.waitIdle();
			if (commandPool != VK10.VK_NULL_HANDLE) {
				VK10.vkDestroyCommandPool(device, commandPool, null);
			}
			if (queryPool != VK10.VK_NULL_HANDLE) {
				VK10.vkDestroyQueryPool(device, queryPool, null);
			}
		}
	}

	private static long compareClocks(VkDevice device) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkCalibratedTimestampInfoEXT.Buffer clock = VkCalibratedTimestampInfoEXT.calloc(1, stack);
			clock.get(0).sType$Default().timeDomain(EXTCalibratedTimestamps.VK_TIME_DOMAIN_DEVICE_EXT);
			LongBuffer value = stack.mallocLong(1);
			LongBuffer deviation = stack.mallocLong(1);
			long best = Long.MAX_VALUE;
			long result = 0;
			// The answer is from some moment during the call: the shorter the call, the better it is known.
			for (int i = 0; i < 3; i++) {
				long before = System.nanoTime();
				int error = EXTCalibratedTimestamps.vkGetCalibratedTimestampsEXT(device, clock, value, deviation);
				long took = System.nanoTime() - before;
				if (error == VK10.VK_SUCCESS && took < best) {
					best = took;
					result = before + took / 2 - nanoseconds(value.get(0));
				}
			}
			return result;
		}
	}
}
