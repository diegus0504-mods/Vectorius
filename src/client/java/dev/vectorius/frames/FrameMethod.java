/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import java.util.Locale;

/** Who makes the pictures between the frames of the game. */
public enum FrameMethod {
	OFF, BUILT_IN, FSR, FSR3, XESS, DLSS;

	/** Also knows what earlier versions of this mod wrote, when there was only one. */
	public static FrameMethod read(String value) {
		String name = value.trim().toUpperCase(Locale.ROOT);
		return switch (name) {
			case "TRUE" -> BUILT_IN;
			case "FALSE" -> OFF;
			default -> valueOf(name);
		};
	}
}
