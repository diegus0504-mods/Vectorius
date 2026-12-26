/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Packs draw clouds, shadows and reflections with few samples and some noise. With their own temporal filter on,
 * the noise changes every frame and averages out; with it off, they keep it still. The upscaler averages just as
 * well, so the code behind that option that only changes the noise stays on.
 */
final class PackNoise {
	private static final String FILTER = "(?:ENABLED?_|USE_)?(?:TAA|TXAA|TEMPORAL_?(?:AA|ANTI_?ALIASING))(?:_ENABLED?)?";
	private static final Pattern IFDEF = Pattern.compile("(\\s*#\\s*)ifdef\\s+" + FILTER + "\\s*(?://.*)?");
	private static final Pattern DEFINED = Pattern.compile("(?<![!\\w])(?<!! )defined\\s*\\(?\\s*" + FILTER + "\\b\\s*\\)?");
	private static final Pattern IF = Pattern.compile("\\s*#\\s*if\\s.*");
	private static final Pattern ANY_IF = Pattern.compile("\\s*#\\s*if.*");
	private static final Pattern BRANCH = Pattern.compile("\\s*#\\s*(?:else|elif)\\b.*");
	private static final Pattern END = Pattern.compile("\\s*#\\s*endif\\b.*");
	private static final Pattern INCLUDE = Pattern.compile("\\s*#\\s*include\\b.*");
	/** What changes from one frame to the next. */
	private static final Pattern CLOCK = Pattern.compile("\\b(?:frameCounter|framemod\\w*|frameTimeCounter|frame_counter)\\b", Pattern.CASE_INSENSITIVE);
	/** Moves the picture or reads the one before: that is the filter itself. */
	private static final Pattern MOVES = Pattern.compile("gl_Position|offset|jitter|texcoord\\w*\\s*[+-]?=|previous|history", Pattern.CASE_INSENSITIVE);

	private PackNoise() {
	}

	/** The same lines, with some conditions already answered. Null if there is nothing to change. */
	static List<String> keepChanging(List<String> lines) {
		List<String> result = null;
		for (int i = 0; i < lines.size(); i++) {
			String changed = answer(lines.get(i));
			if (changed != null && onlyNoise(lines, i + 1)) {
				if (result == null) {
					result = new ArrayList<>(lines);
				}
				result.set(i, changed);
			}
		}
		return result;
	}

	private static String answer(String line) {
		Matcher ifdef = IFDEF.matcher(line);
		if (ifdef.matches()) {
			return ifdef.group(1) + "if 1";
		}
		if (!IF.matcher(line).matches()) {
			return null;
		}
		Matcher defined = DEFINED.matcher(line);
		return defined.find() ? defined.replaceAll("1") : null;
	}

	/** Up to the end of the condition, or to its other branch, which is what the pack does without the filter. */
	private static boolean onlyNoise(List<String> lines, int from) {
		int depth = 0;
		boolean changes = false;
		for (int i = from; i < lines.size(); i++) {
			String line = lines.get(i);
			if (ANY_IF.matcher(line).matches()) {
				depth++;
			} else if (END.matcher(line).matches()) {
				if (depth-- == 0) {
					return changes;
				}
			} else if (depth == 0 && BRANCH.matcher(line).matches()) {
				return changes;
			} else if (!INCLUDE.matcher(line).matches()) {
				String code = line.replaceFirst("//.*", "");
				if (MOVES.matcher(code).find()) {
					return false;
				}
				changes |= CLOCK.matcher(code).find();
			}
		}
		return false;
	}
}
