/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackCloudsTest {
	private static final String SOURCE = """
		#version 330
		#extension GL_ARB_separate_shader_objects : require
		#include <minecraft:fog.glsl>
		#include <minecraft:dynamictransforms.glsl>
		#include <minecraft:projection.glsl>
		layout(location = 0) out float vertexDistance;
		// layout(location = 1) out vec4 old;
		layout(location = 1) out vec4 vertexColor;
		void main() {
		    gl_Position = ProjMat * ModelViewMat * vec4(1.0);
		}
		""";

	@Test
	void runsTheProgramOfThePackForBothFrames() {
		String adapted = PackClouds.adapt(SOURCE);
		assertNotNull(adapted);
		assertTrue(adapted.startsWith("#version 330\n#extension"));
		assertTrue(adapted.contains("#include <minecraft:fog.glsl>"));
		assertFalse(adapted.contains("projection.glsl") || adapted.contains("dynamictransforms.glsl"));
		assertTrue(adapted.contains("\nfloat vertexDistance;") && adapted.contains("\nvec4 vertexColor;"));
		assertTrue(adapted.indexOf("mat4 ProjMat;") < adapted.indexOf("void vectorius_pack_main()"));
		assertTrue(adapted.lastIndexOf("void main()") > adapted.indexOf("void vectorius_pack_main()"));
	}

	@Test
	void leavesAloneWhatItCannotAdaptOrDidNotCompile() {
		assertNull(PackClouds.adapt(null));
		assertNull(PackClouds.adapt("#version 330\nvoid main() {}\n"));
		String other = SOURCE.replace("vec4(1.0)", "vec4(2.0)");
		assertNotNull(PackClouds.adapt(other));
		PackClouds.giveUp();
		assertNull(PackClouds.adapt(other));
		assertNotNull(PackClouds.adapt(SOURCE));
	}
}
