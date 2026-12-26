/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import dev.vectorius.core.CloudSheet;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.joml.Vector4d;

import java.awt.Color;
import java.awt.image.BufferedImage;

/** Where the clouds of a shader pack really are, from clean pictures taken 8 blocks apart: tries every height and keeps the best. */
final class SheetFinder {
	/** Four times smaller than the screen, and only every other pixel of that. */
	private static final int SCALE = 4;
	private final Matrix4d toClip;
	private final Matrix4d fromClip;

	/** @param camera direction -> clip space */
	SheetFinder(Matrix4d camera) {
		toClip = camera;
		fromClip = new Matrix4d(camera).invert();
	}

	/** Brightness slopes, so that the sky getting lighter towards the horizon does not count as likeness. */
	record Picture(float[][] x, float[][] y, int width, int height) {
		static Picture of(BufferedImage image) {
			int width = image.getWidth() / SCALE;
			int height = image.getHeight() / SCALE;
			float[][] small = new float[height][width];
			for (int i = 0; i < width * SCALE; i++) {
				for (int j = 0; j < height * SCALE; j++) {
					Color color = new Color(image.getRGB(i, j));
					small[j / SCALE][i / SCALE] += color.getRed() * 0.25F + color.getGreen() * 0.5F + color.getBlue() * 0.25F;
				}
			}
			float[][] x = new float[height][width];
			float[][] y = new float[height][width];
			for (int j = 2; j < height - 2; j++) {
				for (int i = 2; i < width - 2; i++) {
					x[j][i] = small[j][i + 2] - small[j][i - 2];
					y[j][i] = small[j + 2][i] - small[j - 2][i];
				}
			}
			return new Picture(x, y, width, height);
		}

		private static double sample(float[][] values, double x, double y) {
			int i = (int) x;
			int j = (int) y;
			double u = x - i;
			double v = y - j;
			return (values[j][i] * (1 - u) + values[j][i + 1] * u) * (1 - v) + (values[j + 1][i] * (1 - u) + values[j + 1][i + 1] * u) * v;
		}
	}

	record Match(double likeness, double x, double z) {
	}

	/** From -1 to 1, how much {@code now} looks like {@code then} seen after drifting this much. */
	double likeness(Picture now, Picture then, double driftX, double driftZ) {
		double both = 0;
		double first = 0;
		double second = 0;
		for (int j = 4; j < now.height * 7 / 10; j += 2) {
			for (int i = 4; i < now.width - 4; i += 2) {
				Vector4d far = fromClip.transform(new Vector4d((i + 0.5) / now.width * 2 - 1, 1 - (j + 0.5) / now.height * 2, 0, 1));
				Vector3d direction = new Vector3d(far.x, far.y, far.z).normalize();
				if (direction.y < 0.12) {
					continue;
				}
				Vector4d old = toClip.transform(new Vector4d(direction.x + direction.y * driftX, direction.y, direction.z + direction.y * driftZ, 0));
				double x = (old.x / old.w * 0.5 + 0.5) * now.width - 0.5;
				double y = (0.5 - old.y / old.w * 0.5) * now.height - 0.5;
				if (x < 4 || y < 4 || x > now.width - 6 || y > now.height * 0.8) {
					continue;
				}
				double ax = now.x[j][i];
				double ay = now.y[j][i];
				double bx = Picture.sample(then.x, x, y);
				double by = Picture.sample(then.y, x, y);
				both += ax * bx + ay * by;
				first += ax * ax + ay * ay;
				second += bx * bx + by * by;
			}
		}
		return first * second == 0 ? 0 : both / Math.sqrt(first * second);
	}

	/** The drift between two pictures from the same place: only wind. */
	Match wind(Picture now, Picture then) {
		Match best = new Match(likeness(now, then, 0, 0), 0, 0);
		for (double step = 0.03; step > 0.0005; step /= 2) {
			Match center = best;
			for (int i = -3; i <= 3; i++) {
				for (int j = -3; j <= 3; j++) {
					double x = center.x + i * step;
					double z = center.z + j * step;
					double likeness = likeness(now, then, x, z);
					if (likeness > best.likeness) {
						best = new Match(likeness, x, z);
					}
				}
			}
		}
		return best;
	}

	/** One over the height above the camera, given how far it moved to the east and what the wind did meanwhile. */
	double overHeight(Picture now, Picture then, double moved, double windX, double windZ) {
		double best = -1;
		double found = 0;
		for (double height = 20; height < 3000; height *= 1.03) {
			double likeness = likeness(now, then, moved / height + windX, windZ);
			if (likeness > best) {
				best = likeness;
				found = 1 / height;
			}
		}
		return found;
	}

	/** Pixels per frame at 1080p and 60 frames per second between two ideas of the same clouds, straight ahead along the sheet. */
	static double pixels(Vector3d state, Vector3d other, Vector3d velocity) {
		Vector3d difference = CloudSheet.drift(state, velocity, 1).sub(CloudSheet.drift(other, velocity, 1));
		return difference.length() * 540 / Math.tan(Math.toRadians(35)) / 60;
	}
}
