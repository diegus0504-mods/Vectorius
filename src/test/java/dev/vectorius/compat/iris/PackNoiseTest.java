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
import static org.junit.jupiter.api.Assertions.assertNull;

class PackNoiseTest {
	private static String first(String source) {
		List<String> lines = PackNoise.keepChanging(source.lines().toList());
		return lines == null ? null : lines.getFirst();
	}

	@Test
	void noiseKeepsChanging() {
		assertEquals("#if 1", first("#ifdef TAA\n dither = fract(dither + frameCounter * 0.618);\n#endif"));
		assertEquals("\t#if 1", first("\t#ifdef TAA // noise\n#if TAA_MODE == 0\n d += frameCounter;\n#endif\n#else\n d = 0.0;\n#endif"));
		assertEquals("#if !defined HAND && 1", first("#if !defined HAND && defined TAA\n return fract(n + mod(float(frameCounter), 3600.0));\n#endif"));
		assertEquals("#if 1", first("#ifdef TAA\nuniform int frameCounter;\n#include \"/lib/util/jitter.glsl\"\n#endif"));
	}

	@Test
	void theFilterItselfStaysOff() {
		assertNull(first("#ifdef TAA\n gl_Position.xy += offsets[framemod8] * gl_Position.w;\n#endif"));
		assertNull(first("#ifdef TAA\n color = TemporalAA(color);\n#endif"));
		assertNull(first("#ifndef TAA\n d += frameCounter;\n#endif"));
		assertNull(first("#if !defined TAA\n d += frameCounter;\n#endif"));
		assertNull(first("#ifdef TAA\n x = 1.0;\n#else\n d += frameCounter;\n#endif"));
		assertNull(first("#ifdef TAA_JITTER\n d += frameCounter;\n#endif"));
	}
}
