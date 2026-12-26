/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import dev.vectorius.upscale.UpscaleSettings.Method;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/** Knows which upscalers this system can do. */
public final class Scalers {
	private static final Logger LOG = LoggerFactory.getLogger("Vectorius");

	public enum Status {
		WORKS,
		/** It would, with the file of {@link #library}. */
		NEEDS_FILE,
		/** What it needs has to be asked for when the game starts. */
		NEEDS_RESTART,
		NOT_HERE
	}

	private Scalers() {
	}

	/** The file it needs from its maker, or null. */
	public static @Nullable OfficialLibrary library(Method method) {
		return switch (method) {
			case AUTO -> UpscalerFeatures.hasFastFsr4() ? OfficialLibrary.FSR : null;
			case FSR, FSR3 -> OfficialLibrary.FSR;
			case XESS -> OfficialLibrary.XESS;
			case DLSS -> OfficialLibrary.DLSS;
			case OFF, BUILT_IN, FSR1 -> null;
		};
	}

	/** Whether the card, its driver and the way the game draws allow using the file. */
	public static boolean canUse(OfficialLibrary library) {
		return OfficialLibrary.WINDOWS && VulkanScaler.gameDevice() != null && switch (library) {
			case FSR, FSR_FRAMES -> true;
			case XESS_FRAMES, XELL -> UpscalerFeatures.hasDirectX();
			case XESS -> UpscalerFeatures.hasXess();
			case DLSS, DLSS_FRAMES -> UpscalerFeatures.couldDlss(library);
		};
	}

	/** Without loading anything, so a library may still turn out not to work. */
	public static Status status(Method method) {
		OfficialLibrary library = library(method);
		if (library == null || method == Method.AUTO) {
			return Status.WORKS;
		}
		if (!canUse(library)) {
			return Status.NOT_HERE;
		}
		if (!library.isReady()) {
			return Status.NEEDS_FILE;
		}
		return library == OfficialLibrary.DLSS && !UpscalerFeatures.hasDlss() ? Status.NEEDS_RESTART : Status.WORKS;
	}

	/** The one asked for, or the best that works instead. */
	static Scaler create(Method method) {
		if (method == Method.FSR1) {
			return new Fsr1Upscaler();
		}
		VulkanDevice device = VulkanScaler.gameDevice();
		if (method != Method.BUILT_IN && device != null) {
			Method best = UpscalerFeatures.hasFastFsr4() ? Method.FSR : Method.BUILT_IN;
			Method wanted = method == Method.AUTO || status(method) != Status.WORKS ? best : method;
			if (wanted != method && method != Method.AUTO) {
				LOG.info("{}: {}", method, status(method));
			}
			try {
				if (status(wanted) == Status.WORKS) {
					return switch (wanted) {
						case FSR3 -> new LinearLight(new FsrUpscaler(device, FfxUpscaler.FSR_3_1_6));
						case XESS -> new LinearLight(new XessUpscaler(device));
						case DLSS -> new DlssUpscaler(device);
						case BUILT_IN -> new BuiltInUpscaler();
						default -> new LinearLight(new FsrUpscaler(device, 0));
					};
				}
			} catch (IOException | LinkageError | RuntimeException e) {
				LOG.warn("{} is not available", wanted, e);
			}
		}
		return new BuiltInUpscaler();
	}
}
