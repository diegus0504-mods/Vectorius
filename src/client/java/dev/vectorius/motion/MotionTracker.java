/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.motion;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.vectorius.compat.iris.IrisShadows;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.feature.ShadowFeatureRenderer;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Follows everything the game turns into vertices on the CPU: mobs, items, animated blocks, particles.
 * It never looks at models. It remembers the finished vertices of each object and pairs them with the
 * ones the same object had a frame ago, which covers walking, turning and any animation, modded or not.
 *
 * <p>This runs for every vertex of every object in every frame, so objects hold their own {@link Track}
 * instead of being looked up, and positions stay outside the Java heap.
 */
public final class MotionTracker {
	private static final int FRAMES_BETWEEN_CLEANUPS = 256;

	/** Vertices of one draw that belong to one track, or four to each of {@code quads}. */
	private static final class Segment {
		StagedVertexBuffer.Draw draw;
		int start;
		int end;
		@Nullable Track track;
		@Nullable List<Track> quads;
	}

	private final Map<Object, ObjectTracks> objects = new HashMap<>();
	private final Map<Object, ObjectTracks.Submission> submissions = new IdentityHashMap<>();
	private final List<Segment> segments = new ArrayList<>();
	private int used;
	private final List<StagedVertexBuffer.Draw> openDraws = new ArrayList<>();
	private int[] openStarts = new int[4];

	private final List<Track> placed = new ArrayList<>();
	private final List<Track> changed = new ArrayList<>();
	private final VertexReader reader = new VertexReader();
	private Positions current = new Positions();
	private Positions previous = new Positions();
	private int frame;

	private boolean enabled = true;
	private boolean tracking;
	private @Nullable ObjectTracks owner;
	private ObjectTracks.@Nullable Submission building;
	private StagedVertexBuffer.@Nullable Draw lastDraw;

	/** Off costs nothing and leaves moving objects with the vector of the camera. */
	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
		forget();
	}

	public boolean isEnabled() {
		return enabled;
	}

	/** A new frame: what was current becomes the past. */
	public void beginFrame() {
		if (!enabled) {
			return;
		}
		frame++;
		Positions oldest = previous;
		previous = current;
		current = oldest;
		current.clear();
		placed.clear();
		changed.clear();
		submissions.clear();
		clearSegments();
		if (frame % FRAMES_BETWEEN_CLEANUPS == 0) {
			objects.values().removeIf(tracks -> tracks.frame < frame - 1);
		}
	}

	/** From here until {@link #capture} or {@link #stop}, what the game submits is followed. */
	public void start() {
		tracking = enabled;
	}

	public void stop() {
		tracking = false;
		owner = null;
		building = null;
		lastDraw = null;
	}

	/** A new level need not keep the buffers and draw slots of the busiest one so far. */
	public void reset() {
		forget();
		current.release();
		previous.release();
		segments.clear();
	}

	private void forget() {
		// Particles keep their tracks; skipping a frame number is what makes those forget.
		frame++;
		objects.clear();
		placed.clear();
		changed.clear();
		submissions.clear();
		clearSegments();
		current.clear();
		previous.clear();
		stop();
	}

	/** The shadow pass draws the same objects from the sun; it must not count as their last position. */
	public boolean isTracking() {
		return tracking && !IrisShadows.isRendering();
	}

	public void beginOwner(@Nullable Object key) {
		if (key != null && isTracking()) {
			owner = objects.computeIfAbsent(key, ignored -> new ObjectTracks());
			owner.begin(frame);
		}
	}

	public void endOwner() {
		owner = null;
	}

	public void onSubmit(Object submit, Object feature) {
		// A blob shadow lies on the ground, and what shows there is still the ground.
		if (owner != null && feature != ShadowFeatureRenderer.TYPE && isTracking()) {
			submissions.put(submit, owner.next(feature));
		}
	}

	public boolean isKnown(Object submit) {
		return submissions.containsKey(submit);
	}

	public void beginBuild(Object submit) {
		building = submissions.get(submit);
		openDraws.clear();
	}

	public void endBuild(StagedVertexBuffer buffer) {
		for (int i = 0; i < openDraws.size(); i++) {
			StagedVertexBuffer.Draw draw = openDraws.get(i);
			int end = vertices(buffer, draw);
			if (end > openStarts[i]) {
				addSegment(draw, openStarts[i], end, building.draw(i), null);
			}
		}
		openDraws.clear();
		building = null;
	}

	public void onVertexBuilder(StagedVertexBuffer buffer, StagedVertexBuffer.Draw draw) {
		if (!tracking) {
			return;
		}
		lastDraw = draw;
		if (building != null && !openDraws.contains(draw)) {
			if (openDraws.size() == openStarts.length) {
				openStarts = java.util.Arrays.copyOf(openStarts, openStarts.length * 2);
			}
			openStarts[openDraws.size()] = vertices(buffer, draw);
			openDraws.add(draw);
		}
	}

	/** Particles arrive as one block of quads, each with its own track. */
	public int beginQuads(StagedVertexBuffer buffer) {
		return lastDraw == null ? 0 : vertices(buffer, lastDraw);
	}

	public void endQuads(StagedVertexBuffer buffer, int start, List<Track> quads) {
		if (lastDraw != null && isTracking()) {
			int end = vertices(buffer, lastDraw);
			if (end - start == quads.size() * 4) {
				addSegment(lastDraw, start, end, null, quads);
			}
		}
	}

	private void addSegment(StagedVertexBuffer.Draw draw, int start, int end, @Nullable Track track, @Nullable List<Track> quads) {
		if (used == segments.size()) {
			segments.add(new Segment());
		}
		Segment segment = segments.get(used++);
		segment.draw = draw;
		segment.start = start;
		segment.end = end;
		segment.track = track;
		segment.quads = quads;
	}

	private void clearSegments() {
		while (used > 0) {
			Segment segment = segments.get(--used);
			segment.draw = null;
			segment.track = null;
			segment.quads = null;
		}
	}

	private static int vertices(StagedVertexBuffer buffer, StagedVertexBuffer.Draw draw) {
		return ((DrawAccess) draw).vectorius$vertexCount() + ((StagedBufferAccess) buffer).vectorius$pendingVertices(draw);
	}

	/** Last moment the vertices are readable on the CPU. */
	public void capture() {
		if (!isTracking()) {
			return;
		}
		for (int i = 0; i < used; i++) {
			Segment segment = segments.get(i);
			DrawAccess draw = (DrawAccess) segment.draw;
			if (draw.vectorius$vertexCount() == 0) {
				continue;
			}
			if (draw.vectorius$topology() == PrimitiveTopology.TRIANGLE_STRIP && segment.track != null) {
				captureStrip(segment, draw);
				continue;
			}
			if (draw.vectorius$topology() != PrimitiveTopology.QUADS) {
				continue;
			}
			int count = segment.end - segment.start;
			int offset = current.allocate(count);
			reader.open(draw);
			reader.copy(segment.start, count, current.address(offset));
			if (segment.track != null) {
				place(segment.track, offset, count);
			} else {
				List<Track> quads = segment.quads;
				for (int quad = 0; quad < quads.size(); quad++) {
					Track track = quads.get(quad);
					if (track != null) {
						place(track, offset + quad * 4, 4);
					}
				}
			}
		}
		reader.close();
		clearSegments();
		submissions.clear();
		tracking = false;
	}

	/** Leashes. Every two steps of the strip become a quad, so there is a single kind of geometry to draw. */
	private void captureStrip(Segment segment, DrawAccess draw) {
		int quads = (segment.end - segment.start) / 2 - 1;
		if (quads <= 0) {
			return;
		}
		int offset = current.allocate(quads * 4);
		reader.open(draw);
		for (int quad = 0; quad < quads; quad++) {
			int first = segment.start + quad * 2;
			long target = current.address(offset + quad * 4);
			reader.copy(first, 2, target);
			reader.copy(first + 3, 1, target + 2 * Positions.BYTES);
			reader.copy(first + 2, 1, target + 3 * Positions.BYTES);
		}
		place(segment.track, offset, quads * 4);
	}

	private void place(Track track, int offset, int vertices) {
		if (track.place(frame, offset, vertices)) {
			placed.add(track);
			if (track.pictureChanged) {
				changed.add(track);
			}
		}
	}

	/** Upper bound for {@link #writeMoved}, {@link #writeNew} and {@link #writeChanged} together, in vertices. */
	public int capacity() {
		return current.size() + changed.size() * 4;
	}

	/**
	 * Writes current and previous position of every vertex of every object that moved in the world.
	 * Positions are relative to the camera of their own frame, {@code d*} is how far that camera went.
	 */
	public int writeMoved(ByteBuffer target, float dx, float dy, float dz) {
		return write(target, false, dx, dy, dz);
	}

	/** The same without leaving out what stands still, which means nothing for the hand. */
	public int writeAll(ByteBuffer target) {
		return write(target, true, 0, 0, 0);
	}

	private int write(ByteBuffer target, boolean all, float dx, float dy, float dz) {
		long out = MemoryUtil.memAddress(target);
		int written = 0;
		for (int i = 0; i < placed.size(); i++) {
			Track track = placed.get(i);
			if (!track.hasPast()) {
				continue;
			}
			long now = current.address(track.offset);
			long before = previous.address(track.previousOffset);
			if (!all && !moved(now, before, track.vertices, dx, dy, dz)) {
				continue;
			}
			// The two streams occupy separate halves so a whole track is a pair of bulk copies.
			int bytes = track.vertices * Positions.BYTES;
			MemoryUtil.memCopy(now, out, bytes);
			MemoryUtil.memCopy(before, out + target.limit() / 2, bytes);
			out += bytes;
			written += track.vertices;
		}
		target.position(target.position() + written * Positions.BYTES);
		return written;
	}

	/** Objects that were not there a frame ago, or changed shape. No vector exists for them; both positions are the current one. */
	public int writeNew(ByteBuffer target) {
		long out = MemoryUtil.memAddress(target);
		int written = 0;
		for (int i = 0; i < placed.size(); i++) {
			Track track = placed.get(i);
			if (!track.hasPast()) {
				written += writeStill(track, out + (long) written * Positions.BYTES);
			}
		}
		target.position(target.position() + written * Positions.BYTES);
		return written;
	}

	/** Particles that swapped their picture, where they are now. */
	public int writeChanged(ByteBuffer target) {
		long out = MemoryUtil.memAddress(target);
		int written = 0;
		for (int i = 0; i < changed.size(); i++) {
			written += writeStill(changed.get(i), out + (long) written * Positions.BYTES);
		}
		target.position(target.position() + written * Positions.BYTES);
		return written;
	}

	private int writeStill(Track track, long out) {
		MemoryUtil.memCopy(current.address(track.offset), out, track.vertices * Positions.BYTES);
		return track.vertices;
	}

	static void copyPosition(long from, long to) {
		// As integers: the bits are moved, not calculated with.
		MemoryUtil.memPutInt(to, MemoryUtil.memGetInt(from));
		MemoryUtil.memPutInt(to + 4, MemoryUtil.memGetInt(from + 4));
		MemoryUtil.memPutInt(to + 8, MemoryUtil.memGetInt(from + 8));
	}

	private static boolean moved(long now, long before, int vertices, float dx, float dy, float dz) {
		for (int v = 0; v < vertices; v++) {
			if (Math.abs(MemoryUtil.memGetFloat(now) + dx - MemoryUtil.memGetFloat(before)) > 1e-4F
				|| Math.abs(MemoryUtil.memGetFloat(now + 4) + dy - MemoryUtil.memGetFloat(before + 4)) > 1e-4F
				|| Math.abs(MemoryUtil.memGetFloat(now + 8) + dz - MemoryUtil.memGetFloat(before + 8)) > 1e-4F) {
				return true;
			}
			now += Positions.BYTES;
			before += Positions.BYTES;
		}
		return false;
	}
}
