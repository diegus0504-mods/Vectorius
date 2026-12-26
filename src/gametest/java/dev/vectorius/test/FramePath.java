/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import dev.vectorius.Vectorius;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Moves the camera by the frame and not by the clock, so that two runs show exactly the same pictures. */
public final class FramePath {
	/** All of them end at the same place. */
	public enum Shot {
		STILL,
		/** Walks and looks around, slowly. */
		MOVE,
		/** Sixteen frames of a fast turn. */
		TURN,
		/** The same, looking down: the only one where most vectors are vertical. */
		TILT,
		/** The camera stands still and everything alive crosses in front of it. */
		CROSS,
		/** Twenty blocks in one frame, just before the first picture. */
		JUMP,
		/** The same, telling the upscaler to forget. */
		JUMP_RESET,
		/** Sprints sideways while looking around, as fast as anybody would. */
		RUN
	}

	private static int frame = -1;
	private static int length;
	private static Shot shot = Shot.STILL;
	private static float sunSpeed;
	private static float sunEnd;
	private static NativeImage[] pictures = {};
	/** Other mods may still be enlarging the picture after the world is drawn: then it is taken when the whole frame is. */
	public static boolean wholeFrame;

	/** How much of a frame each one is: with a half, twice as many show the same. */
	public static float step = 1;
	/** Takes the picture between this frame and the last one, and not this one. */
	public static boolean middle;
	/** The picture is what is seen in the window after the frame. */
	public static boolean window;
	private static int seen = -1;

	private static Vec3 home = new Vec3(0.5, -58, -6);
	private static float homeYaw;
	private static float homePitch = 8;
	private static final Map<Entity, Vec3> crossing = new HashMap<>();

	private FramePath() {
	}

	/** Shows {@code frames} frames, moving or not, and takes a picture of the last one. */
	public static void start(int frames, boolean move) {
		start(frames, move ? Shot.MOVE : Shot.STILL, 1);
	}

	/** Takes a picture of each of the last {@code keep}. */
	public static void start(int frames, Shot shot, int keep) {
		for (NativeImage picture : pictures) {
			if (picture != null) {
				picture.close();
			}
		}
		pictures = new NativeImage[keep];
		sunSpeed = 0;
		sunEnd = 0;
		length = frames;
		FramePath.shot = shot;
		crossing.clear();
		if (shot == Shot.CROSS) {
			Minecraft.getInstance().level.entitiesForRendering().forEach(entity -> {
				if (!(entity instanceof Player)) {
					crossing.put(entity, entity.position());
				}
			});
		}
		frame = 0;
	}

	/** Where all of them end. */
	public static void setHome(double x, double y, double z) {
		home = new Vec3(x, y, z);
	}

	/** And what they look at. */
	public static void setView(float yaw, float pitch) {
		homeYaw = yaw;
		homePitch = pitch;
	}

	/** The camera stands still and the sun moves this much every frame, 1 being a day. It ends that far from where it always is. */
	public static void startSun(int frames, float speed, float end) {
		start(frames, false);
		sunEnd = end;
		sunSpeed = speed;
	}

	public static float sunOffset() {
		return frame < 0 ? 0 : sunEnd - sunSpeed * Math.max(0, length - 1 - frame);
	}

	/** The last one, or null if it is not there yet. */
	public static NativeImage picture() {
		List<NativeImage> all = pictures();
		return all == null ? null : all.getLast();
	}

	/** All of them, or null if any is not there yet. */
	public static List<NativeImage> pictures() {
		for (NativeImage picture : pictures) {
			if (picture == null) {
				return null;
			}
		}
		return List.of(pictures);
	}

	public static void beforeCamera() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (frame < 0 || player == null) {
			return;
		}
		if (seen >= 0) {
			try {
				Thread.sleep(80);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			pictures[seen] = WindowPicture.take();
			seen = -1;
		}
		float left = Math.max(0, length - 1 - frame) * step;
		double x = home.x;
		double z = home.z;
		float yaw = 0;
		float pitch = homePitch;
		switch (shot) {
			case CROSS -> crossing.forEach((entity, at) -> {
				entity.setPos(at.x + left * 0.08, at.y, at.z);
				entity.setOldPosAndRot();
			});
			case STILL -> {
			}
			case MOVE -> {
				x -= left * 0.03;
				yaw = left * 0.35F;
				pitch += left * 0.05F;
			}
			case RUN -> {
				x -= left * 0.12;
				yaw = left * 1.5F;
			}
			case TURN -> yaw = Math.min(left, 16) * 0.75F;
			case TILT -> pitch += Math.min(left, 16) * 0.75F;
			case JUMP, JUMP_RESET -> {
				if (left >= pictures.length) {
					z -= 20;
				} else if (left == pictures.length - 1 && shot == Shot.JUMP_RESET) {
					Vectorius.upscaler().startOver();
				}
			}
		}
		yaw += homeYaw;
		player.setPos(x, home.y, z);
		player.setYRot(yaw);
		player.setXRot(pitch);
		player.setYHeadRot(yaw);
		player.setOldPosAndRot();
		player.yHeadRotO = yaw;
		player.setDeltaMovement(0, 0, 0);
	}

	public static void afterLevel(RenderTarget main) {
		if (frame < 0) {
			return;
		}
		int index = ++frame - (length - pictures.length) - 1;
		if (index >= 0 && index < pictures.length) {
			NativeImage[] to = pictures;
			if (window) {
				seen = index;
			} else if (!middle) {
				Screenshot.takeScreenshot(main, image -> to[index] = image);
			} else if (Vectorius.frames().hasMiddle()) {
				Vectorius.frames().onMiddle(main, () -> Screenshot.takeScreenshot(main, image -> to[index] = image));
			} else {
				throw new AssertionError("Nothing between two frames");
			}
		}
	}
}
