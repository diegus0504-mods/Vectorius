/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.latency;

import dev.vectorius.frames.FrameGeneration;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.AMDAntiLag;
import org.lwjgl.vulkan.VkAntiLagDataAMD;
import org.lwjgl.vulkan.VkAntiLagPresentationInfoAMD;
import org.lwjgl.vulkan.VkDevice;

/** Anti-Lag 2 of AMD, which is part of its driver: {@code VK_AMD_anti_lag}. */
final class AntiLag implements VendorPacer {
	private final VkDevice device;
	/** Through DirectX there is nothing to say before presenting, and then the frames may not be numbered. */
	private boolean numbered;

	AntiLag(VkDevice device) {
		this.device = device;
	}

	static boolean isSupported(VkDevice device) {
		return device.getCapabilities().VK_AMD_anti_lag;
	}

	private void update(int mode, int stage, long frame) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkAntiLagDataAMD data = VkAntiLagDataAMD.calloc(stack).sType$Default().mode(mode);
			if (numbered && mode == AMDAntiLag.VK_ANTI_LAG_MODE_ON_AMD) {
				data.pPresentationInfo(VkAntiLagPresentationInfoAMD.calloc(stack).sType$Default().stage(stage).frameIndex(frame));
			}
			AMDAntiLag.vkAntiLagUpdateAMD(device, data);
		}
	}

	@Override
	public void beforeInput(long frame) {
		update(AMDAntiLag.VK_ANTI_LAG_MODE_ON_AMD, AMDAntiLag.VK_ANTI_LAG_STAGE_INPUT_AMD, frame);
	}

	@Override
	public void beforePresent(long frame) {
		if (numbered) {
			update(AMDAntiLag.VK_ANTI_LAG_MODE_ON_AMD, AMDAntiLag.VK_ANTI_LAG_STAGE_PRESENT_AMD, frame);
		}
		numbered = true;
	}

	/** Not in the middle of something: the card stopped answering once, right after this. */
	@Override
	public void stop() {
		FrameGeneration.waitForCard(device);
		update(AMDAntiLag.VK_ANTI_LAG_MODE_DRIVER_CONTROL_AMD, 0, 0);
	}
}
