/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Makes the programs of a shader pack tell how their own animation moved each pixel. No pack is known by name:
 * the vertex program runs twice, once with the clock of the last frame, and the fragment program writes the
 * difference to one more color buffer. The camera is the same both times, so this is the waving alone.
 *
 * <p>Works on preprocessed source: no macros, no includes.
 */
public final class ShaderSourcePatcher {
	/** Added to what water may have written there before. Nothing gets this many times further away in a frame. */
	private static final String COVERED = "8.0";
	/** How far the frame was moved, in clip space. */
	public static final String JITTER = "vectorius_jitter";
	private static final Pattern CLOCK = Pattern.compile("\\bframeTimeCounter\\b");
	private static final Pattern VERTEX = Pattern.compile("\\bgl_Vertex\\b");
	private static final Pattern FTRANSFORM = Pattern.compile("\\bftransform\\s*\\(\\s*\\)");
	private static final Pattern CAMERA = Pattern.compile("\\bcameraPosition\\b");
	private static final Pattern EYE = Pattern.compile("\\beyePosition\\b");
	private static final Pattern OTHER_POSITION = Pattern.compile("\\b(?:vaPosition|chunkOffset|cameraPositionInt|cameraPositionFract)\\b");
	private static final Pattern TO_CLIP = Pattern.compile("\\b(?:gl_ProjectionMatrix|gl_ModelViewProjectionMatrix|gbufferProjection|projectionMatrix)\\b");
	private static final Pattern LEVEL_TO_CLIP = Pattern.compile("\\bgbufferProjection\\b");
	/**
	 * The same as {@code vectorius_still}, without a function: Iris puts its own in front of the first one it finds,
	 * and they need the matrices the pack declares further down.
	 */
	private static final String LOD_STILL = "(mat4(1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, -" + JITTER + ", 0.0, 1.0) * $0)";
	private static final Pattern EMIT = Pattern.compile("\\bEmitVertex\\s*\\(\\s*\\)");
	private static final Pattern END = Pattern.compile("\\bEndPrimitive\\s*\\(\\s*\\)");
	private static final Pattern MOST_VERTICES = Pattern.compile("\\bmax_vertices\\s*=\\s*(\\d+)");
	private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(?:void)?\\s*\\)");
	private static final String EMIT_ONCE = "vectorius_emitOnce";
	private static final String END_ONCE = "vectorius_endOnce";
	private static final String REMEMBER = "void vectorius_emit() {\n\tif (vectorius_remembering) {\n\t\tvectorius_old[vectorius_count++] = gl_Position;\n\t\treturn;\n\t}\n"
		+ "\tvectorius_before = vectorius_old[vectorius_count++];\n\tvectorius_now = gl_Position;\n\t" + EMIT_ONCE + ";\n}\n"
		+ "void vectorius_end() {\n\tif (!vectorius_remembering) {\n\t\t" + END_ONCE + ";\n\t}\n}\n";
	private static final String MOVED_INPUTS = "in vec4 vectorius_now;\nin vec4 vectorius_before;\n";
	private static final String MOVED = "vec4((vectorius_before.xy / vectorius_before.w - vectorius_now.xy / vectorius_now.w) * 0.5, vectorius_now.w, vectorius_before.w / vectorius_now.w - 1.0)";
	private static final Pattern VERSION = Pattern.compile("#version\\s+(\\d+)");
	private static final Pattern COMMENT = Pattern.compile("//[^\\n]*|/\\*.*?\\*/", Pattern.DOTALL);
	private static final Pattern OLD_OUTPUT = Pattern.compile("\\bgl_FragData\\b");
	private static final Pattern OLDEST_OUTPUT = Pattern.compile("\\bgl_FragColor\\b");
	private static final Pattern OUTPUT = Pattern.compile("\\blayout\\s*\\(\\s*location\\s*=\\s*(\\d+)\\s*\\)\\s*out\\s+");
	/** {@code type name = value, ...}, without qualifiers. */
	private static final Pattern VARIABLE = Pattern.compile("(?s)\\s*((?:(?:highp|mediump|lowp)\\s+)?[A-Za-z_]\\w*)\\s+([A-Za-z_]\\w*\\s*(?:\\[[^\\]]+\\]\\s*)?(?:[=,;].*|$))");
	private static final Pattern NOT_A_VARIABLE = Pattern.compile("(?s)\\s*(?:const|uniform|in|out|varying|attribute|flat|smooth|noperspective|centroid|layout|struct|precision|invariant|buffer|shared|return|coherent|readonly|writeonly|restrict)\\b.*");

	/** All that decides where something is drawn, in the order it runs. Only the first is always there. */
	public record Stages(String vertex, @Nullable String control, @Nullable String evaluation, @Nullable String geometry) {
		static Stages only(String vertex) {
			return new Stages(vertex, null, null, null);
		}
	}

	/** What a patched program is made of. */
	public record Program(Stages stages, String fragment) {
		String vertex() {
			return stages.vertex;
		}
	}

	private ShaderSourcePatcher() {
	}

	/**
	 * Null when the program does not move anything with time, or is written in a way this cannot follow.
	 * Writes xy: how far on screen it was, z: its distance, w: how much further away it was, relative to that.
	 *
	 * @param marks only for tests: two more outputs, with the texel of the atlas and how it changes from pixel to pixel
	 */
	static @Nullable Program withMotion(Stages stages, String fragment, int output, boolean marks) {
		String vertex = stages.vertex;
		if (stages.geometry != null) {
			// Grass that grows out of the ground, for example. What the vertex program moved before is not followed.
			String patched = patchGeometry(stages.geometry);
			String written = patched == null ? null : write(fragment, output, MOVED_INPUTS, MOVED);
			return written == null ? null : new Program(new Stages(vertex, stages.control, stages.evaluation, patched), written);
		}
		String patched = stages.evaluation != null ? null : patchVertex(vertex);
		if (patched == null) {
			return null;
		}
		String out = version(vertex) >= 130 ? "out" : "varying";
		String in = version(fragment) >= 130 ? "in" : "varying";
		String written = write(fragment, output, in + " vec4 vectorius_now;\n" + in + " vec4 vectorius_before;\n", MOVED);
		if (marks && written != null) {
			patched = patched.replace("void vectorius_restart()", out + " vec2 vectorius_spot;\nvoid vectorius_restart()")
				.replace("vectorius_now = gl_Position;", "vectorius_now = gl_Position;\n\tvectorius_spot = gl_MultiTexCoord0.xy;");
			written = write(written.replace("vectorius_main", "vectorius_marked_main"), output + 1, in + " vec2 vectorius_spot;\n",
				"vec4(vectorius_spot * 2048.0, 1.0, 1.0)");
			written = write(written.replace("vectorius_main", "vectorius_marked_twice_main"), output + 2, "",
				"vec4(dFdx(vectorius_spot), dFdy(vectorius_spot)) * 2048.0");
		}
		return written == null ? null : new Program(Stages.only(patched), written);
	}

	/** The fragments that are not discarded leave {@link #COVERED} in alpha. */
	static @Nullable Program withCoverage(Stages stages, String fragment, int output) {
		String written = write(fragment, output, "", "vec4(0.0, 0.0, 0.0, " + COVERED + ")");
		return written == null ? null : new Program(stages, written);
	}

	/**
	 * The upscaler moves every frame by a fraction of a pixel, and that is in the projection. Packs that multiply by
	 * hand leave out the numbers they expect to be zero, and with them the movement. So here no matrix has it, and
	 * the position gets it at the end. Null when no position is made from these matrices, like in a full screen pass.
	 */
	static @Nullable String withJitter(String vertex) {
		Stages moved = withJitter(Stages.only(vertex));
		return moved == null ? null : moved.vertex;
	}

	/** The same when the vertex program is not the last to decide: then the others get no movement, and the last one adds it. */
	static @Nullable Stages withJitter(Stages stages) {
		boolean geometry = stages.geometry != null;
		boolean evaluation = stages.evaluation != null;
		String vertex = withJitter(stages.vertex, false, geometry || evaluation ? Last.NO : Last.MAIN);
		String control = stages.control == null ? null : withJitter(stages.control, false, Last.NO);
		String evaluated = evaluation ? withJitter(stages.evaluation, false, geometry ? Last.NO : Last.MAIN) : null;
		String emitted = geometry ? withJitter(stages.geometry, false, Last.EMIT) : null;
		if (vertex == null && control == null && evaluated == null && emitted == null) {
			return null;
		}
		// Where the position was made from the matrices without the movement, and nobody after that touched them.
		if (geometry && emitted == null) {
			emitted = jittered(COMMENT.matcher(stages.geometry).replaceAll(" "), Last.EMIT, "");
		} else if (!geometry && evaluation && evaluated == null) {
			evaluated = jittered(COMMENT.matcher(stages.evaluation).replaceAll(" "), Last.MAIN, "");
		}
		return new Stages(vertex == null ? stages.vertex : vertex, control == null ? stages.control : control,
			evaluated == null ? stages.evaluation : evaluated, emitted == null ? stages.geometry : emitted);
	}

	/** How a program ends, if it is the last one. */
	private enum Last {
		NO, MAIN, EMIT
	}

	/** The matrices of Distant Horizons never have the movement, so here the position always needs it. */
	public static String withLodJitter(String vertex) {
		String moved = withJitter(vertex, true, Last.MAIN);
		return moved == null ? vertex : moved;
	}

	private static @Nullable String withJitter(String vertex, boolean lod, Last last) {
		String clean = COMMENT.matcher(vertex).replaceAll(" ");
		if (!MAIN.matcher(clean).find()) {
			return null;
		}
		StringBuilder body = new StringBuilder();
		Pattern moved = lod ? LEVEL_TO_CLIP : TO_CLIP;
		boolean used = lod;
		for (String statement : statements(clean)) {
			String text = statement.strip();
			if (text.startsWith("#")) {
				body.append(text).append('\n');
			} else if (text.startsWith("uniform") || text.startsWith("layout") && text.contains("uniform")) {
				body.append(text).append('\n');
			} else {
				used |= moved.matcher(statement).find() || FTRANSFORM.matcher(statement).find();
				String changed = moved.matcher(statement).replaceAll(lod ? LOD_STILL : "vectorius_still($0)");
				body.append(lod ? changed : FTRANSFORM.matcher(changed).replaceAll("vectorius_stillPosition(ftransform())")).append('\n');
			}
		}
		if (!used) {
			return null;
		}
		return jittered(body.toString(), last, lod ? "" : "vec4 vectorius_stillPosition(vec4 clip) {\n\tclip.xy -= " + JITTER + " * clip.w;\n\treturn clip;\n}\n"
			+ "mat4 vectorius_still(mat4 m) {\n\treturn mat4(vectorius_stillPosition(m[0]), vectorius_stillPosition(m[1]), vectorius_stillPosition(m[2]), vectorius_stillPosition(m[3]));\n}\n");
	}

	/** Adds the movement to every position the program ends with, if it is the last one. */
	private static String jittered(String source, Last last, String functions) {
		int declarations = afterDirectives(source);
		String head = source.substring(0, declarations) + "uniform vec2 " + JITTER + ";\n" + functions;
		String rest = source.substring(declarations);
		String add = "gl_Position.xy += " + JITTER + " * gl_Position.w;";
		return switch (last) {
			case NO -> head + rest;
			case MAIN -> head + MAIN.matcher(rest).replaceAll("void vectorius_still_main()") + "void main() {\n\tvectorius_still_main();\n\t" + add + "\n}\n";
			case EMIT -> head + "void vectorius_emitMoved() {\n\t" + add + "\n\tEmitVertex();\n}\n" + EMIT.matcher(rest).replaceAll("vectorius_emitMoved()");
		};
	}

	private static int version(String source) {
		Matcher matcher = VERSION.matcher(source);
		return matcher.find() ? Integer.parseInt(matcher.group(1)) : 110;
	}

	private static @Nullable String patchVertex(String source) {
		return patch(source, 0);
	}

	/** What the first run would have drawn is only remembered, and told with each vertex of the second. */
	private static @Nullable String patchGeometry(String source) {
		Matcher most = MOST_VERTICES.matcher(source);
		String patched = most.find() ? patch(source, Integer.parseInt(most.group(1))) : null;
		return patched == null ? null : END.matcher(EMIT.matcher(patched).replaceAll("vectorius_emit()")).replaceAll("vectorius_end()")
			.replace(EMIT_ONCE, "EmitVertex()").replace(END_ONCE, "EndPrimitive()");
	}

	/** @param vertices the most a geometry program makes, or 0 for a vertex program */
	private static @Nullable String patch(String source, int vertices) {
		String clean = COMMENT.matcher(source).replaceAll(" ");
		if (!CLOCK.matcher(clean).find() || !MAIN.matcher(clean).find()) {
			return null;
		}
		// The camera of the last frame as well: grass bends away from whoever walks by, and some packs forget
		// to add where the camera is. Only when every way to ask for the position is one of these.
		boolean camera = VERTEX.matcher(clean).find() && !OTHER_POSITION.matcher(clean).find();
		StringBuilder head = new StringBuilder();
		StringBuilder body = new StringBuilder();
		StringBuilder restart = new StringBuilder();
		boolean clock = false;
		boolean used = false;
		boolean step = false;
		boolean cameraNow = false;
		boolean cameraBefore = false;
		boolean eye = false;
		for (String statement : statements(clean)) {
			String text = statement.strip();
			if (text.startsWith("#")) {
				(body.isEmpty() ? head : body).append(text).append('\n');
			} else if (text.startsWith("uniform") || text.startsWith("layout") && text.contains("uniform")) {
				clock |= CLOCK.matcher(text).find();
				step |= uses(text, "frameTime");
				cameraNow |= uses(text, "cameraPosition");
				cameraBefore |= uses(text, "previousCameraPosition");
				eye |= uses(text, "eyePosition");
				body.append(text).append('\n');
			} else {
				used |= CLOCK.matcher(statement).find();
				String changed = CLOCK.matcher(statement).replaceAll("vectorius_clock");
				if (camera) {
					changed = FTRANSFORM.matcher(changed).replaceAll("(gl_ModelViewProjectionMatrix * vectorius_vertex)");
					changed = VERTEX.matcher(changed).replaceAll("vectorius_vertex");
					changed = CAMERA.matcher(changed).replaceAll("vectorius_camera");
					changed = EYE.matcher(changed).replaceAll("vectorius_eye");
				}
				body.append(withoutInitializer(changed, restart)).append('\n');
			}
		}
		if (!clock || !used) {
			return null;
		}
		String out = version(source) >= 130 ? "out" : "varying";
		return head + (step ? "" : "uniform float frameTime;\n")
			+ (camera && !cameraNow ? "uniform vec3 cameraPosition;\n" : "") + (camera && !cameraBefore ? "uniform vec3 previousCameraPosition;\n" : "")
			+ "float vectorius_clock;\nvec4 vectorius_vertex;\nvec3 vectorius_camera;\nvec3 vectorius_eye;\n" + out + " vec4 vectorius_now;\n" + out + " vec4 vectorius_before;\n"
			+ (vertices == 0 ? "" : "vec4 vectorius_old[" + vertices + "];\nint vectorius_count;\nbool vectorius_remembering;\n" + REMEMBER)
			+ MAIN.matcher(body).replaceAll("void vectorius_main()")
			+ "void vectorius_restart() {\n" + restart + "}\n"
			+ "void main() {\n\tvec3 step = " + (camera ? "cameraPosition - previousCameraPosition" : "vec3(0.0)") + ";\n"
			// A teleport, or the wrap Iris does far away from the center of the world.
			+ "\tif (dot(step, step) > 100.0) step = vec3(0.0);\n"
			// A loop, and one the compiler cannot unroll: written twice, each copy may round in its own way,
			// and the noise that many packs wave with turns that into another number.
			+ "\tint last = frameTime < -1.0 ? 2 : 1;\n"
			+ "\tfor (int run = 0; run <= last; run++) {\n"
			+ "\t\tvec3 back = run == 0 ? step : vec3(0.0);\n"
			+ "\t\tvectorius_clock = run == 0 ? frameTimeCounter - frameTime : frameTimeCounter;\n"
			+ (camera ? "\t\tvectorius_vertex = gl_Vertex + vec4(back, 0.0);\n\t\tvectorius_camera = cameraPosition - back;\n" : "")
			+ (camera && eye ? "\t\tvectorius_eye = eyePosition - back;\n" : "")
			+ (vertices == 0 ? "" : "\t\tvectorius_count = 0;\n\t\tvectorius_remembering = run == 0;\n")
			+ "\t\tvectorius_restart();\n\t\tvectorius_main();\n"
			+ (vertices == 0 ? "\t\tif (run == 0) {\n\t\t\tvectorius_before = gl_Position - gl_ModelViewProjectionMatrix * vec4(step, 0.0);\n\t\t}\n\t}\n\tvectorius_now = gl_Position;\n}\n" : "\t}\n}\n");
	}

	private static boolean uses(String text, String name) {
		return Pattern.compile("\\b" + name + "\\b").matcher(text).find();
	}

	private static @Nullable String write(String source, int output, String inputs, String value) {
		if (!MAIN.matcher(COMMENT.matcher(source).replaceAll(" ")).find()) {
			return null;
		}
		// Some write to more buffers than they say they use. Those values went nowhere, and now they would land in ours.
		Matcher outputs = OUTPUT.matcher(OLDEST_OUTPUT.matcher(source).replaceAll("gl_FragData[0]"));
		String body = outputs.replaceAll(found -> Integer.parseInt(found.group(1)) < output ? Matcher.quoteReplacement(found.group()) : "");
		body = Pattern.compile("\\bgl_FragData\\s*\\[\\s*(\\d+)\\s*\\]").matcher(body).replaceAll(found ->
			Integer.parseInt(found.group(1)) < output ? Matcher.quoteReplacement(found.group()) : "vectorius_nowhere" + output);
		boolean old = OLD_OUTPUT.matcher(COMMENT.matcher(body).replaceAll(" ")).find();
		String target = old ? "gl_FragData[" + output + "]" : "vectorius_motion" + output;
		int declarations = afterDirectives(body);
		return body.substring(0, declarations) + "vec4 vectorius_nowhere" + output + ";\n" + inputs + (old ? "" : "layout(location = " + output + ") out vec4 vectorius_motion" + output + ";\n")
			+ MAIN.matcher(body.substring(declarations)).replaceAll("void vectorius_main()")
			+ "\nvoid main() {\n\tvectorius_main();\n\t" + target + " = " + value + ";\n}\n";
	}

	/** Where the last #version or #extension at the top ends. */
	private static int afterDirectives(String source) {
		int end = 0;
		Matcher matcher = Pattern.compile("(?m)^[ \\t]*#(?:version|extension)[^\\n]*\\n").matcher(source);
		while (matcher.find()) {
			end = matcher.end();
		}
		return end;
	}

	/** Splits at every semicolon and every closed body that is not inside something else. Directives are lines of their own. */
	static List<String> statements(String source) {
		List<String> statements = new ArrayList<>();
		int depth = 0;
		int start = 0;
		for (int i = 0; i < source.length(); i++) {
			char c = source.charAt(i);
			if (depth == 0 && c == '#' && source.substring(start, i).isBlank()) {
				int end = source.indexOf('\n', i);
				end = end < 0 ? source.length() : end;
				statements.add(source.substring(i, end));
				start = end;
				i = end - 1;
			} else if (c == '{' || c == '(' || c == '[') {
				depth++;
			} else if (c == '}' || c == ')' || c == ']') {
				depth--;
				if (depth == 0 && c == '}' && source.substring(start, i).stripLeading().matches("(?s)[\\w\\s]+\\(.*")) {
					statements.add(source.substring(start, i + 1));
					start = i + 1;
				}
			} else if (c == ';' && depth == 0) {
				statements.add(source.substring(start, i + 1));
				start = i + 1;
			}
		}
		if (!source.substring(start).isBlank()) {
			statements.add(source.substring(start));
		}
		return statements;
	}

	/** Globals keep their value between the two runs, so whatever sets them has to run again as well. */
	private static String withoutInitializer(String statement, StringBuilder restart) {
		if (!statement.contains("=") || !statement.stripTrailing().endsWith(";") || NOT_A_VARIABLE.matcher(statement).matches()) {
			return statement;
		}
		Matcher variable = VARIABLE.matcher(statement);
		if (!variable.matches()) {
			return statement;
		}
		String type = variable.group(1);
		String rest = variable.group(2).stripTrailing();
		StringBuilder declarations = new StringBuilder();
		for (String declarator : split(rest.substring(0, rest.length() - 1), ',')) {
			List<String> sides = split(declarator, '=');
			String name = sides.getFirst().strip();
			declarations.append(type).append(' ').append(name).append(";\n");
			if (sides.size() > 1) {
				restart.append('\t').append(name.replaceFirst("\\s*\\[.*", "")).append(" = ")
					.append(declarator.substring(sides.getFirst().length() + 1).strip()).append(";\n");
			}
		}
		return declarations.toString();
	}

	private static List<String> split(String text, char separator) {
		List<String> parts = new ArrayList<>();
		int depth = 0;
		int start = 0;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '(' || c == '[' || c == '{') {
				depth++;
			} else if (c == ')' || c == ']' || c == '}') {
				depth--;
			} else if (c == separator && depth == 0) {
				parts.add(text.substring(start, i));
				start = i + 1;
			}
		}
		parts.add(text.substring(start));
		return parts;
	}
}
