/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.core;

import org.jspecify.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A resource pack may bring its own core/clouds.vsh, and make the clouds taller or put them somewhere else.
 * So the clouds are drawn again with that same program, which gets the two cameras instead of the one of the game.
 */
public final class PackClouds {
	private static final Pattern COMMENT = Pattern.compile("//[^\n]*|/\\*.*?\\*/", Pattern.DOTALL);
	private static final Pattern MATRICES = Pattern.compile("(?m)^\\s*#\\s*(?:include|moj_import)\\s*[<\"](?:minecraft:)?(?:dynamictransforms|projection)\\.glsl[>\"].*$");
	private static final Pattern OUTPUT = Pattern.compile("(?m)^\\s*(?:layout\\s*\\([^)]*\\)\\s*)?(?:(?:flat|smooth|noperspective|centroid)\\s+)*out\\s+(?=\\w+\\s+\\w+\\s*;)");
	private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(?:void)?\\s*\\)");
	private static final Pattern DIRECTIVE = Pattern.compile("(?m)^\\s*#\\s*(?:version|extension)\\b.*$");

	private static final String DECLARATIONS = """

		layout(std140) uniform VectoriusFrame {
		    mat4 CurrentToPreviousClip;
		    mat4 CurrentViewProjection;
		    mat4 PreviousViewProjection;
		    vec4 Params;
		    vec4 Tolerance;
		};
		layout(location = 0) out vec4 previousClip;
		mat4 ProjMat;
		const mat4 ModelViewMat = mat4(1.0);
		const mat4 TextureMat = mat4(1.0);
		const vec4 ColorModulator = vec4(1.0);
		const vec3 ModelOffset = vec3(0.0);
		""";
	private static final String TWICE = """

		void main() {
		    ProjMat = PreviousViewProjection;
		    vectorius_pack_main();
		    previousClip = gl_Position;
		    ProjMat = CurrentViewProjection;
		    vectorius_pack_main();
		}
		""";

	private static volatile @Nullable String last;
	private static volatile @Nullable String broken;

	private PackClouds() {
	}

	/** Null when it cannot be done, or was tried and did not compile. */
	public static @Nullable String adapt(@Nullable String source) {
		last = source;
		if (source == null || source.equals(broken)) {
			return null;
		}
		String clean = COMMENT.matcher(source).replaceAll(" ");
		if (!MATRICES.matcher(clean).find() || !MAIN.matcher(clean).find()) {
			return null;
		}
		clean = MATRICES.matcher(clean).replaceAll("");
		clean = OUTPUT.matcher(clean).replaceAll("\n");
		clean = MAIN.matcher(clean).replaceAll("void vectorius_pack_main()");
		int start = 0;
		for (Matcher directive = DIRECTIVE.matcher(clean); directive.find(); ) {
			start = directive.end();
		}
		return clean.substring(0, start) + DECLARATIONS + clean.substring(start) + TWICE;
	}

	/** The last one did not compile. */
	public static void giveUp() {
		broken = last;
	}
}
