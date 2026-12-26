/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import dev.vectorius.upscale.OfficialLibrary;
import dev.vectorius.upscale.Scalers;
import dev.vectorius.upscale.Scalers.Status;
import dev.vectorius.upscale.UpscalerFeatures;
import dev.vectorius.upscale.VulkanScaler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.List;

/** Knows who can make pictures between frames on this system. */
public final class Generators {
	private static final Logger LOG = LoggerFactory.getLogger("Vectorius");

	private Generators() {
	}

	/** The files it needs from its maker. */
	public static List<OfficialLibrary> libraries(FrameMethod method) {
		return switch (method) {
			case FSR, FSR3 -> List.of(OfficialLibrary.FSR_FRAMES);
			case XESS -> List.of(OfficialLibrary.XESS_FRAMES, OfficialLibrary.XELL);
			case DLSS -> List.of(OfficialLibrary.DLSS_FRAMES);
			case OFF, BUILT_IN -> List.of();
		};
	}

	/** Without loading anything, so a library may still turn out not to work. */
	public static Status status(FrameMethod method) {
		List<OfficialLibrary> libraries = libraries(method);
		if (!libraries.stream().allMatch(Scalers::canUse)) {
			return Status.NOT_HERE;
		}
		if (!libraries.stream().allMatch(OfficialLibrary::isReady)) {
			return Status.NEEDS_FILE;
		}
		return method == FrameMethod.DLSS && !UpscalerFeatures.hasDlssFrames() ? Status.NEEDS_RESTART : Status.WORKS;
	}

	/** The one asked for, or the one of this mod if that does not work. */
	static Generator create(FrameMethod method) {
		VulkanDevice device = VulkanScaler.gameDevice();
		Status status = status(method);
		if (status != Status.WORKS) {
			LOG.info("Pictures between frames of {}: {}", method, status);
		} else if (device != null) {
			try {
				switch (method) {
					case FSR:
						return new FsrGenerator(device, true);
					case FSR3:
						return new FsrGenerator(device, false);
					case DLSS:
						return new DlssGenerator(device);
					default:
						break;
				}
			} catch (IOException | LinkageError | RuntimeException e) {
				LOG.warn("The pictures between frames of {} are not available", method, e);
			}
		}
		return new Interpolator();
	}
}
