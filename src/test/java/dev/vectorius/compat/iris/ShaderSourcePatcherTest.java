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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShaderSourcePatcherTest {
	private static final String VERTEX = """
		#version 330 compatibility
		uniform float frameTimeCounter;
		const float PI = 3.14;
		float wind = PI * frameTimeCounter, still = 1.0; // vec3 nothing = vec3(frameTimeCounter);
		vec3 table[2] = vec3[2](vec3(0.0), vec3(1.0));
		void main() {
			gl_Position = gl_ModelViewProjectionMatrix * (gl_Vertex + wind);
		}
		""";
	private static final String FRAGMENT = """
		#version 330 compatibility
		layout(location = 0) out vec4 color;
		layout(location = 1) out vec4 unused;
		void main() {
			color = vec4(1.0);
			unused = vec4(0.0);
		}
		""";

	@Test
	void globalsAreSetAgainForEachRun() {
		var program = ShaderSourcePatcher.withMotion(ShaderSourcePatcher.Stages.only(VERTEX), FRAGMENT, 1, false);
		assertNotNull(program);
		String restart = program.vertex().substring(program.vertex().indexOf("void vectorius_restart()"));
		assertTrue(restart.contains("wind = PI * vectorius_clock;"), restart);
		assertTrue(restart.contains("still = 1.0;"), restart);
		assertTrue(restart.contains("table = vec3[2](vec3(0.0), vec3(1.0));"), restart);
		assertTrue(program.vertex().contains("const float PI = 3.14;"));
		assertTrue(program.vertex().contains("(vectorius_vertex + wind)"));
		assertTrue(program.vertex().startsWith("#version 330 compatibility"));
	}

	@Test
	void outputsThatWentNowhereDoNotLandInOurs() {
		var program = ShaderSourcePatcher.withMotion(ShaderSourcePatcher.Stages.only(VERTEX), FRAGMENT, 1, false);
		assertNotNull(program);
		assertTrue(program.fragment().contains("layout(location = 0) out vec4 color;"));
		assertFalse(program.fragment().contains("out vec4 unused"));
		assertTrue(program.fragment().contains("layout(location = 1) out vec4 vectorius_motion1;"));
	}

	@Test
	void oldOutputsStayOld() {
		var program = ShaderSourcePatcher.withCoverage(ShaderSourcePatcher.Stages.only(VERTEX), "#version 120\nvoid main() {\n\tgl_FragColor = vec4(1.0);\n}\n", 1);
		assertNotNull(program);
		assertTrue(program.fragment().contains("gl_FragData[0] = vec4(1.0);"));
		assertTrue(program.fragment().contains("gl_FragData[1] = "));
		assertFalse(program.fragment().contains("layout"));
		assertEquals(VERTEX, program.vertex());
	}

	@Test
	void leavesAloneWhatDoesNotMove() {
		assertNull(ShaderSourcePatcher.withMotion(ShaderSourcePatcher.Stages.only(VERTEX.replace("PI * frameTimeCounter", "PI")), FRAGMENT, 1, false));
	}

	@Test
	void splitsOnlyOutsideOfBodies() {
		assertEquals(List.of("#define A", "float a = 1.0;", "void f() { a = 2.0; if (a > 1.0) { a = 0.0; } }", "struct S { int b; } s;"),
			ShaderSourcePatcher.statements("#define A\nfloat a = 1.0;\nvoid f() { a = 2.0; if (a > 1.0) { a = 0.0; } }\nstruct S { int b; } s;\n")
				.stream().map(String::strip).toList());
	}

	@Test
	void jitterIsAddedOnceAtTheEnd() {
		String moved = ShaderSourcePatcher.withJitter("""
			#version 330 compatibility
			#extension GL_ARB_shader_image_load_store : enable
			uniform mat4 gbufferProjection, gbufferModelView;
			uniform mat4 gbufferProjectionInverse;
			void main() {
				gl_Position = gbufferProjection * (gbufferModelView * gl_Vertex); // gbufferProjection
				if (gl_Position.x > 1.0) gl_Position = ftransform();
			}
			""");
		assertNotNull(moved);
		assertTrue(moved.startsWith("#version 330 compatibility\n#extension"), moved);
		assertTrue(moved.contains("uniform mat4 gbufferProjection, gbufferModelView;"), moved);
		assertTrue(moved.contains("gl_Position = vectorius_still(gbufferProjection) * (gbufferModelView * gl_Vertex);"), moved);
		assertTrue(moved.contains("vectorius_stillPosition(ftransform())"), moved);
		assertEquals(1, moved.split("\\bvoid main\\(\\)", -1).length - 1);
	}

	@Test
	void fullScreenProgramsAreNotMoved() {
		assertNull(ShaderSourcePatcher.withJitter("#version 330\nvoid main() {\n\tgl_Position = vec4(gl_Vertex.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n"));
	}

	@Test
	void distantTerrainIsMovedOnceAtTheEnd() {
		String moved = ShaderSourcePatcher.withLodJitter("#version 330 compatibility\nuniform mat4 dhProjection;\nvoid main() {\n\tgl_Position = dhProjection * gl_ModelViewMatrix * gl_Vertex;\n}\n");
		assertTrue(moved.contains("gl_Position = dhProjection * gl_ModelViewMatrix"), "its matrix never had the movement");
		assertTrue(moved.contains("gl_Position.xy += vectorius_jitter * gl_Position.w;"));
	}

	@Test
	void distantTerrainThroughTheProjectionOfTheLevelIsNotMovedTwice() {
		String moved = ShaderSourcePatcher.withLodJitter("#version 330 compatibility\nuniform mat4 gbufferProjection;\nvoid main() {\n\tgl_Position = gbufferProjection * gl_Vertex;\n}\n");
		assertTrue(moved.contains("-vectorius_jitter, 0.0, 1.0) * gbufferProjection) * gl_Vertex"));
	}

	@Test
	void noFunctionGoesBeforeTheMatricesOfDistantTerrain() {
		String moved = ShaderSourcePatcher.withLodJitter("#version 130\nuniform mat4 dhProjection;\nvoid main() {\n\tgl_Position = ftransform();\n}\n");
		assertTrue(moved.indexOf('{') > moved.indexOf("uniform mat4 dhProjection;"), "Iris puts its functions in front of the first one");
	}

	private static final String GEOMETRY = """
		#version 430 compatibility
		layout(triangles) in;
		layout(triangle_strip, max_vertices = 6) out;
		in DATA { vec4 color; } data_in[];
		uniform float frameTimeCounter;
		uniform mat4 gbufferProjection;
		float wind = sin(frameTimeCounter);
		void main() {
			for (int i = 0; i < 3; i++) {
				gl_Position = gbufferProjection * (gl_in[i].gl_Position + wind);
				if (i < 9) EmitVertex(); else i++;
			}
			EndPrimitive();
		}
		""";

	@Test
	void whatAGeometryProgramMovesIsFollowed() {
		var program = ShaderSourcePatcher.withMotion(new ShaderSourcePatcher.Stages(VERTEX, null, null, GEOMETRY), FRAGMENT, 1, false);
		assertNotNull(program);
		assertEquals(VERTEX, program.stages().vertex());
		String geometry = program.stages().geometry();
		assertTrue(geometry.contains("vec4 vectorius_old[6];"), geometry);
		assertTrue(geometry.contains("wind = sin(vectorius_clock);"), geometry);
		assertTrue(geometry.contains("if (i < 9) vectorius_emit(); else i++;"), geometry);
		assertEquals(1, geometry.split("EmitVertex\\(\\)", -1).length - 1);
		assertEquals(1, geometry.split("EndPrimitive\\(\\)", -1).length - 1);
	}

	@Test
	void onlyTheLastStageAddsTheJitter() {
		String vertex = "#version 330 compatibility\nvoid main() {\n\tgl_Position = gl_ProjectionMatrix * gl_Vertex;\n}\n";
		String plain = "#version 330 compatibility\nlayout(triangle_strip, max_vertices = 3) out;\nvoid main() {\n\tgl_Position = gl_in[0].gl_Position;\n\tEmitVertex();\n}\n";
		for (String geometry : List.of(plain, GEOMETRY)) {
			var moved = ShaderSourcePatcher.withJitter(new ShaderSourcePatcher.Stages(vertex, null, null, geometry));
			assertNotNull(moved);
			assertTrue(moved.vertex().contains("vectorius_still(gl_ProjectionMatrix)"));
			assertFalse(moved.vertex().contains("gl_Position.xy += "));
			assertTrue(moved.geometry().contains("gl_Position.xy += vectorius_jitter * gl_Position.w;\n\tEmitVertex();"), moved.geometry());
			assertEquals(1, moved.geometry().split("EmitVertex\\(\\)", -1).length - 1);
		}
	}
}
