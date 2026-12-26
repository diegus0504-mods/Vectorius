/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackAntiAliasingTest {
	@Test
	void knowsTheNamesPacksUse() {
		for (String name : List.of("TAA", "TAAU", "FXAA", "TAA_DEFINE", "TAA_MODE", "TAA_JITTER", "TAA_UPSCALING", "FXAA_DEFINE", "SMAA", "Taa", "TEMPORAL_AA", "AntiAliasing", "ENABLE_TAA")) {
			assertTrue(PackAntiAliasing.isAntiAliasing(name), name);
		}
	}

	/** Filters of the light, how strong something is, and things that only sound alike. */
	@Test
	void leavesEverythingElseAlone() {
		for (String name : List.of("TEMPORAL_FILTER", "TEMPORAL_REPROJECTION", "TAA_SMOOTHING", "FXAA_SUBPIXEL", "TAAU_RENDER_SCALE", "CLOUDS_TEMPORAL_UPSCALING",
			"ENTITY_TAA_NOISY_CLOUD_FIX", "DOF_JITTER_SHADOW", "MOTION_BLUR", "SSAO", "RAA")) {
			assertFalse(PackAntiAliasing.isAntiAliasing(name), name);
		}
	}

	@Test
	void knowsVignettes() {
		for (String name : List.of("VIGNETTE", "VIGNETTE_R", "Vignette", "ENABLE_VIGNETTE", "VIGNETTING")) {
			assertTrue(PackAntiAliasing.isVignette(name), name);
		}
		for (String name : List.of("VIGNETTE_STRENGTH", "VIGNETTE_INTENSITY", "DAMAGE_VIGNETTE", "TAA")) {
			assertFalse(PackAntiAliasing.isVignette(name), name);
		}
	}

	@Test
	void knowsSharpening() {
		for (String name : List.of("CAS", "SHARPEN", "SHARPENING", "IMAGE_SHARPENING", "CONTRAST_ADAPTATIVE_SHARPENING", "SHARPEN_STRENGTH", "Sharpening")) {
			assertTrue(PackAntiAliasing.isSharpening(name), name);
		}
		for (String name : List.of("SHARPEN_CLAMP", "WATER_SHARPNESS", "CASCADES", "CLOUDS_EDGE_SHARPENING", "BLOOM", "MOTION_BLUR")) {
			assertFalse(PackAntiAliasing.isSharpening(name), name);
		}
	}

	@Test
	void findsTheValueThatMeansOff() {
		assertEquals("0.0", PackAntiAliasing.offValue(List.of("0.0", "0.5", "1.0")));
		assertEquals("0", PackAntiAliasing.offValue(List.of("-1", "0", "1")));
		assertEquals("-1", PackAntiAliasing.offValue(List.of("-1", "1")));
		assertEquals("OFF", PackAntiAliasing.offValue(List.of("FAST", "OFF")));
		assertNull(PackAntiAliasing.offValue(List.of("1", "2")));
	}
}
