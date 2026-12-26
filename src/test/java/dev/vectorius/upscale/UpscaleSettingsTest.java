/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import dev.vectorius.upscale.UpscaleSettings.Quality;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UpscaleSettingsTest {
	@Test
	void everyQualityHasItsScale() {
		int[] scales = {100, 67, 59, 50, 33};
		float[] ratios = {1, 1.5F, 1.7F, 2, 3};
		for (int i = 0; i < scales.length; i++) {
			Quality quality = Quality.PRESETS.get(i);
			assertEquals(scales[i], quality.percent());
			UpscaleSettings settings = new UpscaleSettings();
			settings.setScale(scales[i]);
			assertEquals(quality, settings.quality);
			// The exact one, not the rounded percentage.
			assertEquals(ratios[i], settings.ratio());
		}
	}

	@Test
	void anyOtherIsCustom() {
		UpscaleSettings settings = new UpscaleSettings();
		settings.setScale(72);
		assertEquals(Quality.CUSTOM, settings.quality);
		assertEquals(72, settings.scale());
		assertEquals(100 / 72F, settings.ratio());
		settings.setScale(5);
		assertEquals(Quality.ULTRA_PERFORMANCE, settings.quality);
	}

	@Test
	void pickingAQualityMovesTheScale() {
		UpscaleSettings settings = new UpscaleSettings();
		assertEquals(67, settings.scaleFor(Quality.QUALITY, 72));
		assertEquals(72, settings.scaleFor(Quality.CUSTOM, 72));
		// There is no custom one to go to.
		assertEquals(100, settings.scaleFor(Quality.CUSTOM, 33));
		assertEquals(33, settings.scaleFor(Quality.CUSTOM, 100));
		settings.setScale(81);
		assertEquals(81, settings.scaleFor(Quality.CUSTOM, 33));
	}
}
