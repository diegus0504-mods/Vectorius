/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.latency;

import dev.vectorius.frames.FrameGeneration;
import net.minecraft.client.Minecraft;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.NVLowLatency2;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkLatencySleepInfoNV;
import org.lwjgl.vulkan.VkLatencySleepModeInfoNV;
import org.lwjgl.vulkan.VkSemaphoreCreateInfo;
import org.lwjgl.vulkan.VkSemaphoreTypeCreateInfo;
import org.lwjgl.vulkan.VkSemaphoreWaitInfo;
import org.lwjgl.vulkan.VkSetLatencyMarkerInfoNV;
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR;
import org.lwjgl.vulkan.VkSwapchainLatencyCreateInfoNV;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.LongBuffer;

/** Reflex of NVIDIA, which is part of its driver: {@code VK_NV_low_latency2}. Nobody has tried it on a card of NVIDIA yet. */
final class Reflex implements VendorPacer {
	private static final Logger LOG = LoggerFactory.getLogger("Vectorius");
	private static final long LONGEST_WAIT = 200_000_000;

	private final VkDevice device;
	private final long semaphore;
	private long value;
	/** 0 until the game makes one that allows this. */
	private long swapchain;
	private boolean broken;

	Reflex(VkDevice device) {
		this.device = device;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkSemaphoreTypeCreateInfo type = VkSemaphoreTypeCreateInfo.calloc(stack).sType$Default().semaphoreType(VK12.VK_SEMAPHORE_TYPE_TIMELINE);
			LongBuffer handle = stack.mallocLong(1);
			check(VK10.vkCreateSemaphore(device, VkSemaphoreCreateInfo.calloc(stack).sType$Default().pNext(type), null, handle), "vkCreateSemaphore");
			semaphore = broken ? 0 : handle.get(0);
		}
		// The one there is does not allow it.
		Minecraft.getInstance().invalidateSurfaceConfiguration();
	}

	static boolean isSupported(VkDevice device) {
		return device.getCapabilities().VK_NV_low_latency2;
	}

	private void check(int result, String what) {
		if (result != VK10.VK_SUCCESS && !broken) {
			broken = true;
			LOG.warn("Reflex stops: {} says {}", what, result);
		}
	}

	private boolean isRunning() {
		return swapchain != 0 && !broken;
	}

	/** @param stack has to last until the swapchain is made */
	static void allow(VkSwapchainCreateInfoKHR info, MemoryStack stack) {
		info.pNext(VkSwapchainLatencyCreateInfoNV.calloc(stack).sType$Default().pNext(info.pNext()).latencyModeEnable(true));
	}

	void created(long swapchain) {
		this.swapchain = swapchain;
		if (isRunning()) {
			setMode(true);
		}
	}

	void destroyed() {
		swapchain = 0;
	}

	private void setMode(boolean on) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			check(NVLowLatency2.vkSetLatencySleepModeNV(device, swapchain, VkLatencySleepModeInfoNV.calloc(stack).sType$Default().lowLatencyMode(on)),
				"vkSetLatencySleepModeNV");
		}
	}

	private void mark(long frame, int marker) {
		if (!isRunning()) {
			return;
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			NVLowLatency2.vkSetLatencyMarkerNV(device, swapchain, VkSetLatencyMarkerInfoNV.calloc(stack).sType$Default().presentID(frame).marker(marker));
		}
	}

	@Override
	public void beforeInput(long frame) {
		if (!isRunning()) {
			return;
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			value++;
			check(NVLowLatency2.vkLatencySleepNV(device, swapchain, VkLatencySleepInfoNV.calloc(stack).sType$Default().signalSemaphore(semaphore).value(value)),
				"vkLatencySleepNV");
			if (broken) {
				return;
			}
			check(VK12.vkWaitSemaphores(device, VkSemaphoreWaitInfo.calloc(stack).sType$Default().semaphoreCount(1)
				.pSemaphores(stack.longs(semaphore)).pValues(stack.longs(value)), LONGEST_WAIT), "vkWaitSemaphores");
		}
		mark(frame, NVLowLatency2.VK_LATENCY_MARKER_SIMULATION_START_NV);
		mark(frame, NVLowLatency2.VK_LATENCY_MARKER_INPUT_SAMPLE_NV);
	}

	@Override
	public void beforeRendering(long frame) {
		mark(frame, NVLowLatency2.VK_LATENCY_MARKER_SIMULATION_END_NV);
		mark(frame, NVLowLatency2.VK_LATENCY_MARKER_RENDERSUBMIT_START_NV);
	}

	@Override
	public void submitted(long frame) {
		mark(frame, NVLowLatency2.VK_LATENCY_MARKER_RENDERSUBMIT_END_NV);
	}

	@Override
	public void beforePresent(long frame) {
		mark(frame, NVLowLatency2.VK_LATENCY_MARKER_PRESENT_START_NV);
	}

	@Override
	public void afterPresent(long frame) {
		mark(frame, NVLowLatency2.VK_LATENCY_MARKER_PRESENT_END_NV);
	}

	@Override
	public void stop() {
		if (swapchain != 0) {
			setMode(false);
		}
		FrameGeneration.waitForCard(device);
		VK10.vkDestroySemaphore(device, semaphore, null);
		Minecraft.getInstance().invalidateSurfaceConfiguration();
	}
}
